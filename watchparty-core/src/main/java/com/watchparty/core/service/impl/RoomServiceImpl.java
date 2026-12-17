package com.watchparty.core.service.impl;

import com.watchparty.core.service.RoomService;

import com.watchparty.contracts.dto.*;
import com.watchparty.contracts.enums.DeviceRole;
import com.watchparty.contracts.enums.PlaybackState;
import com.watchparty.contracts.enums.RoomStatus;
import com.watchparty.contracts.enums.UserRole;
import com.watchparty.contracts.errors.ErrorCode;
import com.watchparty.contracts.errors.RoomCapacityExceededException;
import com.watchparty.contracts.errors.RoomNotFoundException;
import com.watchparty.contracts.errors.WatchPartyException;
import com.watchparty.contracts.events.ChatMessagePayload;
import com.watchparty.contracts.events.EventEnvelope;
import com.watchparty.contracts.events.HostUpdatedPayload;
import com.watchparty.contracts.events.RoomTerminatedPayload;
import com.watchparty.contracts.events.SyncStatePayload;
import com.watchparty.contracts.models.ConnectionTicket;
import com.watchparty.contracts.models.HostDeviceManifest;
import com.watchparty.contracts.models.PlaybackStateVector;
import com.watchparty.core.domain.HostDeviceManager;
import com.watchparty.core.domain.PhoneInviteValidator;
import com.watchparty.core.entity.RoomDocument;
import com.watchparty.core.entity.RoomInvitationDocument;
import com.watchparty.core.entity.RoomParticipantDocument;
import com.watchparty.core.entity.UserDocument;
import com.watchparty.core.redis.RedisEventPublisher;
import com.watchparty.core.redis.RedisStateRepository;
import com.watchparty.core.repository.RoomInvitationRepository;
import com.watchparty.core.repository.RoomParticipantRepository;
import com.watchparty.core.repository.RoomRepository;
import com.watchparty.core.repository.UserRepository;
import com.watchparty.core.service.AdminTelemetryService;
import com.watchparty.core.service.RoomService;
import com.watchparty.core.service.SubscriptionService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.*;

@Service
public class RoomServiceImpl implements RoomService {

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final String WS_GATEWAY_URL_DEFAULT = "ws://localhost:8081/ws/room/%s";

    private final RoomRepository roomRepository;
    private final RoomParticipantRepository participantRepository;
    private final RoomInvitationRepository invitationRepository;
    private final UserRepository userRepository;
    private final RedisStateRepository redisStateRepository;
    private final RedisEventPublisher eventPublisher;
    private final SubscriptionService subscriptionService;
    private final HostDeviceManager hostDeviceManager;
    private final PhoneInviteValidator phoneInviteValidator;
    private final AdminTelemetryService adminTelemetryService;

    @Value("${watchparty.ws.gateway.url-template:ws://localhost:8081/ws/room/%s}")
    private String wsGatewayUrlTemplate = WS_GATEWAY_URL_DEFAULT;

    public RoomServiceImpl(RoomRepository roomRepository,
                       RoomParticipantRepository participantRepository,
                           RoomInvitationRepository invitationRepository,
                           UserRepository userRepository,
                       RedisStateRepository redisStateRepository,
                       RedisEventPublisher eventPublisher,
                       SubscriptionService subscriptionService,
                       HostDeviceManager hostDeviceManager,
                       PhoneInviteValidator phoneInviteValidator,
                       AdminTelemetryService adminTelemetryService) {
        this.roomRepository = roomRepository;
        this.participantRepository = participantRepository;
        this.invitationRepository = invitationRepository;
        this.userRepository = userRepository;
        this.redisStateRepository = redisStateRepository;
        this.eventPublisher = eventPublisher;
        this.subscriptionService = subscriptionService;
        this.hostDeviceManager = hostDeviceManager;
        this.phoneInviteValidator = phoneInviteValidator;
        this.adminTelemetryService = adminTelemetryService;
    }

    @Override
    public RoomCreateResponse createRoom(String userId, RoomCreateRequest request) {
        subscriptionService.checkSubscription(userId);

        String roomId = generateSecureRoomId();
        Instant now = Instant.now();
        int maxParticipants = request.getMaxParticipants() > 0 ? request.getMaxParticipants() : 100;

        RoomDocument room = RoomDocument.builder()
                .id(roomId)
                .contentId(request.getContentId())
                .title(request.getTitle())
                .hostUserId(userId)
                .maxParticipants(maxParticipants)
                .status(RoomStatus.ACTIVE)
                .ownershipEpoch(1L)
                .createdAt(now)
                .updatedAt(now)
                .build();
        roomRepository.save(room);

        boolean isLiveStream = request.getContentId() != null && request.getContentId().startsWith("live_");
        PlaybackState initialPlaybackState = isLiveStream ? PlaybackState.PLAYING : PlaybackState.PAUSED;

        // Initialize authoritative playback state vector in Redis
        PlaybackStateVector initialVector = PlaybackStateVector.builder()
                .contentId(request.getContentId())
                .playbackState(initialPlaybackState)
                .anchorOffset(0.0)
                .anchorEpoch(System.currentTimeMillis())
                .playbackRate(1.0)
                .sequenceNumber(0L)
                .ownershipEpoch(1L)
                .hostUserId(userId)
                .primaryDeviceId("default")
                .build();
        redisStateRepository.saveRoomPlaybackState(roomId, initialVector);

        return new RoomCreateResponse(
                roomId, request.getContentId(), request.getTitle(), userId,
                maxParticipants, RoomStatus.ACTIVE, now
        );
    }

    @Override
    public InviteResponse sendInvites(String roomId, String hostUserId, InviteRequest request) {
        RoomDocument room = getRoomOrThrow(roomId);
        if (!room.getHostUserId().equals(hostUserId)) {
            throw new WatchPartyException(ErrorCode.ERR_UNAUTHORIZED, "Only host can send room invitations");
        }

        List<InviteDetail> details = new ArrayList<>();
        Instant now = Instant.now();
        Instant expiresAt = now.plus(Duration.ofHours(2));

        for (String phone : request.getPhoneNumbers()) {
            String e164 = phoneInviteValidator.sanitizeAndValidate(phone);
            String token = "inv_" + UUID.randomUUID().toString().replace("-", "").substring(0, 16);
            String deepLink = "http://localhost:8080/?roomId=" + roomId + "&token=" + token;

            RoomInvitationDocument invitation = RoomInvitationDocument.builder()
                    .roomId(roomId)
                    .inviterUserId(hostUserId)
                    .phoneNumberE164(e164)
                    .inviteToken(token)
                    .status("PENDING")
                    .createdAt(now)
                    .expiresAt(expiresAt)
                    .build();
            invitationRepository.save(invitation);

            details.add(new InviteDetail(e164, token, deepLink, expiresAt));
        }

        return new InviteResponse(roomId, details);
    }

    @Override
    public JoinRoomResponse joinRoom(String roomId, String userId, JoinRoomRequest request) {
        RoomDocument room = getRoomOrThrow(roomId);

        if (room.getStatus() == RoomStatus.TERMINATED) {
            throw new WatchPartyException(ErrorCode.ERR_ROOM_NOT_FOUND, "Room has been terminated");
        }

        long activeCount = participantRepository.countByRoomIdAndStatus(roomId, "CONNECTED");
        if (activeCount >= room.getMaxParticipants()) {
            throw new RoomCapacityExceededException("Room capacity exceeded. Max participants: " + room.getMaxParticipants());
        }

        boolean isHost = room.getHostUserId().equals(userId);
        if (!isHost) {
            validateInvitation(roomId, userId, request.getInviteToken());
        }
        UserRole userRole = isHost ? UserRole.HOST : UserRole.PARTICIPANT;
        String deviceId = request.getDeviceId();
        Set<String> activeDevices = redisStateRepository.getUserDevices(roomId, userId);
        if (isHost) {
            hostDeviceManager.validateHostDeviceCapacity(activeDevices, deviceId);
        } else {
            hostDeviceManager.validateParticipantDeviceCapacity(activeDevices, deviceId);
        }

        // Automatic device role resolution:
        // For Host: first device is PRIMARY; second device is SECONDARY.
        DeviceRole deviceRole = request.getDeviceRole();
        if (isHost) {
            if (activeDevices.isEmpty() || activeDevices.contains(deviceId)) {
                deviceRole = (deviceRole != null) ? deviceRole : DeviceRole.PRIMARY;
            } else {
                // Host connecting a second device while first device is active
                deviceRole = DeviceRole.SECONDARY;
            }
        } else {
            deviceRole = DeviceRole.PRIMARY;
        }

        // Update Redis vector primary/secondary and restore from PAUSED_DISCONNECTED if needed
        if (isHost) {
            final DeviceRole finalDeviceRole = deviceRole;
            redisStateRepository.getRoomPlaybackState(roomId).ifPresent(vector -> {
                boolean stateRestored = false;
                if (vector.getPlaybackState() == PlaybackState.PAUSED_DISCONNECTED) {
                    vector.setPlaybackState(PlaybackState.PAUSED);
                    stateRestored = true;
                }

                // If connecting as PRIMARY, or if previous primary device is not active, set this device as primary
                boolean previousPrimaryActive = vector.getPrimaryDeviceId() != null && activeDevices.contains(vector.getPrimaryDeviceId());
                if (finalDeviceRole == DeviceRole.PRIMARY || !previousPrimaryActive || "default".equals(vector.getPrimaryDeviceId())) {
                    vector.setPrimaryDeviceId(deviceId);
                } else if (finalDeviceRole == DeviceRole.SECONDARY && (vector.getSecondaryDeviceId() == null || !vector.getSecondaryDeviceId().equals(deviceId))) {
                    vector.setSecondaryDeviceId(deviceId);
                }
                redisStateRepository.saveRoomPlaybackState(roomId, vector);

                if (stateRestored) {
                    SyncStatePayload syncPayload = SyncStatePayload.builder()
                            .contentId(vector.getContentId())
                            .playbackState(PlaybackState.PAUSED)
                            .anchorOffset(vector.getAnchorOffset())
                            .anchorEpoch(vector.getAnchorEpoch())
                            .playbackRate(vector.getPlaybackRate())
                            .sequenceNumber(vector.getSequenceNumber())
                            .ownershipEpoch(vector.getOwnershipEpoch())
                            .hostUserId(userId)
                            .primaryDeviceId(vector.getPrimaryDeviceId())
                            .build();
                    eventPublisher.publishSyncEvent(roomId, EventEnvelope.of("SYNC_STATE", roomId, userId, deviceId, syncPayload));
                }
            });
        }

        // Register device in Redis & Mongo
        redisStateRepository.registerUserDevice(roomId, userId, deviceId);

        Optional<RoomParticipantDocument> existing = participantRepository.findByRoomIdAndUserId(roomId, userId);
        if (existing.isPresent()) {
            RoomParticipantDocument doc = existing.get();
            doc.setStatus("CONNECTED");
            if (isHost && deviceRole == DeviceRole.SECONDARY) {
                doc.setSecondaryDeviceId(deviceId);
            } else {
                doc.setPrimaryDeviceId(deviceId);
            }
            participantRepository.save(doc);
        } else {
            RoomParticipantDocument doc = RoomParticipantDocument.builder()
                    .roomId(roomId)
                    .userId(userId)
                    .role(userRole)
                    .primaryDeviceId(deviceId)
                    .joinedAt(Instant.now())
                    .status("CONNECTED")
                    .build();
            if (isHost && deviceRole == DeviceRole.SECONDARY) {
                doc.setSecondaryDeviceId(deviceId);
            }
            participantRepository.save(doc);
        }

        // Issue single-use connection ticket (TTL 60s)
        String ticketId = "tkt_" + UUID.randomUUID().toString().replace("-", "");
        ConnectionTicket ticket = ConnectionTicket.builder()
                .ticketId(ticketId)
                .userId(userId)
                .roomId(roomId)
                .role(userRole)
                .deviceRole(deviceRole)
                .deviceId(deviceId)
                .issuedAt(System.currentTimeMillis())
                .expiresAt(System.currentTimeMillis() + 60000)
                .build();
        redisStateRepository.saveConnectionTicket(ticket, Duration.ofSeconds(60));

        String wsUrl = String.format(wsGatewayUrlTemplate, roomId);
        return new JoinRoomResponse(roomId, userId, ticketId, wsUrl, 60);
    }

    @Override
    public void leaveRoom(String roomId, String userId, String deviceId) {
        redisStateRepository.removeUserDevice(roomId, userId, deviceId);

        Optional<RoomDocument> roomOpt = roomRepository.findById(roomId);
        if (roomOpt.isPresent()) {
            RoomDocument room = roomOpt.get();
            boolean isHost = room.getHostUserId().equals(userId);
            Set<String> remainingDevices = redisStateRepository.getUserDevices(roomId, userId);

            if (isHost) {
                if (remainingDevices.isEmpty()) {
                    // Host has left from all devices -> transition room to TERMINATED and notify all participants
                    room.setStatus(RoomStatus.TERMINATED);
                    room.setTerminatedAt(Instant.now());
                    roomRepository.save(room);

                    redisStateRepository.getRoomPlaybackState(roomId).ifPresent(vector -> {
                        vector.setPlaybackState(PlaybackState.PAUSED_DISCONNECTED);
                        redisStateRepository.saveRoomPlaybackState(roomId, vector);
                    });

                    RoomTerminatedPayload payload = RoomTerminatedPayload.builder()
                            .roomId(roomId)
                            .reason("Host left the watch party from all devices")
                            .terminatedAtEpoch(System.currentTimeMillis())
                            .build();

                    eventPublisher.publishSyncEvent(roomId, EventEnvelope.of("ROOM_TERMINATED", roomId, userId, deviceId, payload));
                    eventPublisher.publishChatEvent(roomId, EventEnvelope.of("ROOM_TERMINATED", roomId, userId, deviceId, payload));

                    // Persist room analytics to MongoDB
                    adminTelemetryService.recordRoomAnalytics(roomId, room);
                } else {
                    // Host still has another device connected. If the primary device left, transfer primary ownership
                    redisStateRepository.getRoomPlaybackState(roomId).ifPresent(vector -> {
                        if (deviceId != null && deviceId.equals(vector.getPrimaryDeviceId())) {
                            String remainingDevice = remainingDevices.iterator().next();
                            long newEpoch = vector.getOwnershipEpoch() + 1L;
                            vector.setPrimaryDeviceId(remainingDevice);
                            vector.setSecondaryDeviceId(null);
                            vector.setOwnershipEpoch(newEpoch);
                            redisStateRepository.saveRoomPlaybackState(roomId, vector);

                            room.setOwnershipEpoch(newEpoch);
                            room.setUpdatedAt(Instant.now());
                            roomRepository.save(room);

                            HostUpdatedPayload payload = HostUpdatedPayload.builder()
                                    .hostUserId(userId)
                                    .primaryDeviceId(remainingDevice)
                                    .secondaryDeviceId(null)
                                    .ownershipEpoch(newEpoch)
                                    .reason("Primary device left; ownership transferred to remaining host device")
                                    .build();
                            eventPublisher.publishSyncEvent(roomId, EventEnvelope.of("HOST_UPDATED", roomId, userId, remainingDevice, payload));
                        }
                    });
                }
            }

            if (remainingDevices.isEmpty()) {
                String userName = userRepository.findById(userId)
                        .map(UserDocument::getFullName)
                        .orElse(userId);

                String leaveText = isHost
                        ? "Host " + userName + " left the room. Watch Party ended."
                        : userName + " left the watch party.";

                ChatMessagePayload leaveChat = ChatMessagePayload.builder()
                        .messageId("msg_sys_" + UUID.randomUUID().toString().replace("-", "").substring(0, 10))
                        .senderId("system")
                        .senderName("System")
                        .text(leaveText)
                        .timestamp(System.currentTimeMillis())
                        .build();

                eventPublisher.publishChatEvent(roomId, EventEnvelope.of("CHAT_MESSAGE", roomId, "system", "system", leaveChat));

                participantRepository.findByRoomIdAndUserId(roomId, userId).ifPresent(p -> {
                    p.setStatus("LEFT");
                    p.setLeftAt(Instant.now());
                    participantRepository.save(p);
                });
            }
        }
    }

    @Override
    public DeviceSwitchResponse switchPrimaryDevice(String roomId, String hostUserId, DeviceSwitchRequest request) {
        RoomDocument room = getRoomOrThrow(roomId);
        if (!room.getHostUserId().equals(hostUserId)) {
            throw new WatchPartyException(ErrorCode.ERR_UNAUTHORIZED, "Only host can switch primary device");
        }

        PlaybackStateVector vector = redisStateRepository.getRoomPlaybackState(roomId)
                .orElseThrow(() -> new RoomNotFoundException("Room state not found"));

        HostDeviceManifest currentManifest = HostDeviceManifest.builder()
                .hostUserId(hostUserId)
                .primaryDeviceId(vector.getPrimaryDeviceId())
                .secondaryDeviceId(vector.getSecondaryDeviceId())
                .ownershipEpoch(vector.getOwnershipEpoch())
                .build();

        HostDeviceManifest updatedManifest = hostDeviceManager.switchPrimaryDevice(currentManifest, request.getTargetDeviceId());

        // Pause stream on ownership transfer for 3s stabilization
        vector.setPlaybackState(PlaybackState.PAUSED);
        vector.setPrimaryDeviceId(updatedManifest.getPrimaryDeviceId());
        vector.setSecondaryDeviceId(updatedManifest.getSecondaryDeviceId());
        vector.setOwnershipEpoch(updatedManifest.getOwnershipEpoch());
        redisStateRepository.saveRoomPlaybackState(roomId, vector);

        // Update Mongo room document
        room.setOwnershipEpoch(updatedManifest.getOwnershipEpoch());
        room.setUpdatedAt(Instant.now());
        roomRepository.save(room);

        // Broadcast HOST_UPDATED to room with 3s stabilization notice
        HostUpdatedPayload hostUpdatedPayload = new HostUpdatedPayload(
                hostUserId, updatedManifest.getPrimaryDeviceId(),
                updatedManifest.getSecondaryDeviceId(), updatedManifest.getOwnershipEpoch(),
                "Primary host control transferred. Stream paused 3s for stabilization."
        );
        eventPublisher.publishSyncEvent(roomId, EventEnvelope.of("HOST_UPDATED", roomId, hostUserId, updatedManifest.getPrimaryDeviceId(), hostUpdatedPayload));

        // Broadcast SYNC_STATE (PAUSED)
        SyncStatePayload syncPayload = SyncStatePayload.builder()
                .contentId(vector.getContentId())
                .playbackState(PlaybackState.PAUSED)
                .anchorOffset(vector.getAnchorOffset())
                .anchorEpoch(vector.getAnchorEpoch())
                .playbackRate(vector.getPlaybackRate())
                .sequenceNumber(vector.getSequenceNumber() + 1L)
                .ownershipEpoch(updatedManifest.getOwnershipEpoch())
                .hostUserId(hostUserId)
                .primaryDeviceId(updatedManifest.getPrimaryDeviceId())
                .build();
        eventPublisher.publishSyncEvent(roomId, EventEnvelope.of("SYNC_STATE", roomId, hostUserId, updatedManifest.getPrimaryDeviceId(), syncPayload));

        return new DeviceSwitchResponse(
                "SUCCESS", roomId, hostUserId, currentManifest.getPrimaryDeviceId(),
                updatedManifest.getPrimaryDeviceId(), updatedManifest.getOwnershipEpoch(), Instant.now()
        );
    }

    @Override
    public RoomDocument getRoomOrThrow(String roomId) {
        return roomRepository.findById(roomId)
                .orElseThrow(() -> new RoomNotFoundException("Room with id '" + roomId + "' not found"));
    }

    private void validateInvitation(String roomId, String userId, String inviteToken) {
        UserDocument user = userRepository.findById(userId)
                .orElseThrow(() -> new WatchPartyException(ErrorCode.ERR_UNAUTHORIZED, "Authenticated user not found"));

        if (inviteToken != null && !inviteToken.isBlank()) {
            RoomInvitationDocument invitation = invitationRepository.findByInviteToken(inviteToken)
                    .filter(saved -> roomId.equals(saved.getRoomId()))
                    .filter(saved -> "PENDING".equals(saved.getStatus()) || "ACCEPTED".equals(saved.getStatus()))
                    .filter(saved -> saved.getExpiresAt() != null && saved.getExpiresAt().isAfter(Instant.now()))
                    .orElseThrow(() -> new WatchPartyException(
                            ErrorCode.ERR_INVALID_INVITATION,
                            "Invitation link is invalid or expired"
                    ));

            if (!invitation.getPhoneNumberE164().equalsIgnoreCase(user.getPhoneNumberE164())) {
                throw new WatchPartyException(
                        ErrorCode.ERR_INVALID_INVITATION,
                        "Invitation link was issued to a different mobile number or username (" + invitation.getPhoneNumberE164() + ")"
                );
            }

            invitation.setStatus("ACCEPTED");
            invitationRepository.save(invitation);
        } else {
            // Joining by Room ID: ensure user was invited to this room by host
            List<RoomInvitationDocument> userInvites = invitationRepository.findByRoomIdAndPhoneNumberE164(roomId, user.getPhoneNumberE164());
            RoomInvitationDocument validInvite = userInvites.stream()
                    .filter(inv -> "PENDING".equals(inv.getStatus()) || "ACCEPTED".equals(inv.getStatus()))
                    .filter(inv -> inv.getExpiresAt() != null && inv.getExpiresAt().isAfter(Instant.now()))
                    .findFirst()
                    .orElseThrow(() -> new WatchPartyException(
                            ErrorCode.ERR_INVALID_INVITATION,
                            "User '" + user.getPhoneNumberE164() + "' is not invited to this watch party"
                    ));

            validInvite.setStatus("ACCEPTED");
            invitationRepository.save(validInvite);
        }
    }

    private String generateSecureRoomId() {
        byte[] bytes = new byte[6];
        RANDOM.nextBytes(bytes);
        StringBuilder sb = new StringBuilder("rm_");
        for (byte b : bytes) {
            sb.append(String.format("%02x", b));
        }
        return sb.toString();
    }
}
