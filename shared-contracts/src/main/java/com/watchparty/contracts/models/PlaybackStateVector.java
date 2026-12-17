package com.watchparty.contracts.models;

import com.watchparty.contracts.enums.PlaybackState;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PlaybackStateVector implements Serializable {
    private static final long serialVersionUID = 1L;

    private String contentId;
    @Builder.Default
    private PlaybackState playbackState = PlaybackState.PAUSED;
    @Builder.Default
    private double anchorOffset = 0.0;
    @Builder.Default
    private long anchorEpoch = System.currentTimeMillis();
    @Builder.Default
    private double playbackRate = 1.0;
    @Builder.Default
    private long sequenceNumber = 0L;
    @Builder.Default
    private long ownershipEpoch = 1L;
    private String hostUserId;
    private String primaryDeviceId;
    private String secondaryDeviceId;
}
