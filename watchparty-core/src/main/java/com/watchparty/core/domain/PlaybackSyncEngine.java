package com.watchparty.core.domain;

import com.watchparty.contracts.enums.DriftCorrectionType;
import com.watchparty.contracts.enums.PlaybackState;
import com.watchparty.contracts.models.DriftCorrection;
import com.watchparty.contracts.models.PlaybackStateVector;
import org.springframework.stereotype.Component;

@Component
public class PlaybackSyncEngine {

    public static final double DRIFT_TOLERANCE_MS = 100.0;
    public static final double MAX_ADAPTIVE_DRIFT_MS = 500.0;
    public static final double ACCELERATE_RATE = 1.05;
    public static final double DECELERATE_RATE = 0.95;

    /**
     * Calculates the authoritative media target position in seconds at the specified server timestamp.
     * Formula: Target = anchor_offset + (current_server_time - anchor_epoch) * playback_rate (if PLAYING)
     */
    public double calculateTargetPosition(PlaybackStateVector vector, long currentServerEpochMs) {
        if (vector == null) {
            return 0.0;
        }

        if (vector.getPlaybackState() != PlaybackState.PLAYING) {
            return vector.getAnchorOffset();
        }

        long elapsedMs = Math.max(0L, currentServerEpochMs - vector.getAnchorEpoch());
        double elapsedSeconds = elapsedMs / 1000.0;
        return vector.getAnchorOffset() + (elapsedSeconds * vector.getPlaybackRate());
    }

    /**
     * Evaluates local participant drift against authoritative target position.
     * Matrix:
     * - |drift| <= 100ms: IN_SYNC (rate: 1.0x, no seek)
     * - 100ms < |drift| <= 500ms: MICRO_ADJUST (0.95x if ahead, 1.05x if behind)
     * - |drift| > 500ms: HARD_SEEK (seek to target offset)
     */
    public DriftCorrection evaluateDrift(double localPlayerTimeSeconds, double targetPositionSeconds) {
        double deltaSeconds = localPlayerTimeSeconds - targetPositionSeconds;
        double deltaMs = deltaSeconds * 1000.0;
        double absDeltaMs = Math.abs(deltaMs);

        if (absDeltaMs <= DRIFT_TOLERANCE_MS) {
            return DriftCorrection.inSync(deltaMs);
        } else if (absDeltaMs <= MAX_ADAPTIVE_DRIFT_MS) {
            if (deltaMs > 0) {
                // Local player is ahead -> slightly decelerate
                return DriftCorrection.microAdjust(DriftCorrectionType.MICRO_ADJUST_DECELERATE, deltaMs, DECELERATE_RATE);
            } else {
                // Local player is behind -> slightly accelerate
                return DriftCorrection.microAdjust(DriftCorrectionType.MICRO_ADJUST_ACCELERATE, deltaMs, ACCELERATE_RATE);
            }
        } else {
            // Severe drift (>500ms) -> force hard seek to target
            return DriftCorrection.hardSeek(deltaMs, targetPositionSeconds);
        }
    }
}
