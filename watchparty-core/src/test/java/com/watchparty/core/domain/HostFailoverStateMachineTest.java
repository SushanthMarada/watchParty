package com.watchparty.core.domain;

import com.watchparty.contracts.enums.FailoverAction;
import com.watchparty.contracts.enums.PlaybackState;
import com.watchparty.contracts.models.FailoverResolution;
import com.watchparty.contracts.models.HostDeviceManifest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class HostFailoverStateMachineTest {

    private HostFailoverStateMachine stateMachine;

    @BeforeEach
    void setUp() {
        stateMachine = new HostFailoverStateMachine();
    }

    @Test
    @DisplayName("Should auto-pause room upon primary host disconnect")
    void testOnHostDisconnect_TransitionsToPausedDisconnected() {
        PlaybackState currentState = PlaybackState.PLAYING;

        PlaybackState nextState = stateMachine.onHostDisconnect(currentState);

        assertThat(nextState).isEqualTo(PlaybackState.PAUSED_DISCONNECTED);
    }

    @Test
    @DisplayName("Should promote host secondary device if grace period (30s) expires")
    void testOnGracePeriodExpired_PromotesSecondaryDevice() {
        HostDeviceManifest manifest = HostDeviceManifest.builder()
                .hostUserId("usr_host_101")
                .primaryDeviceId("dev_web_01")
                .secondaryDeviceId("dev_mobile_02")
                .ownershipEpoch(1L)
                .build();

        FailoverResolution resolution = stateMachine.evaluateFailover(manifest, List.of("usr_part_202"));

        assertThat(resolution.getAction()).isEqualTo(FailoverAction.PROMOTE_SECONDARY_DEVICE);
        assertThat(resolution.getNewHostUserId()).isEqualTo("usr_host_101");
        assertThat(resolution.getNewPrimaryDeviceId()).isEqualTo("dev_mobile_02");
        assertThat(resolution.getNewEpoch()).isEqualTo(2L);
    }

    @Test
    @DisplayName("Should terminate room upon 30s grace expiry without promoting any participant")
    void testOnGracePeriodExpired_TerminatesRoom_WithoutPromotingParticipant() {
        HostDeviceManifest manifest = HostDeviceManifest.builder()
                .hostUserId("usr_host_101")
                .primaryDeviceId("dev_web_01")
                .secondaryDeviceId(null)
                .ownershipEpoch(1L)
                .build();

        List<String> activeParticipants = List.of("usr_part_202", "usr_part_303");

        FailoverResolution resolution = stateMachine.evaluateFailover(manifest, activeParticipants);

        assertThat(resolution.getAction()).isEqualTo(FailoverAction.TERMINATE_ROOM);
        assertThat(resolution.getReason()).contains("Host failed to reconnect within 30 seconds");
    }

    @Test
    @DisplayName("Should terminate room if no secondary device and no other participants exist")
    void testOnGracePeriodExpired_TerminatesRoom_WhenRoomEmpty() {
        HostDeviceManifest manifest = HostDeviceManifest.builder()
                .hostUserId("usr_host_101")
                .primaryDeviceId("dev_web_01")
                .secondaryDeviceId(null)
                .ownershipEpoch(1L)
                .build();

        FailoverResolution resolution = stateMachine.evaluateFailover(manifest, List.of());

        assertThat(resolution.getAction()).isEqualTo(FailoverAction.TERMINATE_ROOM);
    }
}
