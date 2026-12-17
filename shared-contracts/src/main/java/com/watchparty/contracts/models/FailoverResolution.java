package com.watchparty.contracts.models;

import com.watchparty.contracts.enums.FailoverAction;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FailoverResolution implements Serializable {
    private static final long serialVersionUID = 1L;

    private FailoverAction action;
    private String newHostUserId;
    private String newPrimaryDeviceId;
    private long newEpoch;
    private String reason;
}
