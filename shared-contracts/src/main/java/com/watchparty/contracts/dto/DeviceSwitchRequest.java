package com.watchparty.contracts.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DeviceSwitchRequest implements Serializable {
    private static final long serialVersionUID = 1L;

    @NotBlank(message = "targetDeviceId is required")
    private String targetDeviceId;
}
