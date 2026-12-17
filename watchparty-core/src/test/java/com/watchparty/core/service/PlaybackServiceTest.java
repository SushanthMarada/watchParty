package com.watchparty.core.service;

import com.watchparty.contracts.enums.PlaybackAction;
import com.watchparty.contracts.enums.PlaybackState;
import com.watchparty.contracts.enums.RoomStatus;
import com.watchparty.contracts.errors.ErrorCode;
import com.watchparty.contracts.errors.StaleFencingTokenException;
import com.watchparty.contracts.errors.UnauthorizedDeviceException;
import com.watchparty.contracts.errors.WatchPartyException;
import com.watchparty.contracts.events.PlaybackCommandPayload;
import com.watchparty.contracts.models.PlaybackStateVector;
import com.watchparty.core.domain.HostDeviceManager;
import com.watchparty.core.domain.PlaybackSyncEngine;
import com.watchparty.core.entity.RoomDocument;
import com.watchparty.core.redis.RedisEventPublisher;
import com.watchparty.core.redis.RedisStateRepository;
import com.watchparty.core.repository.RoomRepository;
import com.watchparty.core.service.impl.PlaybackServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PlaybackServiceTest {

    @Mock private RoomRepository roomRepository;
    @Mock private RedisStateRepository redisStateRepository;
    @Mock private RedisEventPublisher eventPublisher;

    private HostDeviceManager hostDeviceManager;
    private PlaybackSyncEngine syncEngine;
    private PlaybackService playbackService;

    @BeforeEach
    void setUp() {
        hostDeviceManager = new HostDeviceManager();
        syncEngine = new PlaybackSyncEngine();
        playbackService = new PlaybackServiceImpl(
                roomRepository, redisStateRepository, eventPublisher, hostDeviceManager, syncEngine
        );
    }

    private RoomDocument createTestRoomDoc(String roomId, String hostUserId, long epoch) {
        return RoomDocument.builder()
                .id(roomId)
                .contentId("mov_1")
                .title("Title")
                .hostUserId(hostUserId)
                .maxParticipants(50)
                .status(RoomStatus.ACTIVE)
                .ownershipEpoch(epoch)
                .createdAt(Instant.now())
                .updatedAt(Instant.now())
                .build();
    }

    @Test
    @DisplayName("Should accept valid PLAY command from primary host device")
    void testProcessPlaybackCommand_Play_Success() {
        RoomDocument room = createTestRoomDoc("rm_101", "usr_host_1", 1L);
        when(roomRepository.findById("rm_101")).thenReturn(Optional.of(room));

        PlaybackStateVector vector = PlaybackStateVector.builder()
                .contentId("mov_1")
                .playbackState(PlaybackState.PAUSED)
                .anchorOffset(10.0)
                .anchorEpoch(System.currentTimeMillis())
                .playbackRate(1.0)
                .sequenceNumber(5L)
                .ownershipEpoch(1L)
                .hostUserId("usr_host_1")
                .primaryDeviceId("dev_web_01")
                .build();
        when(redisStateRepository.getRoomPlaybackState("rm_101")).thenReturn(Optional.of(vector));

        PlaybackCommandPayload cmd = new PlaybackCommandPayload(PlaybackAction.PLAY, 10.0, 1.0, 6L, 1L);
        var res = playbackService.processPlaybackCommand("rm_101", "usr_host_1", "dev_web_01", cmd);

        assertThat(res.getPlaybackState()).isEqualTo(PlaybackState.PLAYING);
        assertThat(res.getAnchorOffset()).isEqualTo(10.0);
        assertThat(res.getSequenceNumber()).isEqualTo(6L);
        verify(redisStateRepository, times(1)).saveRoomPlaybackState(eq("rm_101"), any());
        verify(eventPublisher, times(1)).publishSyncEvent(eq("rm_101"), any());
    }

    @Test
    @DisplayName("Should reject playback command from non-host user")
    void testProcessPlaybackCommand_NonHost_Throws() {
        RoomDocument room = createTestRoomDoc("rm_101", "usr_host_1", 1L);
        when(roomRepository.findById("rm_101")).thenReturn(Optional.of(room));

        PlaybackCommandPayload cmd = new PlaybackCommandPayload(PlaybackAction.PLAY, 10.0, 1.0, 6L, 1L);
        assertThatThrownBy(() -> playbackService.processPlaybackCommand("rm_101", "usr_part_2", "dev_part_1", cmd))
                .isInstanceOf(WatchPartyException.class)
                .hasMessageContaining(ErrorCode.ERR_UNAUTHORIZED.name());
    }

    @Test
    @DisplayName("Should reject playback command from host's secondary companion device")
    void testProcessPlaybackCommand_SecondaryDevice_Throws() {
        RoomDocument room = createTestRoomDoc("rm_101", "usr_host_1", 1L);
        when(roomRepository.findById("rm_101")).thenReturn(Optional.of(room));

        PlaybackStateVector vector = PlaybackStateVector.builder()
                .hostUserId("usr_host_1")
                .primaryDeviceId("dev_web_01")
                .secondaryDeviceId("dev_mobile_02")
                .ownershipEpoch(1L)
                .build();
        when(redisStateRepository.getRoomPlaybackState("rm_101")).thenReturn(Optional.of(vector));

        PlaybackCommandPayload cmd = new PlaybackCommandPayload(PlaybackAction.PLAY, 10.0, 1.0, 6L, 1L);
        assertThatThrownBy(() -> playbackService.processPlaybackCommand("rm_101", "usr_host_1", "dev_mobile_02", cmd))
                .isInstanceOf(UnauthorizedDeviceException.class)
                .hasMessageContaining(ErrorCode.ERR_PRIMARY_DEVICE_REQUIRED.name());
    }

    @Test
    @DisplayName("Should reject playback command with stale ownership epoch")
    void testProcessPlaybackCommand_StaleEpoch_Throws() {
        RoomDocument room = createTestRoomDoc("rm_101", "usr_host_1", 2L);
        when(roomRepository.findById("rm_101")).thenReturn(Optional.of(room));

        PlaybackStateVector vector = PlaybackStateVector.builder()
                .hostUserId("usr_host_1")
                .primaryDeviceId("dev_web_01")
                .ownershipEpoch(2L)
                .build();
        when(redisStateRepository.getRoomPlaybackState("rm_101")).thenReturn(Optional.of(vector));

        PlaybackCommandPayload cmd = new PlaybackCommandPayload(PlaybackAction.PLAY, 10.0, 1.0, 6L, 1L); // stale epoch 1 vs current 2
        assertThatThrownBy(() -> playbackService.processPlaybackCommand("rm_101", "usr_host_1", "dev_web_01", cmd))
                .isInstanceOf(StaleFencingTokenException.class)
                .hasMessageContaining(ErrorCode.ERR_STALE_OWNERSHIP_EPOCH.name());
    }

    @Test
    @DisplayName("Should accept valid SEEK_AND_PLAY command (e.g. skip +10s while playing)")
    void testProcessPlaybackCommand_SeekAndPlay_Success() {
        RoomDocument room = createTestRoomDoc("rm_101", "usr_host_1", 1L);
        when(roomRepository.findById("rm_101")).thenReturn(Optional.of(room));

        PlaybackStateVector vector = PlaybackStateVector.builder()
                .contentId("mov_1")
                .playbackState(PlaybackState.PLAYING)
                .anchorOffset(30.0)
                .anchorEpoch(System.currentTimeMillis())
                .playbackRate(1.0)
                .sequenceNumber(5L)
                .ownershipEpoch(1L)
                .hostUserId("usr_host_1")
                .primaryDeviceId("dev_web_01")
                .build();
        when(redisStateRepository.getRoomPlaybackState("rm_101")).thenReturn(Optional.of(vector));

        PlaybackCommandPayload cmd = new PlaybackCommandPayload(PlaybackAction.SEEK_AND_PLAY, 40.0, 1.0, 6L, 1L);
        var res = playbackService.processPlaybackCommand("rm_101", "usr_host_1", "dev_web_01", cmd);

        assertThat(res.getPlaybackState()).isEqualTo(PlaybackState.PLAYING);
        assertThat(res.getAnchorOffset()).isEqualTo(40.0);
        assertThat(res.getSequenceNumber()).isEqualTo(6L);
        verify(redisStateRepository, times(1)).saveRoomPlaybackState(eq("rm_101"), any());
        verify(eventPublisher, times(1)).publishSyncEvent(eq("rm_101"), any());
    }

    @Test
    @DisplayName("Should accept valid SEEK command (e.g. skip -10s while paused)")
    void testProcessPlaybackCommand_Seek_Success() {
        RoomDocument room = createTestRoomDoc("rm_101", "usr_host_1", 1L);
        when(roomRepository.findById("rm_101")).thenReturn(Optional.of(room));

        PlaybackStateVector vector = PlaybackStateVector.builder()
                .contentId("mov_1")
                .playbackState(PlaybackState.PAUSED)
                .anchorOffset(25.0)
                .anchorEpoch(System.currentTimeMillis())
                .playbackRate(1.0)
                .sequenceNumber(5L)
                .ownershipEpoch(1L)
                .hostUserId("usr_host_1")
                .primaryDeviceId("dev_web_01")
                .build();
        when(redisStateRepository.getRoomPlaybackState("rm_101")).thenReturn(Optional.of(vector));

        PlaybackCommandPayload cmd = new PlaybackCommandPayload(PlaybackAction.SEEK, 15.0, 1.0, 6L, 1L);
        var res = playbackService.processPlaybackCommand("rm_101", "usr_host_1", "dev_web_01", cmd);

        assertThat(res.getPlaybackState()).isEqualTo(PlaybackState.PAUSED);
        assertThat(res.getAnchorOffset()).isEqualTo(15.0);
        assertThat(res.getSequenceNumber()).isEqualTo(6L);
        verify(redisStateRepository, times(1)).saveRoomPlaybackState(eq("rm_101"), any());
        verify(eventPublisher, times(1)).publishSyncEvent(eq("rm_101"), any());
    }
}
