package com.watchparty.contracts.dto;

import com.watchparty.contracts.enums.SubscriptionStatus;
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
public class SignupRequest implements Serializable {
    private static final long serialVersionUID = 1L;

    @NotBlank(message = "fullName is required")
    private String fullName;

    @NotBlank(message = "phoneNumber is required")
    private String phoneNumber;

    @Builder.Default
    private SubscriptionStatus subscriptionStatus = SubscriptionStatus.SUBSCRIBED;
}
