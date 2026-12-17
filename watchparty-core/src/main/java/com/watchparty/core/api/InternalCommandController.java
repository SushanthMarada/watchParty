package com.watchparty.core.api;

import com.watchparty.contracts.events.ChatMessagePayload;
import com.watchparty.contracts.events.LiveReactionPayload;
import com.watchparty.contracts.events.PlaybackCommandPayload;
import com.watchparty.contracts.events.SyncStatePayload;
import com.watchparty.core.service.ChatService;
import com.watchparty.core.service.HostFailoverService;
import com.watchparty.core.service.PlaybackService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/internal/api/v1/rooms")
public class InternalCommandController {

    private final PlaybackService playbackService;
    private final ChatService chatService;
    private final HostFailoverService failoverService;

    public InternalCommandController(PlaybackService playbackService,
                                     ChatService chatService,
                                     HostFailoverService failoverService) {
        this.playbackService = playbackService;
        this.chatService = chatService;
        this.failoverService = failoverService;
    }

    @PostMapping("/{roomId}/playback-command")
    public ResponseEntity<SyncStatePayload> handlePlaybackCommand(
            @PathVariable String roomId,
            @RequestHeader("X-User-Id") String userId,
            @RequestHeader(value = "X-Device-Id", defaultValue = "default") String deviceId,
            @RequestBody PlaybackCommandPayload payload) {
        SyncStatePayload result = playbackService.processPlaybackCommand(roomId, userId, deviceId, payload);
        return ResponseEntity.ok(result);
    }

    @PostMapping("/{roomId}/chat-message")
    public ResponseEntity<ChatMessagePayload> handleChatMessage(
            @PathVariable String roomId,
            @RequestHeader("X-User-Id") String userId,
            @RequestHeader(value = "X-User-Name", defaultValue = "Anonymous") String userName,
            @RequestBody ChatMessagePayload payload) {
        ChatMessagePayload result = chatService.processChatMessage(roomId, userId, userName, payload.getText());
        return ResponseEntity.ok(result);
    }

    @PostMapping("/{roomId}/live-reactions")
    public ResponseEntity<Void> handleLiveReactions(
            @PathVariable String roomId,
            @RequestHeader("X-User-Id") String userId,
            @RequestBody LiveReactionPayload payload) {
        chatService.processLiveReactions(roomId, userId, payload);
        return ResponseEntity.ok().build();
    }

    @PostMapping("/{roomId}/disconnect-host")
    public ResponseEntity<Void> handleHostDisconnect(
            @PathVariable String roomId,
            @RequestHeader("X-User-Id") String hostUserId,
            @RequestHeader(value = "X-Device-Id", defaultValue = "default") String deviceId) {
        failoverService.handleHostDisconnect(roomId, hostUserId, deviceId);
        return ResponseEntity.ok().build();
    }
}
