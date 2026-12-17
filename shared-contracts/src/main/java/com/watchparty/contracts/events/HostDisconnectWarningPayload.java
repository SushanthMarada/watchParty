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
public class HostDisconnectWarningPayload implements Serializable {
    private static final long serialVersionUID = 1L;

    @Builder.Default
    private PlaybackState status = PlaybackState.PAUSED_DISCONNECTED;
    @Builder.Default
    private int gracePeriodSeconds = 30;
    private long disconnectedAtEpoch;
    private long reconnectDeadlineEpoch;
}
