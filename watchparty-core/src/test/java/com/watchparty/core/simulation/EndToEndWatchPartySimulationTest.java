package com.watchparty.core.simulation;

import com.watchparty.contracts.dto.*;
import com.watchparty.contracts.enums.DeviceRole;
import com.watchparty.contracts.enums.PlaybackAction;
import com.watchparty.contracts.enums.PlaybackState;
import com.watchparty.contracts.enums.ReactionType;
import com.watchparty.contracts.enums.SubscriptionStatus;
import com.watchparty.contracts.errors.ErrorCode;
import com.watchparty.contracts.errors.StaleFencingTokenException;
import com.watchparty.contracts.events.LiveReactionPayload;
import com.watchparty.contracts.events.PlaybackCommandPayload;
import com.watchparty.contracts.events.SyncStatePayload;
import com.watchparty.contracts.enums.DriftCorrectionType;
import com.watchparty.contracts.models.DriftCorrection;
import com.watchparty.contracts.models.SingleReaction;
import com.watchparty.core.domain.HostDeviceManager;
import com.watchparty.core.domain.HostFailoverStateMachine;
import com.watchparty.core.domain.PhoneInviteValidator;
import com.watchparty.core.domain.PlaybackSyncEngine;
import com.watchparty.core.entity.ChatMessageDocument;
import com.watchparty.core.entity.RoomDocument;
import com.watchparty.core.entity.RoomInvitationDocument;
import com.watchparty.core.entity.RoomParticipantDocument;
import com.watchparty.core.entity.UserDocument;
import com.watchparty.core.redis.RedisEventPublisher;
import com.watchparty.core.redis.RedisStateRepository;
import com.watchparty.core.repository.ChatMessageRepository;
import com.watchparty.core.repository.RoomInvitationRepository;
import com.watchparty.core.repository.RoomParticipantRepository;
import com.watchparty.core.repository.RoomRepository;
import com.watchparty.core.repository.UserRepository;
import com.watchparty.core.service.*;
import com.watchparty.core.service.impl.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Duration;
import java.time.Instant;
import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class EndToEndWatchPartySimulationTest {

    @Mock private RoomRepository roomRepository;
    @Mock private RoomParticipantRepository participantRepository;
    @Mock private RoomInvitationRepository invitationRepository;
    @Mock private UserRepository userRepository;
    @Mock private ChatMessageRepository chatMessageRepository;
    @Mock private RedisStateRepository redisStateRepository;
    @Mock private RedisEventPublisher eventPublisher;
    @Mock private com.watchparty.core.repository.RoomAnalyticsRepository roomAnalyticsRepository;

    private SubscriptionService subscriptionService;
    private HostDeviceManager hostDeviceManager;
    private PlaybackSyncEngine syncEngine;
    private HostFailoverStateMachine failoverStateMachine;
    private PhoneInviteValidator phoneInviteValidator;

    private RoomService roomService;
    private PlaybackService playbackService;
    private HostFailoverService failoverService;
    private ChatService chatService;
    private AdminTelemetryService adminTelemetryService;

    @BeforeEach
    void setUp() {
        subscriptionService = new SubscriptionServiceImpl();
        hostDeviceManager = new HostDeviceManager();
        syncEngine = new PlaybackSyncEngine();
        failoverStateMachine = new HostFailoverStateMachine();
        phoneInviteValidator = new PhoneInviteValidator();

        adminTelemetryService = new AdminTelemetryServiceImpl(
                roomRepository, participantRepository, redisStateRepository,
                roomAnalyticsRepository, chatMessageRepository, userRepository
        );

        roomService = new RoomServiceImpl(
                roomRepository, participantRepository, invitationRepository,
                userRepository,
                redisStateRepository, eventPublisher, subscriptionService,
                hostDeviceManager, phoneInviteValidator,
                adminTelemetryService
        );

        playbackService = new PlaybackServiceImpl(
                roomRepository, redisStateRepository, eventPublisher, hostDeviceManager, syncEngine
        );

        failoverService = new HostFailoverServiceImpl(
                roomRepository, participantRepository, redisStateRepository,
                eventPublisher, failoverStateMachine, userRepository, adminTelemetryService,
                syncEngine
        );

        chatService = new ChatServiceImpl(chatMessageRepository, eventPublisher, redisStateRepository);
    }

    @Test
    @DisplayName("Complete E2E Lifecycle: Creation -> Dual Device Host -> Playback Sync -> Chat -> Device Switch -> Disconnect & 30s Failover -> Admin Telemetry")
    void testCompleteWatchPartyLifecycle() {
        // 1. Room Creation
        RoomCreateRequest createReq = new RoomCreateRequest("mov_interstellar", "Interstellar Watch Party", 50);
        RoomCreateResponse createRes = roomService.createRoom("usr_host_1", createReq);
        String roomId = createRes.getRoomId();
        assertThat(roomId).startsWith("rm_");

        RoomDocument roomDoc = RoomDocument.builder()
                .id(roomId)
                .contentId("mov_interstellar")
                .title("Interstellar Watch Party")
                .hostUserId("usr_host_1")
                .maxParticipants(50)
                .status(com.watchparty.contracts.enums.RoomStatus.ACTIVE)
                .ownershipEpoch(1L)
                .createdAt(Instant.now().minusSeconds(120))
                .updatedAt(Instant.now())
                .build();
        when(roomRepository.findById(roomId)).thenReturn(Optional.of(roomDoc));

        // 2. Host Joins on Primary Device (TV) and Secondary Device (Phone)
        when(participantRepository.countByRoomIdAndStatus(roomId, "CONNECTED")).thenReturn(0L, 1L, 2L);
        when(redisStateRepository.getUserDevices(roomId, "usr_host_1")).thenReturn(Set.of(), Set.of("dev_tv_01"));

        JoinRoomResponse hostPrimaryJoin = roomService.joinRoom(roomId, "usr_host_1", new JoinRoomRequest("dev_tv_01", DeviceRole.PRIMARY, null));
        assertThat(hostPrimaryJoin.getTicket()).startsWith("tkt_");

        JoinRoomResponse hostSecondaryJoin = roomService.joinRoom(roomId, "usr_host_1", new JoinRoomRequest("dev_phone_02", DeviceRole.SECONDARY, null));
        assertThat(hostSecondaryJoin.getTicket()).startsWith("tkt_");

        // 3. Participant Joins
        when(redisStateRepository.getUserDevices(roomId, "usr_part_2")).thenReturn(Set.of());
        RoomInvitationDocument invitation = RoomInvitationDocument.builder()
                .roomId(roomId)
                .phoneNumberE164("+14155552671")
                .inviteToken("inv_part_2")
                .status("PENDING")
                .expiresAt(Instant.now().plusSeconds(300))
                .build();
        when(invitationRepository.findByInviteToken("inv_part_2")).thenReturn(Optional.of(invitation));
        when(userRepository.findById("usr_part_2")).thenReturn(Optional.of(UserDocument.builder()
                .id("usr_part_2")
                .phoneNumberE164("+14155552671")
                .subscriptionStatus(SubscriptionStatus.UNSUBSCRIBED)
                .build()));
        JoinRoomResponse participantJoin = roomService.joinRoom(
                roomId,
                "usr_part_2",
                new JoinRoomRequest("dev_ios_03", DeviceRole.PRIMARY, "inv_part_2")
        );
        assertThat(participantJoin.getTicket()).startsWith("tkt_");

        // 4. Host issues PLAY command
        when(redisStateRepository.getRoomPlaybackState(roomId)).thenReturn(Optional.of(
                com.watchparty.contracts.models.PlaybackStateVector.builder()
                        .contentId("mov_interstellar")
                        .playbackState(PlaybackState.PAUSED)
                        .anchorOffset(0.0)
                        .anchorEpoch(System.currentTimeMillis())
                        .playbackRate(1.0)
                        .sequenceNumber(0L)
                        .ownershipEpoch(1L)
                        .hostUserId("usr_host_1")
                        .primaryDeviceId("dev_tv_01")
                        .secondaryDeviceId("dev_phone_02")
                        .build()
        ));

        PlaybackCommandPayload playCmd = new PlaybackCommandPayload(PlaybackAction.PLAY, 0.0, 1.0, 1L, 1L);
        SyncStatePayload syncResult = playbackService.processPlaybackCommand(roomId, "usr_host_1", "dev_tv_01", playCmd);
        assertThat(syncResult.getPlaybackState()).isEqualTo(PlaybackState.PLAYING);

        // 5. Participant computes drift correction
        double participantLocalTime = 12.350;
        double serverTargetTime = 12.000; // 350ms ahead
        DriftCorrection correction = syncEngine.evaluateDrift(participantLocalTime, serverTargetTime);
        assertThat(correction.getType()).isEqualTo(DriftCorrectionType.MICRO_ADJUST_DECELERATE);
        assertThat(correction.getAdjustedPlaybackRate()).isEqualTo(0.95);

        // 6. Chat and Live Reactions
        var chatMsg = chatService.processChatMessage(roomId, "usr_part_2", "Jordan", "Incredible soundtrack!");
        assertThat(chatMsg.getText()).isEqualTo("Incredible soundtrack!");

        LiveReactionPayload reactions = new LiveReactionPayload("usr_part_2", List.of(new SingleReaction(ReactionType.FIRE, 3)), System.currentTimeMillis());
        chatService.processLiveReactions(roomId, "usr_part_2", reactions);
        verify(redisStateRepository, times(1)).incrementReactionCount(roomId, 3);

        // 7. Host Switches Primary Device from TV to Phone
        DeviceSwitchResponse switchRes = roomService.switchPrimaryDevice(roomId, "usr_host_1", new DeviceSwitchRequest("dev_phone_02"));
        assertThat(switchRes.getCurrentPrimaryDevice()).isEqualTo("dev_phone_02");
        assertThat(switchRes.getOwnershipEpoch()).isEqualTo(2L);

        // 8. Stale command from TV with Epoch 1 must be rejected
        when(redisStateRepository.getRoomPlaybackState(roomId)).thenReturn(Optional.of(
                com.watchparty.contracts.models.PlaybackStateVector.builder()
                        .hostUserId("usr_host_1")
                        .primaryDeviceId("dev_phone_02")
                        .secondaryDeviceId("dev_tv_01")
                        .ownershipEpoch(2L)
                        .build()
        ));
        PlaybackCommandPayload staleCmd = new PlaybackCommandPayload(PlaybackAction.PLAY, 10.0, 1.0, 2L, 1L);
        assertThatThrownBy(() -> playbackService.processPlaybackCommand(roomId, "usr_host_1", "dev_phone_02", staleCmd))
                .isInstanceOf(StaleFencingTokenException.class);

        // 9. Host Disconnects -> Enters 30s Grace Pause
        failoverService.handleHostDisconnect(roomId, "usr_host_1", "dev_phone_02");
        verify(eventPublisher, atLeastOnce()).publishSyncEvent(eq(roomId), any());

        // 10. 30s Grace Timer Expires -> Auto-Promote Secondary Device (TV)
        when(redisStateRepository.acquireFailoverLock(eq(roomId), anyString(), any(Duration.class))).thenReturn(true);
        when(participantRepository.findByRoomIdAndStatus(roomId, "CONNECTED")).thenReturn(List.of());

        var failoverResolution = failoverService.executeFailoverIfExpired(roomId);
        assertThat(failoverResolution).isNotNull();
        assertThat(failoverResolution.getNewPrimaryDeviceId()).isEqualTo("dev_tv_01");

        // 11. Admin Queries Telemetry
        when(redisStateRepository.getUserDevices(roomId, "usr_host_1")).thenReturn(Set.of("dev_tv_01", "dev_phone_02"));
        when(redisStateRepository.getUserDevices(roomId, "usr_part_2")).thenReturn(Set.of("dev_ios_03"));
        when(redisStateRepository.getReactionCount(roomId)).thenReturn(30L);

        RoomParticipantDocument p1 = RoomParticipantDocument.builder().roomId(roomId).userId("usr_host_1").primaryDeviceId("dev_tv_01").joinedAt(Instant.now()).build();
        RoomParticipantDocument p2 = RoomParticipantDocument.builder().roomId(roomId).userId("usr_part_2").primaryDeviceId("dev_ios_03").joinedAt(Instant.now()).build();
        when(participantRepository.findByRoomIdAndStatus(roomId, "CONNECTED")).thenReturn(List.of(p1, p2));

        AdminRoomTelemetryResponse telemetry = adminTelemetryService.inspectRoomTelemetry(roomId);
        assertThat(telemetry.getTotalUsers()).isEqualTo(2);
        assertThat(telemetry.getUserDevices()).hasSize(2);
        assertThat(telemetry.getUserDevices().get(0).getDeviceCount()).isEqualTo(2);
        assertThat(telemetry.getUserDevices().get(1).getDeviceCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("Host drops with no secondary device -> 30s grace expires -> Room terminated and participants notified without participant promotion")
    void testHostFailsToReconnect_TerminatesRoom_NotifiesParticipants_NoParticipantPromoted() {
        String roomId = "rm_term_99";
        RoomDocument roomDoc = RoomDocument.builder()
                .id(roomId)
                .contentId("mov_matrix")
                .title("Matrix Watch Party")
                .hostUserId("usr_host_single")
                .maxParticipants(50)
                .status(com.watchparty.contracts.enums.RoomStatus.ACTIVE)
                .ownershipEpoch(1L)
                .createdAt(Instant.now().minusSeconds(120))
                .updatedAt(Instant.now())
                .build();
        when(roomRepository.findById(roomId)).thenReturn(Optional.of(roomDoc));

        // Host on single device
        com.watchparty.contracts.models.PlaybackStateVector vector = com.watchparty.contracts.models.PlaybackStateVector.builder()
                .hostUserId("usr_host_single")
                .primaryDeviceId("dev_laptop_01")
                .secondaryDeviceId(null) // No secondary device
                .ownershipEpoch(1L)
                .playbackState(PlaybackState.PLAYING)
                .build();
        when(redisStateRepository.getRoomPlaybackState(roomId)).thenReturn(Optional.of(vector));

        // Active participant exists in room
        RoomParticipantDocument participantDoc = RoomParticipantDocument.builder()
                .roomId(roomId)
                .userId("usr_part_3")
                .primaryDeviceId("dev_p3")
                .joinedAt(Instant.now())
                .build();
        when(participantRepository.findByRoomIdAndStatus(roomId, "CONNECTED")).thenReturn(List.of(participantDoc));

        // Host disconnects
        failoverService.handleHostDisconnect(roomId, "usr_host_single", "dev_laptop_01");
        assertThat(vector.getPlaybackState()).isEqualTo(PlaybackState.PAUSED_DISCONNECTED);

        // 30s grace timer expires
        when(redisStateRepository.acquireFailoverLock(eq(roomId), anyString(), any(Duration.class))).thenReturn(true);
        var resolution = failoverService.executeFailoverIfExpired(roomId);

        // Verify: Action is TERMINATE_ROOM, room is TERMINATED, participants are NOT promoted to host
        assertThat(resolution).isNotNull();
        assertThat(resolution.getAction()).isEqualTo(com.watchparty.contracts.enums.FailoverAction.TERMINATE_ROOM);
        assertThat(roomDoc.getStatus()).isEqualTo(com.watchparty.contracts.enums.RoomStatus.TERMINATED);
        assertThat(roomDoc.getHostUserId()).isEqualTo("usr_host_single"); // Host was NOT transferred to participant
        verify(eventPublisher, times(1)).publishSyncEvent(eq(roomId), argThat(env -> "ROOM_TERMINATED".equals(env.getType())));
        verify(eventPublisher, times(1)).publishChatEvent(eq(roomId), argThat(env -> "ROOM_TERMINATED".equals(env.getType())));
    }
}
