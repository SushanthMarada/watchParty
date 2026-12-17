package com.watchparty.core.entity;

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
@Document(collection = "room_invitations")
public class RoomInvitationDocument {

    @Id
    private String id;

    @Indexed
    private String roomId;

    private String inviterUserId;
    private String phoneNumberE164;

    @Indexed(unique = true)
    private String inviteToken;

    @Builder.Default
    private String status = "PENDING"; // "PENDING", "ACCEPTED", "EXPIRED"
    private Instant createdAt;

    @Indexed(expireAfterSeconds = 0)
    private Instant expiresAt;
}
