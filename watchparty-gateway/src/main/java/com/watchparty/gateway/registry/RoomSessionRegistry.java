package com.watchparty.gateway.registry;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.socket.WebSocketSession;

import java.util.Collection;
import java.util.Collections;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Component
public class RoomSessionRegistry {

    private static final Logger log = LoggerFactory.getLogger(RoomSessionRegistry.class);

    // Map: roomId -> (sessionId -> WebSocketSession)
    private final Map<String, Map<String, WebSocketSession>> roomSessions = new ConcurrentHashMap<>();

    public void registerSession(String roomId, WebSocketSession session) {
        roomSessions.computeIfAbsent(roomId, k -> new ConcurrentHashMap<>()).put(session.getId(), session);
        log.debug("Registered session {} in room {}. Total in room: {}", session.getId(), roomId, getActiveSessionCount(roomId));
    }

    public void unregisterSession(String roomId, String sessionId) {
        Map<String, WebSocketSession> sessions = roomSessions.get(roomId);
        if (sessions != null) {
            sessions.remove(sessionId);
            if (sessions.isEmpty()) {
                roomSessions.remove(roomId);
            }
            log.debug("Unregistered session {} from room {}.", sessionId, roomId);
        }
    }

    public Collection<WebSocketSession> getSessionsForRoom(String roomId) {
        Map<String, WebSocketSession> sessions = roomSessions.get(roomId);
        return sessions != null ? sessions.values() : Collections.emptyList();
    }

    public int getActiveSessionCount(String roomId) {
        Map<String, WebSocketSession> sessions = roomSessions.get(roomId);
        return sessions != null ? sessions.size() : 0;
    }
}
