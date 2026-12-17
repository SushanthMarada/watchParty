package com.watchparty.contracts.dto;

import com.watchparty.contracts.enums.SubscriptionStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AuthResponse implements Serializable {
    private static final long serialVersionUID = 1L;

    private String userId;
    private String fullName;
    private String phoneNumber;
    private SubscriptionStatus subscriptionStatus;
    private String token;
}
