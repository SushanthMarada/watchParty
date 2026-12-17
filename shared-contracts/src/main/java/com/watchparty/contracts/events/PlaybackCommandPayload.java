package com.watchparty.contracts.events;

import com.watchparty.contracts.enums.PlaybackAction;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PlaybackCommandPayload implements Serializable {
    private static final long serialVersionUID = 1L;

    private PlaybackAction action;
    private double anchorOffset;
    @Builder.Default
    private double playbackRate = 1.0;
    private long sequenceNumber;
    private long ownershipEpoch;
}
