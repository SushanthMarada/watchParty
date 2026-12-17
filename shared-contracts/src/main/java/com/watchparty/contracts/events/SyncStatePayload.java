package com.watchparty.contracts.events;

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
public class SyncStatePayload implements Serializable {
    private static final long serialVersionUID = 1L;

    private String contentId;
    private PlaybackState playbackState;
    private double anchorOffset;
    private long anchorEpoch;
    @Builder.Default
    private double playbackRate = 1.0;
    private long sequenceNumber;
    @Builder.Default
    private long ownershipEpoch = 1L;
    private String hostUserId;
    private String primaryDeviceId;
}
