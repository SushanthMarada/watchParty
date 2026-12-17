package com.watchparty.contracts.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.time.Instant;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DeviceSwitchResponse implements Serializable {
    private static final long serialVersionUID = 1L;

    private String status;
    private String roomId;
    private String hostUserId;
    private String previousPrimaryDevice;
    private String currentPrimaryDevice;
    private long ownershipEpoch;
    private Instant updatedAt;
}
