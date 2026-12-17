package com.watchparty.gateway.router;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.watchparty.contracts.enums.DeviceRole;
import com.watchparty.contracts.enums.PlaybackAction;
import com.watchparty.contracts.enums.UserRole;
import com.watchparty.contracts.events.EventEnvelope;
import com.watchparty.contracts.events.NtpPingPayload;
import com.watchparty.contracts.events.PlaybackCommandPayload;
import com.watchparty.contracts.models.ConnectionTicket;
import com.watchparty.gateway.ratelimit.TokenBucketRateLimiter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.socket.WebSocketMessage;
import org.springframework.web.reactive.socket.WebSocketSession;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class InboundFrameRouterTest {

    @Mock
    private WebSocketSession session;

    private ObjectMapper objectMapper;
    private TokenBucketRateLimiter rateLimiter;
    private InboundFrameRouter frameRouter;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper();
        rateLimiter = new TokenBucketRateLimiter(10, 10.0);
        WebClient.Builder webClientBuilder = WebClient.builder();
        frameRouter = new InboundFrameRouter(webClientBuilder, objectMapper, rateLimiter, "http://localhost:8080");
    }

    @Test
    @DisplayName("Should process NTP_PING and immediately return NTP_PONG frame to session")
    void testRouteFrame_NtpPing_ReturnsPong() throws Exception {
        long t0 = System.currentTimeMillis();
        EventEnvelope<NtpPingPayload> pingEnvelope = EventEnvelope.of("NTP_PING", "rm_101", "usr_1", "dev_1", new NtpPingPayload(t0));
        String json = objectMapper.writeValueAsString(pingEnvelope);

        when(session.textMessage(anyString())).thenReturn(mock(WebSocketMessage.class));
        when(session.send(any())).thenReturn(Mono.empty());

        ConnectionTicket ticket = ConnectionTicket.builder()
                .ticketId("tkt_1")
                .userId("usr_1")
                .roomId("rm_101")
                .role(UserRole.PARTICIPANT)
                .deviceId("dev_1")
                .build();

        StepVerifier.create(frameRouter.routeFrame("rm_101", ticket, session, json))
                .verifyComplete();

        ArgumentCaptor<Mono<WebSocketMessage>> captor = ArgumentCaptor.forClass(Mono.class);
        verify(session, times(1)).send(captor.capture());
    }

    @Test
    @DisplayName("Should throttle CHAT_MESSAGE when rate limiter capacity is exhausted")
    void testRouteFrame_RateLimited() throws Exception {
        // Exhaust rate limiter
        TokenBucketRateLimiter exhaustedLimiter = new TokenBucketRateLimiter(0, 0.0);
        InboundFrameRouter routerWithThrottle = new InboundFrameRouter(WebClient.builder(), objectMapper, exhaustedLimiter, "http://localhost:8080");

        when(session.getId()).thenReturn("sess_exhausted");

        String chatJson = "{\"type\":\"CHAT_MESSAGE\",\"payload\":{\"text\":\"Spam message\"}}";
        ConnectionTicket ticket = ConnectionTicket.builder().userId("usr_1").roomId("rm_101").build();

        StepVerifier.create(routerWithThrottle.routeFrame("rm_101", ticket, session, chatJson))
                .verifyComplete();
    }
}
