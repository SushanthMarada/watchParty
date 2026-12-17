package com.watchparty.core.service;

import com.watchparty.contracts.events.ChatMessagePayload;
import com.watchparty.contracts.events.LiveReactionPayload;

public interface ChatService {

    ChatMessagePayload processChatMessage(String roomId, String senderId, String senderName, String text);

    void processLiveReactions(String roomId, String senderId, LiveReactionPayload payload);
}
