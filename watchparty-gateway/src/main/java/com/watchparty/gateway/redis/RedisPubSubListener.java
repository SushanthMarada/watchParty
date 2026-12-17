package com.watchparty.gateway.redis;

import com.watchparty.gateway.registry.RoomSessionRegistry;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.connection.ReactiveSubscription;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.data.redis.listener.PatternTopic;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.socket.WebSocketSession;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.Collection;

@Component
public class RedisPubSubListener {

    private static final Logger log = LoggerFactory.getLogger(RedisPubSubListener.class);

    private final ReactiveStringRedisTemplate reactiveRedisTemplate;
    private final RoomSessionRegistry sessionRegistry;

    public RedisPubSubListener(ReactiveStringRedisTemplate reactiveRedisTemplate,
                               RoomSessionRegistry sessionRegistry) {
        this.reactiveRedisTemplate = reactiveRedisTemplate;
        this.sessionRegistry = sessionRegistry;
    }

    @PostConstruct
    public void startListening() {
        // Subscribe to all room sync and chat channels: pubsub:room:<roomId>:sync & pubsub:room:<roomId>:chat
        reactiveRedisTemplate.listenTo(PatternTopic.of("pubsub:room:*:*"))
                .flatMap(this::handleIncomingMessage)
                .onErrorContinue((err, obj) -> log.error("Error processing Redis pub/sub frame", err))
                .subscribe();

        log.info("RedisPubSubListener initialized and listening on pattern 'pubsub:room:*:*'");
    }

    private Mono<Void> handleIncomingMessage(ReactiveSubscription.Message<String, String> msg) {
        String channel = msg.getChannel();
        String body = msg.getMessage();

        // Extract roomId from channel pattern: pubsub:room:<roomId>:<type>
        String[] parts = channel.split(":");
        if (parts.length >= 3) {
            String roomId = parts[2];
            return broadcastToRoom(roomId, body);
        }
        return Mono.empty();
    }

    public Mono<Void> broadcastToRoom(String roomId, String textPayload) {
        Collection<WebSocketSession> sessions = sessionRegistry.getSessionsForRoom(roomId);
        if (sessions.isEmpty()) {
            return Mono.empty();
        }

        return Flux.fromIterable(sessions)
                .filter(WebSocketSession::isOpen)
                .flatMap(s -> s.send(Mono.just(s.textMessage(textPayload))).onErrorResume(e -> {
                    log.warn("Failed to write frame to session {}", s.getId(), e);
                    return Mono.empty();
                }))
                .then();
    }
}
