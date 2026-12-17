package com.watchparty.core.entity;

import com.watchparty.contracts.enums.UserRole;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = "room_participants")
@CompoundIndex(name = "room_user_idx", def = "{'roomId': 1, 'userId': 1}", unique = true)
public class RoomParticipantDocument {

    @Id
    private String id;

    private String roomId;
    private String userId;
    private UserRole role;
    private String primaryDeviceId;
    private String secondaryDeviceId;
    private Instant joinedAt;
    private Instant leftAt;
    @Builder.Default
    private String status = "CONNECTED"; // "CONNECTED", "DISCONNECTED", "LEFT"
}
