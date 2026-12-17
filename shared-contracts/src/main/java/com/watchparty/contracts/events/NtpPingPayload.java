package com.watchparty.contracts.events;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class NtpPingPayload implements Serializable {
    private static final long serialVersionUID = 1L;

    private long clientSendEpoch;
}
