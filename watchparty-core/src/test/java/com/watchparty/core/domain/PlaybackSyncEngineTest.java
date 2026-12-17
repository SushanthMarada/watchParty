package com.watchparty.core.domain;

import com.watchparty.contracts.enums.DriftCorrectionType;
import com.watchparty.contracts.enums.PlaybackState;
import com.watchparty.contracts.models.DriftCorrection;
import com.watchparty.contracts.models.PlaybackStateVector;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class PlaybackSyncEngineTest {

    private PlaybackSyncEngine syncEngine;

    @BeforeEach
    void setUp() {
        syncEngine = new PlaybackSyncEngine();
    }

    @Test
    @DisplayName("Should accurately calculate target position when state is PLAYING")
    void testCalculateTargetPosition_WhenPlaying() {
        long now = System.currentTimeMillis();
        long anchorEpoch = now - 5000; // 5 seconds ago
        PlaybackStateVector vector = PlaybackStateVector.builder()
                .anchorOffset(120.0)
                .anchorEpoch(anchorEpoch)
                .playbackState(PlaybackState.PLAYING)
                .playbackRate(1.0)
                .build();

        double targetPosition = syncEngine.calculateTargetPosition(vector, now);

        assertThat(targetPosition).isCloseTo(125.0, within(0.001));
    }

    @Test
    @DisplayName("Should keep target position static when state is PAUSED")
    void testCalculateTargetPosition_WhenPaused() {
        long now = System.currentTimeMillis();
        long anchorEpoch = now - 8000; // 8 seconds ago
        PlaybackStateVector vector = PlaybackStateVector.builder()
                .anchorOffset(120.0)
                .anchorEpoch(anchorEpoch)
                .playbackState(PlaybackState.PAUSED)
                .playbackRate(1.0)
                .build();

        double targetPosition = syncEngine.calculateTargetPosition(vector, now);

        assertThat(targetPosition).isEqualTo(120.0);
    }

    @Test
    @DisplayName("Should apply playback rate multiplier during target position calculation")
    void testCalculateTargetPosition_WithCustomPlaybackRate() {
        long now = System.currentTimeMillis();
        long anchorEpoch = now - 10000; // 10 seconds ago
        PlaybackStateVector vector = PlaybackStateVector.builder()
                .anchorOffset(100.0)
                .anchorEpoch(anchorEpoch)
                .playbackState(PlaybackState.PLAYING)
                .playbackRate(1.5) // 1.5x speed
                .build();

        double targetPosition = syncEngine.calculateTargetPosition(vector, now);

        // 100.0 + (10 * 1.5) = 115.0
        assertThat(targetPosition).isCloseTo(115.0, within(0.001));
    }

    @Test
    @DisplayName("Should apply IN_SYNC status when drift is <= 100ms")
    void testEvaluateDrift_Within100ms() {
        double localPlayerTime = 125.050;
        double targetPosition = 125.000; // 50ms drift ahead

        DriftCorrection correction = syncEngine.evaluateDrift(localPlayerTime, targetPosition);

        assertThat(correction.getType()).isEqualTo(DriftCorrectionType.IN_SYNC);
        assertThat(correction.getAdjustedPlaybackRate()).isEqualTo(1.0);
        assertThat(correction.isHardSeekRequired()).isFalse();
    }

    @Test
    @DisplayName("Should apply micro-deceleration (0.95x) when local player is 100-500ms ahead")
    void testEvaluateDrift_Between100And500ms_Ahead() {
        double localPlayerTime = 125.300;
        double targetPosition = 125.000; // +300ms drift

        DriftCorrection correction = syncEngine.evaluateDrift(localPlayerTime, targetPosition);

        assertThat(correction.getType()).isEqualTo(DriftCorrectionType.MICRO_ADJUST_DECELERATE);
        assertThat(correction.getAdjustedPlaybackRate()).isEqualTo(0.95);
        assertThat(correction.isHardSeekRequired()).isFalse();
    }

    @Test
    @DisplayName("Should apply micro-acceleration (1.05x) when local player is 100-500ms behind")
    void testEvaluateDrift_Between100And500ms_Behind() {
        double localPlayerTime = 124.750;
        double targetPosition = 125.000; // -250ms drift

        DriftCorrection correction = syncEngine.evaluateDrift(localPlayerTime, targetPosition);

        assertThat(correction.getType()).isEqualTo(DriftCorrectionType.MICRO_ADJUST_ACCELERATE);
        assertThat(correction.getAdjustedPlaybackRate()).isEqualTo(1.05);
        assertThat(correction.isHardSeekRequired()).isFalse();
    }

    @Test
    @DisplayName("Should trigger HARD_SEEK when drift exceeds 500ms")
    void testEvaluateDrift_Exceeding500ms() {
        double localPlayerTime = 120.000;
        double targetPosition = 125.000; // 5000ms drift

        DriftCorrection correction = syncEngine.evaluateDrift(localPlayerTime, targetPosition);

        assertThat(correction.getType()).isEqualTo(DriftCorrectionType.HARD_SEEK);
        assertThat(correction.getTargetSeekOffset()).isEqualTo(125.000);
        assertThat(correction.isHardSeekRequired()).isTrue();
    }
}
