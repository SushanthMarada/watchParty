package com.watchparty.core.service;

import com.watchparty.contracts.enums.RoomStatus;
import com.watchparty.contracts.models.PlaybackStateVector;
import com.watchparty.core.entity.RoomDocument;
import com.watchparty.core.entity.RoomParticipantDocument;
import com.watchparty.core.redis.RedisStateRepository;
import com.watchparty.core.repository.RoomParticipantRepository;
import com.watchparty.core.repository.RoomRepository;
import com.watchparty.core.service.impl.AdminTelemetryServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AdminTelemetryServiceTest {

    @Mock private RoomRepository roomRepository;
    @Mock private RoomParticipantRepository participantRepository;
    @Mock private RedisStateRepository redisStateRepository;
    @Mock private com.watchparty.core.repository.RoomAnalyticsRepository roomAnalyticsRepository;
    @Mock private com.watchparty.core.repository.ChatMessageRepository chatMessageRepository;
    @Mock private com.watchparty.core.repository.UserRepository userRepository;

    private AdminTelemetryService adminTelemetryService;

    @BeforeEach
    void setUp() {
        adminTelemetryService = new AdminTelemetryServiceImpl(
                roomRepository, participantRepository, redisStateRepository,
                roomAnalyticsRepository, chatMessageRepository, userRepository
        );
    }

    @Test
    @DisplayName("Should inspect room telemetry and compute device counts and RPM")
    void testInspectRoomTelemetry() {
        Instant createdAt = Instant.now().minusSeconds(180); // 3 minutes ago
        RoomDocument room = RoomDocument.builder()
                .id("rm_101")
                .contentId("mov_1")
                .title("Interstellar")
                .hostUserId("usr_host_1")
                .maxParticipants(50)
                .status(RoomStatus.ACTIVE)
                .ownershipEpoch(1L)
                .createdAt(createdAt)
                .updatedAt(Instant.now())
                .build();
        when(roomRepository.findById("rm_101")).thenReturn(Optional.of(room));

        PlaybackStateVector vector = PlaybackStateVector.builder()
                .primaryDeviceId("dev_tv_01")
                .secondaryDeviceId("dev_phone_02")
                .build();
        when(redisStateRepository.getRoomPlaybackState("rm_101")).thenReturn(Optional.of(vector));

        RoomParticipantDocument p1 = RoomParticipantDocument.builder().roomId("rm_101").userId("usr_host_1").primaryDeviceId("dev_tv_01").joinedAt(createdAt).build();
        RoomParticipantDocument p2 = RoomParticipantDocument.builder().roomId("rm_101").userId("usr_part_2").primaryDeviceId("dev_ios_03").joinedAt(createdAt).build();
        when(participantRepository.findByRoomIdAndStatus("rm_101", "CONNECTED")).thenReturn(List.of(p1, p2));

        when(redisStateRepository.getUserDevices("rm_101", "usr_host_1")).thenReturn(Set.of("dev_tv_01", "dev_phone_02"));
        when(redisStateRepository.getUserDevices("rm_101", "usr_part_2")).thenReturn(Set.of("dev_ios_03"));
        when(redisStateRepository.getReactionCount("rm_101")).thenReturn(30L); // 30 reactions over 3 mins for 2 users -> RPM = 30 / (2 * 3) = 5.0

        var res = adminTelemetryService.inspectRoomTelemetry("rm_101");

        assertThat(res.getTotalUsers()).isEqualTo(2);
        assertThat(res.getUserDevices()).hasSize(2);
        assertThat(res.getUserDevices().get(0).getDeviceCount()).isEqualTo(2);
        assertThat(res.getUserDevices().get(1).getDeviceCount()).isEqualTo(1);
        assertThat(res.getReactionsPerUserPerMin()).isEqualTo(5.0);
    }
}
