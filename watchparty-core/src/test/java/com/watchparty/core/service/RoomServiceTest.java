package com.watchparty.core.service;

import com.watchparty.contracts.dto.DeviceSwitchRequest;
import com.watchparty.contracts.dto.InviteRequest;
import com.watchparty.contracts.dto.JoinRoomRequest;
import com.watchparty.contracts.dto.RoomCreateRequest;
import com.watchparty.contracts.enums.DeviceRole;
import com.watchparty.contracts.enums.RoomStatus;
import com.watchparty.contracts.enums.SubscriptionStatus;
import com.watchparty.contracts.errors.ErrorCode;
import com.watchparty.contracts.errors.RoomCapacityExceededException;
import com.watchparty.contracts.errors.SubscriptionRequiredException;
import com.watchparty.contracts.errors.WatchPartyException;
import com.watchparty.contracts.models.PlaybackStateVector;
import com.watchparty.core.domain.HostDeviceManager;
import com.watchparty.core.domain.PhoneInviteValidator;
import com.watchparty.core.entity.RoomDocument;
import com.watchparty.core.entity.RoomParticipantDocument;
import com.watchparty.core.entity.RoomInvitationDocument;
import com.watchparty.core.entity.UserDocument;
import com.watchparty.core.redis.RedisEventPublisher;
import com.watchparty.core.redis.RedisStateRepository;
import com.watchparty.core.repository.RoomInvitationRepository;
import com.watchparty.core.repository.RoomParticipantRepository;
import com.watchparty.core.repository.RoomRepository;
import com.watchparty.core.repository.UserRepository;
import com.watchparty.core.service.impl.RoomServiceImpl;
import com.watchparty.core.service.impl.SubscriptionServiceImpl;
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
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class RoomServiceTest {

    @Mock private RoomRepository roomRepository;
    @Mock private RoomParticipantRepository participantRepository;
    @Mock private RoomInvitationRepository invitationRepository;
    @Mock private UserRepository userRepository;
    @Mock private RedisStateRepository redisStateRepository;
    @Mock private RedisEventPublisher eventPublisher;
    @Mock private AdminTelemetryService adminTelemetryService;

    private SubscriptionService subscriptionService;
    private HostDeviceManager hostDeviceManager;
    private PhoneInviteValidator phoneInviteValidator;
    private RoomService roomService;

    @BeforeEach
    void setUp() {
        subscriptionService = new SubscriptionServiceImpl();
        hostDeviceManager = new HostDeviceManager();
        phoneInviteValidator = new PhoneInviteValidator();
        roomService = new RoomServiceImpl(
                roomRepository, participantRepository, invitationRepository,
                userRepository,
                redisStateRepository, eventPublisher, subscriptionService,
                hostDeviceManager, phoneInviteValidator,
                adminTelemetryService
        );
    }

    @Test
    @DisplayName("Should create room for active subscribed user")
    void testCreateRoom_SubscribedUser_Success() {
        subscriptionService.setSubscription("usr_host_1", SubscriptionStatus.SUBSCRIBED);
        RoomCreateRequest req = new RoomCreateRequest("mov_dune", "Dune Watch Party", 50);

        var res = roomService.createRoom("usr_host_1", req);

        assertThat(res.getRoomId()).startsWith("rm_");
        assertThat(res.getContentId()).isEqualTo("mov_dune");
        assertThat(res.getHostUserId()).isEqualTo("usr_host_1");
        verify(roomRepository, times(1)).save(any(RoomDocument.class));
        verify(redisStateRepository, times(1)).saveRoomPlaybackState(anyString(), any(PlaybackStateVector.class));
    }

    @Test
    @DisplayName("Should reject room creation for unsubscribed user")
    void testCreateRoom_UnsubscribedUser_Throws() {
        subscriptionService.setSubscription("usr_free_2", SubscriptionStatus.UNSUBSCRIBED);
        RoomCreateRequest req = new RoomCreateRequest("mov_dune", "Dune Watch Party", 50);

        assertThatThrownBy(() -> roomService.createRoom("usr_free_2", req))
                .isInstanceOf(SubscriptionRequiredException.class)
                .hasMessageContaining(ErrorCode.ERR_SUBSCRIPTION_REQUIRED.name());
    }

    private RoomDocument createTestRoomDoc(String roomId, String hostUserId) {
        return RoomDocument.builder()
                .id(roomId)
                .contentId("mov_1")
                .title("Title")
                .hostUserId(hostUserId)
                .maxParticipants(50)
                .status(RoomStatus.ACTIVE)
                .ownershipEpoch(1L)
                .createdAt(Instant.now())
                .updatedAt(Instant.now())
                .build();
    }

    @Test
    @DisplayName("Should validate E.164 phone numbers and save invites")
    void testSendInvites_Success() {
        RoomDocument room = createTestRoomDoc("rm_101", "usr_host_1");
        when(roomRepository.findById("rm_101")).thenReturn(Optional.of(room));

        InviteRequest req = new InviteRequest(List.of("+14155552671", "+442071838750"));
        var res = roomService.sendInvites("rm_101", "usr_host_1", req);

        assertThat(res.getInvites()).hasSize(2);
        assertThat(res.getInvites().get(0).getDeepLinkUrl()).contains("http://localhost:8080/?roomId=rm_101&token=");
        verify(invitationRepository, times(2)).save(any());
    }

    @Test
    @DisplayName("Should issue WS connection ticket upon joining room")
    void testJoinRoom_IssuesTicket() {
        RoomDocument room = createTestRoomDoc("rm_101", "usr_host_1");
        when(roomRepository.findById("rm_101")).thenReturn(Optional.of(room));
        when(participantRepository.countByRoomIdAndStatus("rm_101", "CONNECTED")).thenReturn(5L);
        when(redisStateRepository.getUserDevices("rm_101", "usr_part_2")).thenReturn(Set.of());

        allowInvitedParticipant("rm_101", "usr_part_2", "inv_valid");
        JoinRoomRequest req = new JoinRoomRequest("dev_ios_01", DeviceRole.PRIMARY, "inv_valid");
        var res = roomService.joinRoom("rm_101", "usr_part_2", req);

        assertThat(res.getTicket()).startsWith("tkt_");
        assertThat(res.getWsGatewayUrl()).contains("/ws/room/rm_101");
        verify(redisStateRepository, times(1)).saveConnectionTicket(any(), any());
    }

    @Test
    @DisplayName("Should reject join when room occupancy limit is reached")
    void testJoinRoom_CapacityExceeded() {
        RoomDocument room = createTestRoomDoc("rm_101", "usr_host_1");
        when(roomRepository.findById("rm_101")).thenReturn(Optional.of(room));
        when(participantRepository.countByRoomIdAndStatus("rm_101", "CONNECTED")).thenReturn(50L);

        JoinRoomRequest req = new JoinRoomRequest("dev_ios_01", DeviceRole.PRIMARY, "inv_full");
        assertThatThrownBy(() -> roomService.joinRoom("rm_101", "usr_part_51", req))
                .isInstanceOf(RoomCapacityExceededException.class);
    }

    @Test
    @DisplayName("Should switch primary host device and increment ownership epoch")
    void testSwitchPrimaryDevice_Success() {
        RoomDocument room = createTestRoomDoc("rm_101", "usr_host_1");
        when(roomRepository.findById("rm_101")).thenReturn(Optional.of(room));

        PlaybackStateVector vector = PlaybackStateVector.builder()
                .hostUserId("usr_host_1")
                .primaryDeviceId("dev_web_01")
                .secondaryDeviceId("dev_mobile_02")
                .ownershipEpoch(1L)
                .build();
        when(redisStateRepository.getRoomPlaybackState("rm_101")).thenReturn(Optional.of(vector));

        DeviceSwitchRequest req = new DeviceSwitchRequest("dev_mobile_02");
        var res = roomService.switchPrimaryDevice("rm_101", "usr_host_1", req);

        assertThat(res.getStatus()).isEqualTo("SUCCESS");
        assertThat(res.getCurrentPrimaryDevice()).isEqualTo("dev_mobile_02");
        assertThat(res.getPreviousPrimaryDevice()).isEqualTo("dev_web_01");
        assertThat(res.getOwnershipEpoch()).isEqualTo(2L);
        verify(eventPublisher, atLeastOnce()).publishSyncEvent(eq("rm_101"), any());
    }

    @Test
    @DisplayName("Should allow unsubscribed user to join with invitation issued to their mobile number")
    void testJoinRoom_UnsubscribedUserWithInvite_Success() {
        RoomDocument room = createTestRoomDoc("rm_101", "usr_host_1");
        when(roomRepository.findById("rm_101")).thenReturn(Optional.of(room));
        when(participantRepository.countByRoomIdAndStatus("rm_101", "CONNECTED")).thenReturn(1L);
        when(redisStateRepository.getUserDevices("rm_101", "usr_free_2")).thenReturn(Set.of());
        allowInvitedParticipant("rm_101", "usr_free_2", "inv_free");
        subscriptionService.setSubscription("usr_free_2", SubscriptionStatus.UNSUBSCRIBED);

        var response = roomService.joinRoom(
                "rm_101",
                "usr_free_2",
                new JoinRoomRequest("dev_free_01", DeviceRole.PRIMARY, "inv_free")
        );

        assertThat(response.getTicket()).startsWith("tkt_");
        verify(redisStateRepository).saveConnectionTicket(any(), any());
    }

    @Test
    @DisplayName("Should allow invited user to join room using roomId only when invitation is on file")
    void testJoinRoom_WithRoomIdOnly_WhenInvited_Success() {
        RoomDocument room = createTestRoomDoc("rm_101", "usr_host_1");
        when(roomRepository.findById("rm_101")).thenReturn(Optional.of(room));
        when(participantRepository.countByRoomIdAndStatus("rm_101", "CONNECTED")).thenReturn(1L);
        when(redisStateRepository.getUserDevices("rm_101", "usr_free_2")).thenReturn(Set.of());

        RoomInvitationDocument invitation = RoomInvitationDocument.builder()
                .roomId("rm_101")
                .phoneNumberE164("+14155552671")
                .inviteToken("inv_room_only")
                .status("PENDING")
                .expiresAt(Instant.now().plusSeconds(300))
                .build();
        when(userRepository.findById("usr_free_2")).thenReturn(Optional.of(UserDocument.builder()
                .id("usr_free_2")
                .phoneNumberE164("+14155552671")
                .build()));
        when(invitationRepository.findByRoomIdAndPhoneNumberE164("rm_101", "+14155552671"))
                .thenReturn(List.of(invitation));

        var response = roomService.joinRoom(
                "rm_101",
                "usr_free_2",
                new JoinRoomRequest("dev_free_01", DeviceRole.PRIMARY, null)
        );

        assertThat(response.getTicket()).startsWith("tkt_");
        verify(redisStateRepository).saveConnectionTicket(any(), any());
    }

    @Test
    @DisplayName("Should reject uninvited user attempting to join with roomId only")
    void testJoinRoom_UninvitedUser_Throws() {
        RoomDocument room = createTestRoomDoc("rm_101", "usr_host_1");
        when(roomRepository.findById("rm_101")).thenReturn(Optional.of(room));
        when(userRepository.findById("usr_uninvited_3")).thenReturn(Optional.of(UserDocument.builder()
                .id("usr_uninvited_3")
                .phoneNumberE164("p3")
                .build()));
        when(invitationRepository.findByRoomIdAndPhoneNumberE164("rm_101", "p3")).thenReturn(List.of());

        assertThatThrownBy(() -> roomService.joinRoom(
                "rm_101",
                "usr_uninvited_3",
                new JoinRoomRequest("dev_p3_01", DeviceRole.PRIMARY, null)
        ))
                .isInstanceOf(WatchPartyException.class)
                .hasMessageContaining(ErrorCode.ERR_INVALID_INVITATION.name());
    }

    @Test
    @DisplayName("Should reject participant join when an invalid invitation token is provided")
    void testJoinRoom_WithInvalidInvite_Throws() {
        when(roomRepository.findById("rm_101"))
                .thenReturn(Optional.of(createTestRoomDoc("rm_101", "usr_host_1")));
        when(userRepository.findById("usr_free_2")).thenReturn(Optional.of(UserDocument.builder()
                .id("usr_free_2")
                .phoneNumberE164("+14155552671")
                .build()));
        when(invitationRepository.findByInviteToken("inv_invalid")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> roomService.joinRoom(
                "rm_101",
                "usr_free_2",
                new JoinRoomRequest("dev_free_01", DeviceRole.PRIMARY, "inv_invalid")
        ))
                .isInstanceOf(WatchPartyException.class)
                .hasMessageContaining(ErrorCode.ERR_INVALID_INVITATION.name());
    }

    @Test
    @DisplayName("Should terminate room when host leaves from all connected devices")
    void testLeaveRoom_HostLeavesAllDevices_TerminatesRoom() {
        RoomDocument room = createTestRoomDoc("rm_101", "usr_host_1");
        when(roomRepository.findById("rm_101")).thenReturn(Optional.of(room));
        when(redisStateRepository.getUserDevices("rm_101", "usr_host_1")).thenReturn(Set.of());
        when(redisStateRepository.getRoomPlaybackState("rm_101")).thenReturn(Optional.of(
                PlaybackStateVector.builder()
                        .hostUserId("usr_host_1")
                        .primaryDeviceId("dev_tv_01")
                        .ownershipEpoch(1L)
                        .playbackState(com.watchparty.contracts.enums.PlaybackState.PLAYING)
                        .build()
        ));

        roomService.leaveRoom("rm_101", "usr_host_1", "dev_tv_01");

        assertThat(room.getStatus()).isEqualTo(RoomStatus.TERMINATED);
        verify(roomRepository, times(1)).save(room);
        verify(eventPublisher, times(1)).publishSyncEvent(eq("rm_101"), argThat(env -> "ROOM_TERMINATED".equals(env.getType())));
        verify(eventPublisher, times(1)).publishChatEvent(eq("rm_101"), argThat(env -> "ROOM_TERMINATED".equals(env.getType())));
    }

    @Test
    @DisplayName("Should transfer primary to remaining host device when host leaves only primary device")
    void testLeaveRoom_HostLeavesPrimary_TransfersToSecondary() {
        RoomDocument room = createTestRoomDoc("rm_101", "usr_host_1");
        when(roomRepository.findById("rm_101")).thenReturn(Optional.of(room));
        when(redisStateRepository.getUserDevices("rm_101", "usr_host_1")).thenReturn(Set.of("dev_phone_02"));

        PlaybackStateVector vector = PlaybackStateVector.builder()
                .hostUserId("usr_host_1")
                .primaryDeviceId("dev_tv_01")
                .secondaryDeviceId("dev_phone_02")
                .ownershipEpoch(1L)
                .playbackState(com.watchparty.contracts.enums.PlaybackState.PLAYING)
                .build();
        when(redisStateRepository.getRoomPlaybackState("rm_101")).thenReturn(Optional.of(vector));

        roomService.leaveRoom("rm_101", "usr_host_1", "dev_tv_01");

        assertThat(vector.getPrimaryDeviceId()).isEqualTo("dev_phone_02");
        assertThat(vector.getOwnershipEpoch()).isEqualTo(2L);
        verify(redisStateRepository, times(1)).saveRoomPlaybackState("rm_101", vector);
        verify(eventPublisher, times(1)).publishSyncEvent(eq("rm_101"), argThat(env -> "HOST_UPDATED".equals(env.getType())));
    }

    private void allowInvitedParticipant(String roomId, String userId, String inviteToken) {
        RoomInvitationDocument invitation = RoomInvitationDocument.builder()
                .roomId(roomId)
                .phoneNumberE164("+14155552671")
                .inviteToken(inviteToken)
                .status("PENDING")
                .expiresAt(Instant.now().plusSeconds(300))
                .build();
        when(invitationRepository.findByInviteToken(inviteToken)).thenReturn(Optional.of(invitation));
        when(userRepository.findById(userId)).thenReturn(Optional.of(UserDocument.builder()
                .id(userId)
                .phoneNumberE164("+14155552671")
                .subscriptionStatus(SubscriptionStatus.UNSUBSCRIBED)
                .build()));
    }
}
