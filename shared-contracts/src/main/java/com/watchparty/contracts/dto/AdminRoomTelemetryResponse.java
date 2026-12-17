package com.watchparty.contracts.dto;

import com.watchparty.contracts.enums.RoomStatus;
import com.watchparty.contracts.models.UserDeviceManifest;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AdminRoomTelemetryResponse implements Serializable {
    private static final long serialVersionUID = 1L;

    private String roomId;
    private String contentId;
    private String title;
    private RoomStatus status;
    private String hostUserId;
    private String primaryDeviceId;
    private String secondaryDeviceId;
    private int totalUsers;
    @Builder.Default
    private List<UserDeviceManifest> userDevices = new ArrayList<>();
    private double reactionsPerUserPerMin;
    @Builder.Default
    private double reactionsPerUser = 0.0;
    @Builder.Default
    private Map<String, Long> userReactions = new HashMap<>();
    private long durationSeconds;
    private Instant createdAt;

    public AdminRoomTelemetryResponse(String roomId, String contentId, String title, RoomStatus status,
                                      String hostUserId, String primaryDeviceId, String secondaryDeviceId,
                                      int totalUsers, List<UserDeviceManifest> userDevices,
                                      double reactionsPerUserPerMin, long durationSeconds, Instant createdAt) {
        this.roomId = roomId;
        this.contentId = contentId;
        this.title = title;
        this.status = status;
        this.hostUserId = hostUserId;
        this.primaryDeviceId = primaryDeviceId;
        this.secondaryDeviceId = secondaryDeviceId;
        this.totalUsers = totalUsers;
        this.userDevices = userDevices != null ? userDevices : new ArrayList<>();
        this.reactionsPerUserPerMin = reactionsPerUserPerMin;
        this.durationSeconds = durationSeconds;
        this.createdAt = createdAt;
        this.reactionsPerUser = 0.0;
        this.userReactions = new HashMap<>();
    }
}
