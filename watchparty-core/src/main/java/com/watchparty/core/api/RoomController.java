package com.watchparty.core.api;

import com.watchparty.contracts.dto.*;
import com.watchparty.core.service.RoomService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/rooms")
public class RoomController {

    private final RoomService roomService;

    public RoomController(RoomService roomService) {
        this.roomService = roomService;
    }

    @PostMapping
    public ResponseEntity<RoomCreateResponse> createRoom(
            @RequestHeader(value = "X-User-Id", defaultValue = "usr_host_101") String userId,
            @Valid @RequestBody RoomCreateRequest request) {
        RoomCreateResponse response = roomService.createRoom(userId, request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @PostMapping("/{roomId}/invites")
    public ResponseEntity<InviteResponse> sendInvites(
            @PathVariable String roomId,
            @RequestHeader(value = "X-User-Id", defaultValue = "usr_host_101") String userId,
            @Valid @RequestBody InviteRequest request) {
        InviteResponse response = roomService.sendInvites(roomId, userId, request);
        return ResponseEntity.ok(response);
    }

    @PostMapping("/{roomId}/join")
    public ResponseEntity<JoinRoomResponse> joinRoom(
            @PathVariable String roomId,
            @RequestHeader(value = "X-User-Id", defaultValue = "usr_part_202") String userId,
            @Valid @RequestBody JoinRoomRequest request) {
        JoinRoomResponse response = roomService.joinRoom(roomId, userId, request);
        return ResponseEntity.ok(response);
    }

    @PostMapping("/{roomId}/leave")
    public ResponseEntity<Void> leaveRoom(
            @PathVariable String roomId,
            @RequestHeader(value = "X-User-Id", required = false) String headerUserId,
            @RequestParam(required = false) String userId,
            @RequestParam(required = false, defaultValue = "default") String deviceId) {
        String effectiveUserId = (headerUserId != null && !headerUserId.isBlank()) ? headerUserId : userId;
        if (effectiveUserId == null || effectiveUserId.isBlank()) {
            effectiveUserId = "usr_part_202";
        }
        roomService.leaveRoom(roomId, effectiveUserId, deviceId);
        return ResponseEntity.ok().build();
    }

    @PostMapping("/{roomId}/devices/switch-primary")
    public ResponseEntity<DeviceSwitchResponse> switchPrimaryDevice(
            @PathVariable String roomId,
            @RequestHeader(value = "X-User-Id", defaultValue = "usr_host_101") String userId,
            @Valid @RequestBody DeviceSwitchRequest request) {
        DeviceSwitchResponse response = roomService.switchPrimaryDevice(roomId, userId, request);
        return ResponseEntity.ok(response);
    }
}
