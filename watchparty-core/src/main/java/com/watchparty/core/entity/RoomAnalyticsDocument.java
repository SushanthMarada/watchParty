package com.watchparty.core.entity;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = "room_analytics")
public class RoomAnalyticsDocument {

    @Id
    private String id; // roomId

    @Indexed
    private String roomId;

    private String title;
    private String contentId;
    private String hostUserId;
    private int totalParticipants;
    private long totalChatMessages;
    private long totalReactions;
    private long durationSeconds;

    @Builder.Default
    private List<UserInteractionSummary> userInteractions = new ArrayList<>();

    private Instant createdAt;
    private Instant endedAt;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class UserInteractionSummary {
        private String userId;
        private String userName;
        private String role;
        private long chatCount;
        private long reactionCount;
        private long participationTimeSeconds;
    }
}
