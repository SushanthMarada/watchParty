package com.watchparty.core.redis;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.watchparty.contracts.events.EventEnvelope;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

@Component
public class RedisEventPublisher {

    private static final Logger log = LoggerFactory.getLogger(RedisEventPublisher.class);

    private static final String SYNC_CHANNEL_PREFIX = "pubsub:room:%s:sync";
    private static final String CHAT_CHANNEL_PREFIX = "pubsub:room:%s:chat";

    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;

    public RedisEventPublisher(StringRedisTemplate redisTemplate, ObjectMapper objectMapper) {
        this.redisTemplate = redisTemplate;
        this.objectMapper = objectMapper;
    }

    public void publishSyncEvent(String roomId, EventEnvelope<?> event) {
        String channel = String.format(SYNC_CHANNEL_PREFIX, roomId);
        publish(channel, event);
    }

    public void publishChatEvent(String roomId, EventEnvelope<?> event) {
        String channel = String.format(CHAT_CHANNEL_PREFIX, roomId);
        publish(channel, event);
    }

    private void publish(String channel, EventEnvelope<?> event) {
        try {
            String json = objectMapper.writeValueAsString(event);
            redisTemplate.convertAndSend(channel, json);
            log.debug("Published event [{}] to channel [{}]", event.getType(), channel);
        } catch (Exception e) {
            log.error("Failed to publish event to Redis channel {}", channel, e);
        }
    }
}
