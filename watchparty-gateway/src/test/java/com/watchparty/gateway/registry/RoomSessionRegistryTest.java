package com.watchparty.gateway.registry;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.web.reactive.socket.WebSocketSession;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class RoomSessionRegistryTest {

    private RoomSessionRegistry registry;

    @BeforeEach
    void setUp() {
        registry = new RoomSessionRegistry();
    }

    @Test
    @DisplayName("Should register and unregister WebSocket sessions by room")
    void testRegisterAndUnregister() {
        WebSocketSession session1 = mock(WebSocketSession.class);
        WebSocketSession session2 = mock(WebSocketSession.class);
        when(session1.getId()).thenReturn("s1");
        when(session2.getId()).thenReturn("s2");

        registry.registerSession("rm_101", session1);
        registry.registerSession("rm_101", session2);

        assertThat(registry.getActiveSessionCount("rm_101")).isEqualTo(2);

        registry.unregisterSession("rm_101", "s1");
        assertThat(registry.getActiveSessionCount("rm_101")).isEqualTo(1);

        registry.unregisterSession("rm_101", "s2");
        assertThat(registry.getActiveSessionCount("rm_101")).isEqualTo(0);
    }
}
