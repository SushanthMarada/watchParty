package com.watchparty.core.entity;

import com.watchparty.contracts.enums.RoomStatus;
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
@Document(collection = "rooms")
public class RoomDocument {

    @Id
    private String id; // e.g. "rm_9f2a1b4c"

    private String contentId;
    private String title;

    @Indexed
    private String hostUserId;

    private int maxParticipants;

    @Indexed
    private RoomStatus status;

    private long ownershipEpoch;
    private Instant createdAt;
    private Instant updatedAt;
    private Instant terminatedAt;
}
