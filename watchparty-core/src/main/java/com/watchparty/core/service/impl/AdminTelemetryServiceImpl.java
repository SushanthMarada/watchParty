package com.watchparty.core.service.impl;

import com.watchparty.core.service.AdminTelemetryService;

import com.watchparty.contracts.dto.AdminRoomTelemetryResponse;
import com.watchparty.contracts.enums.RoomStatus;
import com.watchparty.contracts.errors.RoomNotFoundException;
import com.watchparty.contracts.models.PlaybackStateVector;
import com.watchparty.contracts.models.UserDeviceManifest;
import com.watchparty.core.entity.RoomAnalyticsDocument;
import com.watchparty.core.entity.RoomDocument;
import com.watchparty.core.entity.RoomParticipantDocument;
import com.watchparty.core.entity.UserDocument;
import com.watchparty.core.redis.RedisStateRepository;
import com.watchparty.core.repository.ChatMessageRepository;
import com.watchparty.core.repository.RoomAnalyticsRepository;
import com.watchparty.core.repository.RoomParticipantRepository;
import com.watchparty.core.repository.RoomRepository;
import com.watchparty.core.repository.UserRepository;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.*;

@Service
public class AdminTelemetryServiceImpl implements AdminTelemetryService {

    private final RoomRepository roomRepository;
    private final RoomParticipantRepository participantRepository;
    private final RedisStateRepository redisStateRepository;
    private final RoomAnalyticsRepository roomAnalyticsRepository;
    private final ChatMessageRepository chatMessageRepository;
    private final UserRepository userRepository;

    public AdminTelemetryServiceImpl(RoomRepository roomRepository,
                                 RoomParticipantRepository participantRepository,
                                 RedisStateRepository redisStateRepository,
                                 RoomAnalyticsRepository roomAnalyticsRepository,
                                 ChatMessageRepository chatMessageRepository,
                                 UserRepository userRepository) {
        this.roomRepository = roomRepository;
        this.participantRepository = participantRepository;
        this.redisStateRepository = redisStateRepository;
        this.roomAnalyticsRepository = roomAnalyticsRepository;
        this.chatMessageRepository = chatMessageRepository;
        this.userRepository = userRepository;
    }

    @Override
    public List<RoomDocument> listActiveRooms() {
        return roomRepository.findByStatus(RoomStatus.ACTIVE);
    }

    @Override
    public AdminRoomTelemetryResponse inspectRoomTelemetry(String roomId) {
        RoomDocument room = roomRepository.findById(roomId)
                .orElseThrow(() -> new RoomNotFoundException("Room not found: " + roomId));

        PlaybackStateVector vector = redisStateRepository.getRoomPlaybackState(roomId).orElse(null);
        String primaryDeviceId = vector != null ? vector.getPrimaryDeviceId() : null;
        String secondaryDeviceId = vector != null ? vector.getSecondaryDeviceId() : null;

        List<RoomParticipantDocument> participants = participantRepository.findByRoomIdAndStatus(roomId, "CONNECTED");
        int totalUsers = participants.size();

        List<UserDeviceManifest> userDevices = new ArrayList<>();
        for (RoomParticipantDocument p : participants) {
            Set<String> devices = redisStateRepository.getUserDevices(roomId, p.getUserId());
            userDevices.add(new UserDeviceManifest(p.getUserId(), devices));
        }

        long durationSeconds = Duration.between(room.getCreatedAt(), Instant.now()).getSeconds();
        long totalReactions = redisStateRepository.getReactionCount(roomId);
        Map<String, Long> userReactions = redisStateRepository.getUserReactionCounts(roomId);

        double durationMinutes = Math.max(1.0, durationSeconds / 60.0);
        double activeUsersCount = Math.max(1.0, (double) totalUsers);
        double rpm = totalReactions / (activeUsersCount * durationMinutes);
        double reactionsPerUser = totalUsers > 0 ? ((double) totalReactions / totalUsers) : 0.0;

        return AdminRoomTelemetryResponse.builder()
                .roomId(roomId)
                .contentId(room.getContentId())
                .title(room.getTitle())
                .status(room.getStatus())
                .hostUserId(room.getHostUserId())
                .primaryDeviceId(primaryDeviceId)
                .secondaryDeviceId(secondaryDeviceId)
                .totalUsers(totalUsers)
                .userDevices(userDevices)
                .reactionsPerUserPerMin(rpm)
                .reactionsPerUser(reactionsPerUser)
                .userReactions(userReactions)
                .durationSeconds(durationSeconds)
                .createdAt(room.getCreatedAt())
                .build();
    }

    @Override
    public void recordRoomAnalytics(String roomId, RoomDocument room) {
        if (room == null) return;

        long totalChat = chatMessageRepository.countByRoomId(roomId);
        long totalReactions = redisStateRepository.getReactionCount(roomId);
        Map<String, Long> userReactions = redisStateRepository.getUserReactionCounts(roomId);

        Instant end = room.getTerminatedAt() != null ? room.getTerminatedAt() : Instant.now();
        long duration = Math.max(0, Duration.between(room.getCreatedAt(), end).getSeconds());

        List<RoomParticipantDocument> participants = participantRepository.findByRoomId(roomId);
        List<RoomAnalyticsDocument.UserInteractionSummary> summaries = new ArrayList<>();

        for (RoomParticipantDocument p : participants) {
            long userChat = chatMessageRepository.countByRoomIdAndSenderId(roomId, p.getUserId());
            long userReact = userReactions.getOrDefault(p.getUserId(), 0L);

            String userName = userRepository.findById(p.getUserId())
                    .map(UserDocument::getFullName)
                    .orElse(p.getUserId());

            Instant pStart = p.getJoinedAt() != null ? p.getJoinedAt() : room.getCreatedAt();
            Instant pEnd = p.getLeftAt() != null ? p.getLeftAt() : end;
            long partTime = Math.max(0, Duration.between(pStart, pEnd).getSeconds());

            summaries.add(RoomAnalyticsDocument.UserInteractionSummary.builder()
                    .userId(p.getUserId())
                    .userName(userName)
                    .role(p.getRole() != null ? p.getRole().name() : "PARTICIPANT")
                    .chatCount(userChat)
                    .reactionCount(userReact)
                    .participationTimeSeconds(partTime)
                    .build());
        }

        RoomAnalyticsDocument analytics = RoomAnalyticsDocument.builder()
                .id(roomId)
                .roomId(roomId)
                .title(room.getTitle())
                .contentId(room.getContentId())
                .hostUserId(room.getHostUserId())
                .totalParticipants(participants.size())
                .totalChatMessages(totalChat)
                .totalReactions(totalReactions)
                .durationSeconds(duration)
                .userInteractions(summaries)
                .createdAt(room.getCreatedAt())
                .endedAt(end)
                .build();

        roomAnalyticsRepository.save(analytics);
    }

    @Override
    public Optional<RoomAnalyticsDocument> getRoomAnalytics(String roomId) {
        return roomAnalyticsRepository.findByRoomId(roomId);
    }
}
