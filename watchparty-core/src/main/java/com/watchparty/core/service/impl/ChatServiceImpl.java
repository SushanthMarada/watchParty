package com.watchparty.core.service.impl;

import com.watchparty.core.service.ChatService;

import com.watchparty.contracts.errors.ErrorCode;
import com.watchparty.contracts.errors.WatchPartyException;
import com.watchparty.contracts.events.ChatMessagePayload;
import com.watchparty.contracts.events.EventEnvelope;
import com.watchparty.contracts.events.LiveReactionPayload;
import com.watchparty.core.entity.ChatMessageDocument;
import com.watchparty.core.redis.RedisEventPublisher;
import com.watchparty.core.redis.RedisStateRepository;
import com.watchparty.core.repository.ChatMessageRepository;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.UUID;

@Service
public class ChatServiceImpl implements ChatService {

    private final ChatMessageRepository chatMessageRepository;
    private final RedisEventPublisher eventPublisher;
    private final RedisStateRepository redisStateRepository;

    public ChatServiceImpl(ChatMessageRepository chatMessageRepository,
                       RedisEventPublisher eventPublisher,
                       RedisStateRepository redisStateRepository) {
        this.chatMessageRepository = chatMessageRepository;
        this.eventPublisher = eventPublisher;
        this.redisStateRepository = redisStateRepository;
    }

    @Override
    public ChatMessagePayload processChatMessage(String roomId, String senderId, String senderName, String text) {
        if (text == null || text.isBlank() || text.length() > 500) {
            throw new WatchPartyException(ErrorCode.ERR_INVALID_MESSAGE_PAYLOAD, "Message content must be between 1 and 500 characters");
        }

        String messageId = "msg_" + UUID.randomUUID().toString().replace("-", "");
        long now = System.currentTimeMillis();

        // Asynchronously persist to MongoDB
        ChatMessageDocument doc = ChatMessageDocument.builder()
                .id(messageId)
                .roomId(roomId)
                .senderId(senderId)
                .senderName(senderName)
                .content(text.trim())
                .createdAt(Instant.ofEpochMilli(now))
                .build();
        chatMessageRepository.save(doc);

        // Broadcast to Redis Pub/Sub channel
        ChatMessagePayload payload = ChatMessagePayload.builder()
                .messageId(messageId)
                .senderId(senderId)
                .senderName(senderName)
                .text(text.trim())
                .timestamp(now)
                .build();
        eventPublisher.publishChatEvent(roomId, EventEnvelope.of("CHAT_MESSAGE", roomId, senderId, "chat_client", payload));

        return payload;
    }

    @Override
    public void processLiveReactions(String roomId, String senderId, LiveReactionPayload payload) {
        if (payload == null || payload.getReactions() == null || payload.getReactions().isEmpty()) {
            return;
        }

        int totalCount = payload.getReactions().stream().mapToInt(r -> r.getCount()).sum();
        redisStateRepository.incrementReactionCount(roomId, totalCount);
        redisStateRepository.incrementUserReactionCount(roomId, senderId, totalCount);

        eventPublisher.publishChatEvent(roomId, EventEnvelope.of("LIVE_REACTION", roomId, senderId, "reaction_client", payload));
    }
}
