package com.watchparty.contracts.models;

import com.watchparty.contracts.enums.DriftCorrectionType;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DriftCorrection implements Serializable {
    private static final long serialVersionUID = 1L;

    private DriftCorrectionType type;
    private double driftMs;
    private double adjustedPlaybackRate;
    private double targetSeekOffset;
    private boolean hardSeekRequired;

    public static DriftCorrection inSync(double driftMs) {
        return new DriftCorrection(DriftCorrectionType.IN_SYNC, driftMs, 1.0, 0.0, false);
    }

    public static DriftCorrection microAdjust(DriftCorrectionType type, double driftMs, double adjustedPlaybackRate) {
        return new DriftCorrection(type, driftMs, adjustedPlaybackRate, 0.0, false);
    }

    public static DriftCorrection hardSeek(double driftMs, double targetSeekOffset) {
        return new DriftCorrection(DriftCorrectionType.HARD_SEEK, driftMs, 1.0, targetSeekOffset, true);
    }
}
