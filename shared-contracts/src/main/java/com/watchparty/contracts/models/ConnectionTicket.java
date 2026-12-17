package com.watchparty.contracts.models;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.watchparty.contracts.enums.DeviceRole;
import com.watchparty.contracts.enums.UserRole;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class ConnectionTicket implements Serializable {
    private static final long serialVersionUID = 1L;

    private String ticketId;
    private String userId;
    private String roomId;
    @Builder.Default
    private UserRole role = UserRole.PARTICIPANT;
    @Builder.Default
    private DeviceRole deviceRole = DeviceRole.PRIMARY;
    private String deviceId;
    @Builder.Default
    private long issuedAt = System.currentTimeMillis();
    @Builder.Default
    private long expiresAt = System.currentTimeMillis() + 60000;

    @JsonIgnore
    public boolean isExpired() {
        return System.currentTimeMillis() > expiresAt;
    }
}
