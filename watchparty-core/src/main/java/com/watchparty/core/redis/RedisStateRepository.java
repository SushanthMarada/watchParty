package com.watchparty.core.redis;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.watchparty.contracts.enums.PlaybackState;
import com.watchparty.contracts.models.ConnectionTicket;
import com.watchparty.contracts.models.PlaybackStateVector;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Repository;

import java.time.Duration;
import java.util.*;

@Repository
public class RedisStateRepository {

    private static final Logger log = LoggerFactory.getLogger(RedisStateRepository.class);

    private static final String ROOM_STATE_PREFIX = "room:%s:state";
    private static final String USER_DEVICES_PREFIX = "room:%s:devices:%s";
    private static final String TICKET_PREFIX = "ticket:%s";
    private static final String FAILOVER_LOCK_PREFIX = "lock:room:%s:host_failover";
    private static final String REACTION_COUNTER_PREFIX = "room:%s:reaction_counter";

    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;

    public RedisStateRepository(StringRedisTemplate redisTemplate, ObjectMapper objectMapper) {
        this.redisTemplate = redisTemplate;
        this.objectMapper = objectMapper;
    }

    public void saveRoomPlaybackState(String roomId, PlaybackStateVector vector) {
        String key = String.format(ROOM_STATE_PREFIX, roomId);
        Map<String, String> hash = new HashMap<>();
        hash.put("contentId", vector.getContentId() != null ? vector.getContentId() : "");
        hash.put("playbackState", vector.getPlaybackState() != null ? vector.getPlaybackState().name() : PlaybackState.PAUSED.name());
        hash.put("anchorOffset", String.valueOf(vector.getAnchorOffset()));
        hash.put("anchorEpoch", String.valueOf(vector.getAnchorEpoch()));
        hash.put("playbackRate", String.valueOf(vector.getPlaybackRate()));
        hash.put("sequenceNumber", String.valueOf(vector.getSequenceNumber()));
        hash.put("ownershipEpoch", String.valueOf(vector.getOwnershipEpoch()));
        hash.put("hostUserId", vector.getHostUserId() != null ? vector.getHostUserId() : "");
        hash.put("primaryDeviceId", vector.getPrimaryDeviceId() != null ? vector.getPrimaryDeviceId() : "");
        hash.put("secondaryDeviceId", vector.getSecondaryDeviceId() != null ? vector.getSecondaryDeviceId() : "");

        redisTemplate.opsForHash().putAll(key, hash);
        redisTemplate.expire(key, Duration.ofHours(4));
    }

    public Optional<PlaybackStateVector> getRoomPlaybackState(String roomId) {
        String key = String.format(ROOM_STATE_PREFIX, roomId);
        Map<Object, Object> entries = redisTemplate.opsForHash().entries(key);
        if (entries == null || entries.isEmpty()) {
            return Optional.empty();
        }

        try {
            PlaybackStateVector vector = PlaybackStateVector.builder()
                    .contentId((String) entries.get("contentId"))
                    .playbackState(PlaybackState.valueOf((String) entries.getOrDefault("playbackState", "PAUSED")))
                    .anchorOffset(Double.parseDouble((String) entries.getOrDefault("anchorOffset", "0.0")))
                    .anchorEpoch(Long.parseLong((String) entries.getOrDefault("anchorEpoch", String.valueOf(System.currentTimeMillis()))))
                    .playbackRate(Double.parseDouble((String) entries.getOrDefault("playbackRate", "1.0")))
                    .sequenceNumber(Long.parseLong((String) entries.getOrDefault("sequenceNumber", "0")))
                    .ownershipEpoch(Long.parseLong((String) entries.getOrDefault("ownershipEpoch", "1")))
                    .hostUserId((String) entries.get("hostUserId"))
                    .primaryDeviceId((String) entries.get("primaryDeviceId"))
                    .secondaryDeviceId((String) entries.get("secondaryDeviceId"))
                    .build();
            return Optional.of(vector);
        } catch (Exception e) {
            log.error("Failed to parse playback state vector for room {}", roomId, e);
            return Optional.empty();
        }
    }

    public void registerUserDevice(String roomId, String userId, String deviceId) {
        String key = String.format(USER_DEVICES_PREFIX, roomId, userId);
        redisTemplate.opsForSet().add(key, deviceId);
        redisTemplate.expire(key, Duration.ofHours(4));
    }

    public void removeUserDevice(String roomId, String userId, String deviceId) {
        String key = String.format(USER_DEVICES_PREFIX, roomId, userId);
        redisTemplate.opsForSet().remove(key, deviceId);
    }

    public Set<String> getUserDevices(String roomId, String userId) {
        String key = String.format(USER_DEVICES_PREFIX, roomId, userId);
        Set<String> members = redisTemplate.opsForSet().members(key);
        return members != null ? members : Collections.emptySet();
    }

    public void saveConnectionTicket(ConnectionTicket ticket, Duration ttl) {
        String key = String.format(TICKET_PREFIX, ticket.getTicketId());
        try {
            String json = objectMapper.writeValueAsString(ticket);
            redisTemplate.opsForValue().set(key, json, ttl);
        } catch (Exception e) {
            log.error("Failed to serialize connection ticket {}", ticket.getTicketId(), e);
        }
    }

    public Optional<ConnectionTicket> consumeConnectionTicket(String ticketId) {
        String key = String.format(TICKET_PREFIX, ticketId);
        String json = redisTemplate.opsForValue().getAndDelete(key);
        if (json == null || json.isBlank()) {
            return Optional.empty();
        }
        try {
            return Optional.of(objectMapper.readValue(json, ConnectionTicket.class));
        } catch (Exception e) {
            log.error("Failed to deserialize connection ticket {}", ticketId, e);
            return Optional.empty();
        }
    }

    public boolean acquireFailoverLock(String roomId, String nodeInstanceId, Duration lockTtl) {
        String key = String.format(FAILOVER_LOCK_PREFIX, roomId);
        Boolean acquired = redisTemplate.opsForValue().setIfAbsent(key, nodeInstanceId, lockTtl);
        return Boolean.TRUE.equals(acquired);
    }

    public void releaseFailoverLock(String roomId) {
        String key = String.format(FAILOVER_LOCK_PREFIX, roomId);
        redisTemplate.delete(key);
    }

    private static final String USER_REACTIONS_PREFIX = "room:%s:user_reactions";

    public void incrementReactionCount(String roomId, int count) {
        String key = String.format(REACTION_COUNTER_PREFIX, roomId);
        redisTemplate.opsForValue().increment(key, count);
        redisTemplate.expire(key, Duration.ofHours(4));
    }

    public long getReactionCount(String roomId) {
        String key = String.format(REACTION_COUNTER_PREFIX, roomId);
        String val = redisTemplate.opsForValue().get(key);
        return val != null ? Long.parseLong(val) : 0L;
    }

    public void incrementUserReactionCount(String roomId, String userId, int count) {
        String key = String.format(USER_REACTIONS_PREFIX, roomId);
        redisTemplate.opsForHash().increment(key, userId, count);
        redisTemplate.expire(key, Duration.ofHours(4));
    }

    public Map<String, Long> getUserReactionCounts(String roomId) {
        String key = String.format(USER_REACTIONS_PREFIX, roomId);
        Map<Object, Object> entries = redisTemplate.opsForHash().entries(key);
        Map<String, Long> result = new HashMap<>();
        if (entries != null) {
            for (Map.Entry<Object, Object> entry : entries.entrySet()) {
                try {
                    result.put((String) entry.getKey(), Long.parseLong(entry.getValue().toString()));
                } catch (Exception ignored) {}
            }
        }
        return result;
    }
}
