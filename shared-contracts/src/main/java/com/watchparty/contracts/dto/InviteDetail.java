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
public class InviteDetail implements Serializable {
    private static final long serialVersionUID = 1L;

    private String phoneNumber;
    private String inviteToken;
    private String deepLinkUrl;
    private Instant expiresAt;
}
