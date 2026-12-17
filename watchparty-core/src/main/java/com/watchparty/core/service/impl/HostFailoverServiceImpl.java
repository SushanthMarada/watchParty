package com.watchparty.core.service.impl;

import com.watchparty.core.service.HostFailoverService;

import com.watchparty.contracts.enums.FailoverAction;
import com.watchparty.contracts.enums.PlaybackState;
import com.watchparty.contracts.enums.RoomStatus;
import com.watchparty.contracts.events.ChatMessagePayload;
import com.watchparty.contracts.events.EventEnvelope;
import com.watchparty.contracts.events.HostDisconnectWarningPayload;
import com.watchparty.contracts.events.HostUpdatedPayload;
import com.watchparty.contracts.events.RoomTerminatedPayload;
import com.watchparty.contracts.models.FailoverResolution;
import com.watchparty.contracts.models.HostDeviceManifest;
import com.watchparty.contracts.models.PlaybackStateVector;
import com.watchparty.core.domain.HostFailoverStateMachine;
import com.watchparty.core.domain.PlaybackSyncEngine;
import com.watchparty.core.entity.RoomDocument;
import com.watchparty.core.entity.RoomParticipantDocument;
import com.watchparty.core.entity.UserDocument;
import com.watchparty.core.redis.RedisEventPublisher;
import com.watchparty.core.redis.RedisStateRepository;
import com.watchparty.core.repository.RoomParticipantRepository;
import com.watchparty.core.repository.RoomRepository;
import com.watchparty.core.repository.UserRepository;
import com.watchparty.core.service.AdminTelemetryService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

@Service
public class HostFailoverServiceImpl implements HostFailoverService {

    private static final Logger log = LoggerFactory.getLogger(HostFailoverService.class);

    private final RoomRepository roomRepository;
    private final RoomParticipantRepository participantRepository;
    private final RedisStateRepository redisStateRepository;
    private final RedisEventPublisher eventPublisher;
    private final HostFailoverStateMachine stateMachine;
    private final UserRepository userRepository;
    private final AdminTelemetryService adminTelemetryService;
    private final PlaybackSyncEngine syncEngine;
    private final ScheduledExecutorService scheduler = Executors.newScheduledThreadPool(2);

    public HostFailoverServiceImpl(RoomRepository roomRepository,
                               RoomParticipantRepository participantRepository,
                               RedisStateRepository redisStateRepository,
                               RedisEventPublisher eventPublisher,
                               HostFailoverStateMachine stateMachine,
                               UserRepository userRepository,
                               AdminTelemetryService adminTelemetryService,
                               PlaybackSyncEngine syncEngine) {
        this.roomRepository = roomRepository;
        this.participantRepository = participantRepository;
        this.redisStateRepository = redisStateRepository;
        this.eventPublisher = eventPublisher;
        this.stateMachine = stateMachine;
        this.userRepository = userRepository;
        this.adminTelemetryService = adminTelemetryService;
        this.syncEngine = syncEngine;
    }

    @Override
    public void handleHostDisconnect(String roomId, String hostUserId, String deviceId) {
        RoomDocument room = roomRepository.findById(roomId).orElse(null);
        if (room == null || room.getStatus() == RoomStatus.TERMINATED) {
            log.info("Host disconnected from terminated or non-existent room {}. Ignoring.", roomId);
            return;
        }

        redisStateRepository.getRoomPlaybackState(roomId).ifPresent(vector -> {
            if (hostUserId.equals(vector.getHostUserId()) && deviceId.equals(vector.getPrimaryDeviceId())) {
                long now = System.currentTimeMillis();
                long deadline = now + (HostFailoverStateMachine.GRACE_PERIOD_SECONDS * 1000L);

                if (vector.getPlaybackState() == PlaybackState.PLAYING) {
                    double currentOffset = syncEngine.calculateTargetPosition(vector, now);
                    vector.setAnchorOffset(currentOffset);
                    vector.setAnchorEpoch(now);
                }

                vector.setPlaybackState(PlaybackState.PAUSED_DISCONNECTED);
                redisStateRepository.saveRoomPlaybackState(roomId, vector);

                HostDisconnectWarningPayload warning = HostDisconnectWarningPayload.builder()
                        .status(PlaybackState.PAUSED_DISCONNECTED)
                        .gracePeriodSeconds(HostFailoverStateMachine.GRACE_PERIOD_SECONDS)
                        .disconnectedAtEpoch(now)
                        .reconnectDeadlineEpoch(deadline)
                        .build();

                eventPublisher.publishSyncEvent(
                        roomId,
                        EventEnvelope.of("HOST_DISCONNECTED", roomId, "system", deviceId, warning)
                );

                String hostName = userRepository.findById(hostUserId)
                        .map(UserDocument::getFullName)
                        .orElse(hostUserId);

                ChatMessagePayload discChat = ChatMessagePayload.builder()
                        .messageId("msg_sys_" + UUID.randomUUID().toString().replace("-", "").substring(0, 10))
                        .senderId("system")
                        .senderName("System")
                        .text("⚠️ Host " + hostName + " unexpectedly disconnected. Playback paused for 30s grace period.")
                        .timestamp(System.currentTimeMillis())
                        .build();
                eventPublisher.publishChatEvent(roomId, EventEnvelope.of("CHAT_MESSAGE", roomId, "system", "system", discChat));

                log.info("Primary host disconnected in room {}. Initiated 30s grace pause and scheduled automatic failover.", roomId);

                // Automatically trigger failover check when 30 seconds grace period elapses
                scheduler.schedule(() -> {
                    try {
                        executeFailoverIfExpired(roomId);
                    } catch (Exception e) {
                        log.error("Error executing scheduled failover for room {}", roomId, e);
                    }
                }, HostFailoverStateMachine.GRACE_PERIOD_SECONDS, TimeUnit.SECONDS);
            }
        });
    }

    @Override
    public FailoverResolution executeFailoverIfExpired(String roomId) {
        String nodeInstanceId = "core-node-" + System.currentTimeMillis();
        boolean lockAcquired = redisStateRepository.acquireFailoverLock(roomId, nodeInstanceId, Duration.ofSeconds(30));
        if (!lockAcquired) {
            log.debug("Failover lock already held for room {}", roomId);
            return null;
        }

        try {
            RoomDocument room = roomRepository.findById(roomId).orElse(null);
            if (room == null || room.getStatus() == RoomStatus.TERMINATED) {
                return null;
            }

            PlaybackStateVector vector = redisStateRepository.getRoomPlaybackState(roomId).orElse(null);
            if (vector == null) {
                return null;
            }

            // If host has reconnected or stream is not in PAUSED_DISCONNECTED, do not failover
            if (vector.getPlaybackState() != PlaybackState.PAUSED_DISCONNECTED) {
                log.info("Failover check for room {}: Host actively connected (state: {}). No failover needed.", roomId, vector.getPlaybackState());
                return null;
            }

            // Check if host has an active secondary device
            Set<String> activeHostDevices = redisStateRepository.getUserDevices(roomId, vector.getHostUserId());
            String secondaryDev = vector.getSecondaryDeviceId();
            if ((secondaryDev == null || secondaryDev.isBlank()) && activeHostDevices.size() > 1) {
                secondaryDev = activeHostDevices.stream()
                        .filter(d -> !d.equals(vector.getPrimaryDeviceId()))
                        .findFirst().orElse(null);
            }

            HostDeviceManifest manifest = HostDeviceManifest.builder()
                    .hostUserId(vector.getHostUserId())
                    .primaryDeviceId(vector.getPrimaryDeviceId())
                    .secondaryDeviceId(secondaryDev)
                    .ownershipEpoch(vector.getOwnershipEpoch())
                    .build();

            List<RoomParticipantDocument> participants = participantRepository.findByRoomIdAndStatus(roomId, "CONNECTED");
            List<String> activeOtherUserIds = participants.stream()
                    .map(RoomParticipantDocument::getUserId)
                    .filter(uid -> !uid.equals(manifest.getHostUserId()))
                    .collect(Collectors.toList());

            FailoverResolution resolution = stateMachine.evaluateFailover(manifest, activeOtherUserIds);

            if (resolution.getAction() == FailoverAction.PROMOTE_SECONDARY_DEVICE) {
                vector.setPrimaryDeviceId(resolution.getNewPrimaryDeviceId());
                vector.setSecondaryDeviceId(null);
                vector.setOwnershipEpoch(resolution.getNewEpoch());
                vector.setPlaybackState(PlaybackState.PAUSED);
                redisStateRepository.saveRoomPlaybackState(roomId, vector);

                room.setOwnershipEpoch(resolution.getNewEpoch());
                roomRepository.save(room);

                HostUpdatedPayload payload = HostUpdatedPayload.builder()
                        .hostUserId(resolution.getNewHostUserId())
                        .primaryDeviceId(resolution.getNewPrimaryDeviceId())
                        .secondaryDeviceId(null)
                        .ownershipEpoch(resolution.getNewEpoch())
                        .reason(resolution.getReason())
                        .build();
                eventPublisher.publishSyncEvent(roomId, EventEnvelope.of("HOST_UPDATED", roomId, "system", resolution.getNewPrimaryDeviceId(), payload));

                ChatMessagePayload sysChat = ChatMessagePayload.builder()
                        .messageId("msg_sys_" + UUID.randomUUID().toString().replace("-", "").substring(0, 10))
                        .senderId("system")
                        .senderName("System")
                        .text("Primary host disconnected. Host ownership automatically transferred to companion device " + resolution.getNewPrimaryDeviceId() + ".")
                        .timestamp(System.currentTimeMillis())
                        .build();
                eventPublisher.publishChatEvent(roomId, EventEnvelope.of("CHAT_MESSAGE", roomId, "system", "system", sysChat));

                log.info("Room {}: Secondary device {} promoted to Primary Host.", roomId, resolution.getNewPrimaryDeviceId());

            } else if (resolution.getAction() == FailoverAction.TERMINATE_ROOM) {
                room.setStatus(RoomStatus.TERMINATED);
                room.setTerminatedAt(Instant.now());
                roomRepository.save(room);

                vector.setPlaybackState(PlaybackState.PAUSED_DISCONNECTED);
                redisStateRepository.saveRoomPlaybackState(roomId, vector);

                RoomTerminatedPayload payload = RoomTerminatedPayload.builder()
                        .roomId(roomId)
                        .reason(resolution.getReason())
                        .terminatedAtEpoch(System.currentTimeMillis())
                        .build();

                eventPublisher.publishSyncEvent(roomId, EventEnvelope.of("ROOM_TERMINATED", roomId, "system", "system", payload));
                eventPublisher.publishChatEvent(roomId, EventEnvelope.of("ROOM_TERMINATED", roomId, "system", "system", payload));
                adminTelemetryService.recordRoomAnalytics(roomId, room);
                log.info("Room {} terminated because host failed to reconnect after 30s grace time.", roomId);
            }

            return resolution;
        } finally {
            redisStateRepository.releaseFailoverLock(roomId);
        }
    }
}
