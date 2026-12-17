package com.watchparty.core.service;

import com.watchparty.contracts.dto.AdminRoomTelemetryResponse;
import com.watchparty.core.entity.RoomAnalyticsDocument;
import com.watchparty.core.entity.RoomDocument;

import java.util.List;
import java.util.Optional;

public interface AdminTelemetryService {

    List<RoomDocument> listActiveRooms();

    AdminRoomTelemetryResponse inspectRoomTelemetry(String roomId);

    void recordRoomAnalytics(String roomId, RoomDocument room);

    Optional<RoomAnalyticsDocument> getRoomAnalytics(String roomId);
}
