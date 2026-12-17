package com.watchparty.core.service;

import com.watchparty.contracts.enums.FailoverAction;
import com.watchparty.contracts.enums.PlaybackState;
import com.watchparty.contracts.enums.RoomStatus;
import com.watchparty.contracts.models.PlaybackStateVector;
import com.watchparty.core.domain.HostFailoverStateMachine;
import com.watchparty.core.entity.RoomDocument;
import com.watchparty.core.entity.RoomParticipantDocument;
import com.watchparty.core.redis.RedisEventPublisher;
import com.watchparty.core.redis.RedisStateRepository;
import com.watchparty.core.repository.RoomParticipantRepository;
import com.watchparty.core.repository.RoomRepository;
import com.watchparty.core.service.impl.HostFailoverServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class HostFailoverServiceTest {

    @Mock private RoomRepository roomRepository;
    @Mock private RoomParticipantRepository participantRepository;
    @Mock private RedisStateRepository redisStateRepository;
    @Mock private RedisEventPublisher eventPublisher;
    @Mock private com.watchparty.core.repository.UserRepository userRepository;
    @Mock private AdminTelemetryService adminTelemetryService;

    private HostFailoverStateMachine stateMachine;
    private com.watchparty.core.domain.PlaybackSyncEngine syncEngine;
    private HostFailoverService failoverService;

    @BeforeEach
    void setUp() {
        stateMachine = new HostFailoverStateMachine();
        syncEngine = new com.watchparty.core.domain.PlaybackSyncEngine();
        failoverService = new HostFailoverServiceImpl(
                roomRepository, participantRepository, redisStateRepository,
                eventPublisher, stateMachine, userRepository, adminTelemetryService,
                syncEngine
        );
    }

    @Test
    @DisplayName("Should transition state to PAUSED_DISCONNECTED and broadcast warning on host drop")
    void testHandleHostDisconnect_EmitsWarning() {
        RoomDocument room = RoomDocument.builder().id("rm_101").status(RoomStatus.ACTIVE).build();
        when(roomRepository.findById("rm_101")).thenReturn(Optional.of(room));

        PlaybackStateVector vector = PlaybackStateVector.builder()
                .hostUserId("usr_host_1")
                .primaryDeviceId("dev_web_01")
                .playbackState(PlaybackState.PLAYING)
                .build();
        when(redisStateRepository.getRoomPlaybackState("rm_101")).thenReturn(Optional.of(vector));

        failoverService.handleHostDisconnect("rm_101", "usr_host_1", "dev_web_01");

        assertThat(vector.getPlaybackState()).isEqualTo(PlaybackState.PAUSED_DISCONNECTED);
        verify(redisStateRepository, times(1)).saveRoomPlaybackState(eq("rm_101"), eq(vector));
        verify(eventPublisher, times(1)).publishSyncEvent(eq("rm_101"), any());
    }

    @Test
    @DisplayName("Should ignore host disconnect if room is already terminated")
    void testHandleHostDisconnect_WhenRoomTerminated_DoesNotEmitWarning() {
        RoomDocument room = RoomDocument.builder().id("rm_101").status(RoomStatus.TERMINATED).build();
        when(roomRepository.findById("rm_101")).thenReturn(Optional.of(room));

        failoverService.handleHostDisconnect("rm_101", "usr_host_1", "dev_web_01");

        verify(redisStateRepository, never()).saveRoomPlaybackState(anyString(), any());
        verify(eventPublisher, never()).publishSyncEvent(anyString(), any());
    }

    @Test
    @DisplayName("Should auto-promote secondary device after 30s grace expiration")
    void testExecuteFailover_PromotesSecondaryDevice() {
        when(redisStateRepository.acquireFailoverLock(eq("rm_101"), anyString(), any(Duration.class))).thenReturn(true);

        RoomDocument room = RoomDocument.builder()
                .id("rm_101")
                .contentId("mov_1")
                .title("Title")
                .hostUserId("usr_host_1")
                .maxParticipants(50)
                .status(RoomStatus.ACTIVE)
                .ownershipEpoch(1L)
                .createdAt(Instant.now())
                .updatedAt(Instant.now())
                .build();
        when(roomRepository.findById("rm_101")).thenReturn(Optional.of(room));

        PlaybackStateVector vector = PlaybackStateVector.builder()
                .hostUserId("usr_host_1")
                .primaryDeviceId("dev_web_01")
                .secondaryDeviceId("dev_mobile_02")
                .ownershipEpoch(1L)
                .playbackState(PlaybackState.PAUSED_DISCONNECTED)
                .build();
        when(redisStateRepository.getRoomPlaybackState("rm_101")).thenReturn(Optional.of(vector));

        when(participantRepository.findByRoomIdAndStatus("rm_101", "CONNECTED")).thenReturn(List.of());

        var res = failoverService.executeFailoverIfExpired("rm_101");

        assertThat(res).isNotNull();
        assertThat(res.getAction()).isEqualTo(FailoverAction.PROMOTE_SECONDARY_DEVICE);
        assertThat(res.getNewPrimaryDeviceId()).isEqualTo("dev_mobile_02");
        assertThat(res.getNewEpoch()).isEqualTo(2L);
        verify(roomRepository, times(1)).save(room);
        verify(eventPublisher, times(1)).publishSyncEvent(eq("rm_101"), any());
        verify(redisStateRepository, times(1)).releaseFailoverLock("rm_101");
    }

    @Test
    @DisplayName("Should terminate room and notify participants without promoting participant if no secondary device exists")
    void testExecuteFailover_TerminatesRoom_WithoutPromotingParticipant() {
        when(redisStateRepository.acquireFailoverLock(eq("rm_101"), anyString(), any(Duration.class))).thenReturn(true);

        RoomDocument room = RoomDocument.builder()
                .id("rm_101")
                .contentId("mov_1")
                .title("Title")
                .hostUserId("usr_host_1")
                .maxParticipants(50)
                .status(RoomStatus.ACTIVE)
                .ownershipEpoch(1L)
                .createdAt(Instant.now())
                .updatedAt(Instant.now())
                .build();
        when(roomRepository.findById("rm_101")).thenReturn(Optional.of(room));

        PlaybackStateVector vector = PlaybackStateVector.builder()
                .hostUserId("usr_host_1")
                .primaryDeviceId("dev_web_01")
                .secondaryDeviceId(null)
                .ownershipEpoch(1L)
                .playbackState(PlaybackState.PAUSED_DISCONNECTED)
                .build();
        when(redisStateRepository.getRoomPlaybackState("rm_101")).thenReturn(Optional.of(vector));

        RoomParticipantDocument part = RoomParticipantDocument.builder()
                .roomId("rm_101")
                .userId("usr_part_2")
                .primaryDeviceId("dev_p2")
                .joinedAt(Instant.now())
                .build();
        when(participantRepository.findByRoomIdAndStatus("rm_101", "CONNECTED")).thenReturn(List.of(part));

        var res = failoverService.executeFailoverIfExpired("rm_101");

        assertThat(res).isNotNull();
        assertThat(res.getAction()).isEqualTo(FailoverAction.TERMINATE_ROOM);
        assertThat(room.getStatus()).isEqualTo(RoomStatus.TERMINATED);
        verify(eventPublisher, times(1)).publishSyncEvent(eq("rm_101"), any());
        verify(eventPublisher, times(1)).publishChatEvent(eq("rm_101"), any());
    }
}
