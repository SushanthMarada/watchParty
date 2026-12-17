package com.watchparty.contracts.dto;

import com.watchparty.contracts.enums.DeviceRole;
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
public class JoinRoomRequest implements Serializable {
    private static final long serialVersionUID = 1L;

    @NotBlank(message = "deviceId is required")
    private String deviceId;

    @Builder.Default
    private DeviceRole deviceRole = DeviceRole.PRIMARY;

    private String inviteToken;
}
