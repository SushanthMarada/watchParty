package com.watchparty.gateway.router;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.watchparty.contracts.events.*;
import com.watchparty.contracts.models.ConnectionTicket;
import com.watchparty.gateway.ratelimit.TokenBucketRateLimiter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.socket.WebSocketSession;
import reactor.core.publisher.Mono;

@Component
public class InboundFrameRouter {

    private static final Logger log = LoggerFactory.getLogger(InboundFrameRouter.class);

    private final WebClient webClient;
    private final ObjectMapper objectMapper;
    private final TokenBucketRateLimiter rateLimiter;

    public InboundFrameRouter(WebClient.Builder webClientBuilder,
                              ObjectMapper objectMapper,
                              TokenBucketRateLimiter rateLimiter,
                              @Value("${watchparty.core.url:http://localhost:8080}") String coreUrl) {
        this.webClient = webClientBuilder.baseUrl(coreUrl).build();
        this.objectMapper = objectMapper;
        this.rateLimiter = rateLimiter;
    }

    public Mono<Void> routeFrame(String roomId, ConnectionTicket ticket, WebSocketSession session, String payloadText) {
        try {
            JsonNode root = objectMapper.readTree(payloadText);
            String type = root.has("type") ? root.get("type").asText() : "";
            JsonNode payloadNode = root.get("payload");

            if ("NTP_PING".equalsIgnoreCase(type)) {
                return handleNtpPing(session, payloadNode);
            }

            if ("PLAYBACK_COMMAND".equalsIgnoreCase(type)) {
                PlaybackCommandPayload cmd = objectMapper.treeToValue(payloadNode, PlaybackCommandPayload.class);
                return dispatchPlaybackCommand(roomId, ticket, cmd)
                        .onErrorResume(e -> {
                            log.error("Failed to dispatch playback command for room {}", roomId, e);
                            return Mono.empty();
                        });
            }

            if ("CHAT_MESSAGE".equalsIgnoreCase(type)) {
                if (!rateLimiter.tryConsume(session.getId())) {
                    log.warn("Rate limit exceeded for session {} on CHAT_MESSAGE", session.getId());
                    return Mono.empty();
                }
                ChatMessagePayload chat = objectMapper.treeToValue(payloadNode, ChatMessagePayload.class);
                return dispatchChatMessage(roomId, ticket, chat);
            }

            if ("LIVE_REACTION".equalsIgnoreCase(type)) {
                if (!rateLimiter.tryConsume(session.getId())) {
                    log.warn("Rate limit exceeded for session {} on LIVE_REACTION", session.getId());
                    return Mono.empty();
                }
                LiveReactionPayload react = objectMapper.treeToValue(payloadNode, LiveReactionPayload.class);
                return dispatchLiveReaction(roomId, ticket, react);
            }

            if ("LEAVE_ROOM".equalsIgnoreCase(type)) {
                return session.close();
            }

            log.warn("Unknown frame type [{}] received from session {}", type, session.getId());
            return Mono.empty();
        } catch (Exception e) {
            log.error("Failed to route inbound frame for room {}", roomId, e);
            return Mono.empty();
        }
    }

    private Mono<Void> handleNtpPing(WebSocketSession session, JsonNode payloadNode) {
        long t0 = payloadNode.has("clientSendEpoch") ? payloadNode.get("clientSendEpoch").asLong() : System.currentTimeMillis();
        long t1 = System.currentTimeMillis();
        long t2 = System.currentTimeMillis();

        NtpPongPayload pong = new NtpPongPayload(t0, t1, t2);
        EventEnvelope<NtpPongPayload> env = EventEnvelope.of("NTP_PONG", "", "gateway", "", pong);

        try {
            String json = objectMapper.writeValueAsString(env);
            return session.send(Mono.just(session.textMessage(json)));
        } catch (Exception e) {
            log.error("Failed to serialize NTP_PONG", e);
            return Mono.empty();
        }
    }

    private Mono<Void> dispatchPlaybackCommand(String roomId, ConnectionTicket ticket, PlaybackCommandPayload cmd) {
        return webClient.post()
                .uri("/internal/api/v1/rooms/{roomId}/playback-command", roomId)
                .header("X-User-Id", ticket.getUserId())
                .header("X-Device-Id", ticket.getDeviceId())
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(cmd)
                .retrieve()
                .toBodilessEntity()
                .then();
    }

    private Mono<Void> dispatchChatMessage(String roomId, ConnectionTicket ticket, ChatMessagePayload chat) {
        return webClient.post()
                .uri("/internal/api/v1/rooms/{roomId}/chat-message", roomId)
                .header("X-User-Id", ticket.getUserId())
                .header("X-User-Name", chat.getSenderName() != null ? chat.getSenderName() : ticket.getUserId())
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(chat)
                .retrieve()
                .toBodilessEntity()
                .then();
    }

    private Mono<Void> dispatchLiveReaction(String roomId, ConnectionTicket ticket, LiveReactionPayload react) {
        return webClient.post()
                .uri("/internal/api/v1/rooms/{roomId}/live-reactions", roomId)
                .header("X-User-Id", ticket.getUserId())
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(react)
                .retrieve()
                .toBodilessEntity()
                .then();
    }

    public Mono<Void> notifyHostDisconnect(String roomId, String hostUserId, String deviceId) {
        return webClient.post()
                .uri("/internal/api/v1/rooms/{roomId}/disconnect-host", roomId)
                .header("X-User-Id", hostUserId)
                .header("X-Device-Id", deviceId)
                .retrieve()
                .toBodilessEntity()
                .then()
                .onErrorResume(e -> {
                    log.error("Failed to notify core of host disconnect in room {}", roomId, e);
                    return Mono.empty();
                });
    }
}
