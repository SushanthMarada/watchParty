package com.watchparty.core.service;

import com.watchparty.contracts.enums.ReactionType;
import com.watchparty.contracts.errors.ErrorCode;
import com.watchparty.contracts.errors.WatchPartyException;
import com.watchparty.contracts.events.LiveReactionPayload;
import com.watchparty.contracts.models.SingleReaction;
import com.watchparty.core.entity.ChatMessageDocument;
import com.watchparty.core.redis.RedisEventPublisher;
import com.watchparty.core.redis.RedisStateRepository;
import com.watchparty.core.repository.ChatMessageRepository;
import com.watchparty.core.service.impl.ChatServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class ChatServiceTest {

    @Mock private ChatMessageRepository chatMessageRepository;
    @Mock private RedisEventPublisher eventPublisher;
    @Mock private RedisStateRepository redisStateRepository;

    private ChatService chatService;

    @BeforeEach
    void setUp() {
        chatService = new ChatServiceImpl(chatMessageRepository, eventPublisher, redisStateRepository);
    }

    @Test
    @DisplayName("Should persist and publish valid chat message")
    void testProcessChatMessage_Success() {
        var res = chatService.processChatMessage("rm_101", "usr_1", "Jamie", "What an amazing watch party!");

        assertThat(res.getMessageId()).startsWith("msg_");
        assertThat(res.getText()).isEqualTo("What an amazing watch party!");
        assertThat(res.getSenderName()).isEqualTo("Jamie");
        verify(chatMessageRepository, times(1)).save(any(ChatMessageDocument.class));
        verify(eventPublisher, times(1)).publishChatEvent(eq("rm_101"), any());
    }

    @Test
    @DisplayName("Should reject blank chat message")
    void testProcessChatMessage_Blank_Throws() {
        assertThatThrownBy(() -> chatService.processChatMessage("rm_101", "usr_1", "Jamie", "   "))
                .isInstanceOf(WatchPartyException.class)
                .hasMessageContaining(ErrorCode.ERR_INVALID_MESSAGE_PAYLOAD.name());
    }

    @Test
    @DisplayName("Should increment Redis reaction counter and publish live reactions")
    void testProcessLiveReactions_Success() {
        LiveReactionPayload payload = new LiveReactionPayload(
                "usr_1",
                List.of(new SingleReaction(ReactionType.FIRE, 4), new SingleReaction(ReactionType.HEART, 2)),
                System.currentTimeMillis()
        );

        chatService.processLiveReactions("rm_101", "usr_1", payload);

        verify(redisStateRepository, times(1)).incrementReactionCount("rm_101", 6);
        verify(eventPublisher, times(1)).publishChatEvent(eq("rm_101"), any());
    }
}
