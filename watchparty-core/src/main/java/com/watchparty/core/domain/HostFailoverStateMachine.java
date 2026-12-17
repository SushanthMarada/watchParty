package com.watchparty.core.domain;

import com.watchparty.contracts.enums.FailoverAction;
import com.watchparty.contracts.enums.PlaybackState;
import com.watchparty.contracts.models.FailoverResolution;
import com.watchparty.contracts.models.HostDeviceManifest;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class HostFailoverStateMachine {

    public static final int GRACE_PERIOD_SECONDS = 30;

    /**
     * Called immediately when primary host disconnect is detected.
     * Transitions state to PAUSED_DISCONNECTED.
     */
    public PlaybackState onHostDisconnect(PlaybackState currentPlaybackState) {
        return PlaybackState.PAUSED_DISCONNECTED;
    }

    /**
     * Evaluates failover strategy when the 30-second grace timer expires:
     * 1. If host's secondary device is present -> promote secondary device to primary host.
     * 2. Else -> Terminate room and notify participants (participants are NOT promoted to host).
     */
    public FailoverResolution evaluateFailover(HostDeviceManifest manifest, List<String> activeParticipantUserIds) {
        long nextEpoch = (manifest != null ? manifest.getOwnershipEpoch() : 1L) + 1L;

        if (manifest != null && manifest.getSecondaryDeviceId() != null && !manifest.getSecondaryDeviceId().isBlank()) {
            return FailoverResolution.builder()
                    .action(FailoverAction.PROMOTE_SECONDARY_DEVICE)
                    .newHostUserId(manifest.getHostUserId())
                    .newPrimaryDeviceId(manifest.getSecondaryDeviceId())
                    .newEpoch(nextEpoch)
                    .reason("Auto-promoted host secondary device after 30s grace timeout")
                    .build();
        }

        return FailoverResolution.builder()
                .action(FailoverAction.TERMINATE_ROOM)
                .reason("Host failed to reconnect within 30 seconds grace period. Room terminated.")
                .build();
    }
}
