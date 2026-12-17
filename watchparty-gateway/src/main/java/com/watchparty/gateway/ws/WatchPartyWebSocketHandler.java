package com.watchparty.gateway.ws;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.watchparty.contracts.enums.PlaybackState;
import com.watchparty.contracts.enums.UserRole;
import com.watchparty.contracts.events.EventEnvelope;
import com.watchparty.contracts.events.RoomHydratePayload;
import com.watchparty.contracts.models.ConnectionTicket;
import com.watchparty.contracts.models.PlaybackStateVector;
import com.watchparty.gateway.auth.TicketValidator;
import com.watchparty.gateway.ratelimit.TokenBucketRateLimiter;
import com.watchparty.gateway.registry.RoomSessionRegistry;
import com.watchparty.gateway.router.InboundFrameRouter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.socket.CloseStatus;
import org.springframework.web.reactive.socket.WebSocketHandler;
import org.springframework.web.reactive.socket.WebSocketMessage;
import org.springframework.web.reactive.socket.WebSocketSession;
import org.springframework.web.util.UriComponentsBuilder;
import reactor.core.publisher.Mono;

import java.net.URI;
import java.util.Collections;
import java.util.Map;

@Component
public class WatchPartyWebSocketHandler implements WebSocketHandler {

    private static final Logger log = LoggerFactory.getLogger(WatchPartyWebSocketHandler.class);
    private static final String ROOM_STATE_PREFIX = "room:%s:state";

    private final TicketValidator ticketValidator;
    private final RoomSessionRegistry sessionRegistry;
    private final InboundFrameRouter frameRouter;
    private final TokenBucketRateLimiter rateLimiter;
    private final ReactiveStringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;

    public WatchPartyWebSocketHandler(TicketValidator ticketValidator,
                                      RoomSessionRegistry sessionRegistry,
                                      InboundFrameRouter frameRouter,
                                      TokenBucketRateLimiter rateLimiter,
                                      ReactiveStringRedisTemplate redisTemplate,
                                      ObjectMapper objectMapper) {
        this.ticketValidator = ticketValidator;
        this.sessionRegistry = sessionRegistry;
        this.frameRouter = frameRouter;
        this.rateLimiter = rateLimiter;
        this.redisTemplate = redisTemplate;
        this.objectMapper = objectMapper;
    }

    @Override
    public Mono<Void> handle(WebSocketSession session) {
        URI uri = session.getHandshakeInfo().getUri();
        String roomId = extractRoomId(uri);
        String ticketId = extractQueryParam(uri, "ticket");

        if (roomId == null || ticketId == null) {
            log.warn("Rejected connection: missing roomId or ticket query param in URI {}", uri);
            return session.close(new CloseStatus(4401, "Missing roomId or ticket"));
        }

        return ticketValidator.validateAndConsumeTicket(roomId, ticketId)
                .flatMap(ticket -> handleAuthenticatedSession(roomId, ticket, session))
                .onErrorResume(e -> {
                    log.warn("Handshake authentication failed for session {}: {}", session.getId(), e.getMessage());
                    return session.close(new CloseStatus(4401, e.getMessage()));
                });
    }

    private Mono<Void> handleAuthenticatedSession(String roomId, ConnectionTicket ticket, WebSocketSession session) {
        sessionRegistry.registerSession(roomId, session);

        // 1. Send initial ROOM_HYDRATE frame (Late joiner: Empty chat history)
        Mono<Void> sendHydrateMono = sendHydrateFrame(roomId, session);

        // 2. Inbound message stream handler
        Mono<Void> receiveMono = session.receive()
                .filter(msg -> msg.getType() == WebSocketMessage.Type.TEXT)
                .map(WebSocketMessage::getPayloadAsText)
                .flatMap(payload -> frameRouter.routeFrame(roomId, ticket, session, payload))
                .then();

        // 3. Clean up on disconnect
        return sendHydrateMono.then(receiveMono)
                .doFinally(signalType -> {
                    sessionRegistry.unregisterSession(roomId, session.getId());
                    rateLimiter.remove(session.getId());

                    if (ticket.getRole() == UserRole.HOST) {
                        frameRouter.notifyHostDisconnect(roomId, ticket.getUserId(), ticket.getDeviceId()).subscribe();
                    }
                    log.info("WebSocket session {} disconnected from room {}", session.getId(), roomId);
                });
    }

    private Mono<Void> sendHydrateFrame(String roomId, WebSocketSession session) {
        String key = String.format(ROOM_STATE_PREFIX, roomId);
        return redisTemplate.<String, String>opsForHash().entries(key)
                .collectMap(Map.Entry::getKey, Map.Entry::getValue)
                .defaultIfEmpty(Collections.emptyMap())
                .flatMap(entries -> {
                    RoomHydratePayload hydrate = RoomHydratePayload.builder()
                            .contentId(entries.getOrDefault("contentId", ""))
                            .playbackState(PlaybackState.valueOf(entries.getOrDefault("playbackState", "PAUSED")))
                            .anchorOffset(Double.parseDouble(entries.getOrDefault("anchorOffset", "0.0")))
                            .anchorEpoch(Long.parseLong(entries.getOrDefault("anchorEpoch", String.valueOf(System.currentTimeMillis()))))
                            .playbackRate(Double.parseDouble(entries.getOrDefault("playbackRate", "1.0")))
                            .sequenceNumber(Long.parseLong(entries.getOrDefault("sequenceNumber", "0")))
                            .ownershipEpoch(Long.parseLong(entries.getOrDefault("ownershipEpoch", "1")))
                            .hostUserId(entries.getOrDefault("hostUserId", ""))
                            .primaryDeviceId(entries.getOrDefault("primaryDeviceId", ""))
                            .activeUsersCount(sessionRegistry.getActiveSessionCount(roomId))
                            .chatHistory(Collections.emptyList()) // No past chat history for late joiners
                            .build();

                    EventEnvelope<RoomHydratePayload> env = EventEnvelope.of("ROOM_HYDRATE", roomId, "system", "", hydrate);
                    try {
                        String json = objectMapper.writeValueAsString(env);
                        return session.send(Mono.just(session.textMessage(json)));
                    } catch (Exception e) {
                        log.error("Failed to serialize ROOM_HYDRATE payload", e);
                        return Mono.empty();
                    }
                });
    }

    private String extractRoomId(URI uri) {
        String path = uri.getPath(); // e.g. /ws/room/rm_101
        String[] segments = path.split("/");
        for (int i = 0; i < segments.length; i++) {
            if ("room".equalsIgnoreCase(segments[i]) && i + 1 < segments.length) {
                return segments[i + 1];
            }
        }
        return null;
    }

    private String extractQueryParam(URI uri, String paramName) {
        return UriComponentsBuilder.fromUri(uri).build().getQueryParams().getFirst(paramName);
    }
}
