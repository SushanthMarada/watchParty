package com.watchparty.core.api;

import com.watchparty.contracts.dto.AdminRoomTelemetryResponse;
import com.watchparty.core.entity.RoomAnalyticsDocument;
import com.watchparty.core.entity.RoomDocument;
import com.watchparty.core.service.AdminTelemetryService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/admin/rooms")
public class AdminController {

    private final AdminTelemetryService adminTelemetryService;

    public AdminController(AdminTelemetryService adminTelemetryService) {
        this.adminTelemetryService = adminTelemetryService;
    }

    @GetMapping
    public ResponseEntity<List<RoomDocument>> listActiveRooms() {
        return ResponseEntity.ok(adminTelemetryService.listActiveRooms());
    }

    @GetMapping("/active")
    public ResponseEntity<List<RoomDocument>> listActiveRoomsExplicit() {
        return ResponseEntity.ok(adminTelemetryService.listActiveRooms());
    }

    @GetMapping("/{roomId}/telemetry")
    public ResponseEntity<AdminRoomTelemetryResponse> getRoomTelemetry(@PathVariable String roomId) {
        return ResponseEntity.ok(adminTelemetryService.inspectRoomTelemetry(roomId));
    }

    @GetMapping("/{roomId}/users")
    public ResponseEntity<AdminRoomTelemetryResponse> getRoomUsers(@PathVariable String roomId) {
        return ResponseEntity.ok(adminTelemetryService.inspectRoomTelemetry(roomId));
    }

    @GetMapping("/{roomId}/analytics")
    public ResponseEntity<RoomAnalyticsDocument> getRoomAnalytics(@PathVariable String roomId) {
        return adminTelemetryService.getRoomAnalytics(roomId)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }
}
