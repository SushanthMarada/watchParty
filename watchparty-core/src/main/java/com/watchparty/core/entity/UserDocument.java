package com.watchparty.core.entity;

import com.watchparty.contracts.enums.SubscriptionStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = "users")
public class UserDocument {

    @Id
    private String id; // e.g. "usr_..."

    private String fullName;

    @Indexed(unique = true)
    private String phoneNumberE164;

    @Builder.Default
    private SubscriptionStatus subscriptionStatus = SubscriptionStatus.SUBSCRIBED;

    private Instant createdAt;
    private Instant updatedAt;
}
