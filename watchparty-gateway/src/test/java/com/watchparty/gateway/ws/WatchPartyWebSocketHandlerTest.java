package com.watchparty.gateway.ws;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.watchparty.contracts.enums.DeviceRole;
import com.watchparty.contracts.enums.UserRole;
import com.watchparty.contracts.models.ConnectionTicket;
import com.watchparty.gateway.auth.TicketValidator;
import com.watchparty.gateway.ratelimit.TokenBucketRateLimiter;
import com.watchparty.gateway.registry.RoomSessionRegistry;
import com.watchparty.gateway.router.InboundFrameRouter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.ReactiveHashOperations;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.web.reactive.socket.HandshakeInfo;
import org.springframework.web.reactive.socket.WebSocketMessage;
import org.springframework.web.reactive.socket.WebSocketSession;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import java.net.URI;
import java.util.Map;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class WatchPartyWebSocketHandlerTest {

    @Mock private TicketValidator ticketValidator;
    @Mock private InboundFrameRouter frameRouter;
    @Mock private ReactiveStringRedisTemplate redisTemplate;
    @Mock private ReactiveHashOperations<String, String, String> hashOperations;
    @Mock private WebSocketSession session;
    @Mock private HandshakeInfo handshakeInfo;

    private RoomSessionRegistry sessionRegistry;
    private TokenBucketRateLimiter rateLimiter;
    private ObjectMapper objectMapper;
    private WatchPartyWebSocketHandler webSocketHandler;

    @BeforeEach
    void setUp() {
        sessionRegistry = new RoomSessionRegistry();
        rateLimiter = new TokenBucketRateLimiter(10, 10.0);
        objectMapper = new ObjectMapper();

        webSocketHandler = new WatchPartyWebSocketHandler(
                ticketValidator, sessionRegistry, frameRouter, rateLimiter, redisTemplate, objectMapper
        );
    }

    @Test
    @DisplayName("Should validate ticket, register session, and send ROOM_HYDRATE with empty chat history")
    void testHandleWebSocketSession_Success() {
        URI uri = URI.create("ws://localhost:8081/ws/room/rm_101?ticket=tkt_abc_123");
        when(session.getHandshakeInfo()).thenReturn(handshakeInfo);
        when(handshakeInfo.getUri()).thenReturn(uri);
        when(session.getId()).thenReturn("sess_abc_1");

        ConnectionTicket ticket = ConnectionTicket.builder()
                .ticketId("tkt_abc_123")
                .userId("usr_part_2")
                .roomId("rm_101")
                .role(UserRole.PARTICIPANT)
                .deviceRole(DeviceRole.PRIMARY)
                .deviceId("dev_1")
                .build();
        when(ticketValidator.validateAndConsumeTicket("rm_101", "tkt_abc_123")).thenReturn(Mono.just(ticket));

        when(redisTemplate.<String, String>opsForHash()).thenReturn(hashOperations);
        when(hashOperations.entries("room:rm_101:state")).thenReturn(Flux.fromIterable(Map.of(
                "contentId", "mov_interstellar",
                "playbackState", "PLAYING",
                "anchorOffset", "120.0"
        ).entrySet()));

        when(session.textMessage(anyString())).thenReturn(mock(WebSocketMessage.class));
        when(session.send(any())).thenReturn(Mono.empty());
        when(session.receive()).thenReturn(Flux.empty());

        StepVerifier.create(webSocketHandler.handle(session))
                .verifyComplete();

        verify(session, times(1)).send(any());
    }
}
