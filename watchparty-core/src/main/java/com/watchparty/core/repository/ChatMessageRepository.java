package com.watchparty.core.repository;

import com.watchparty.core.entity.ChatMessageDocument;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface ChatMessageRepository extends MongoRepository<ChatMessageDocument, String> {
    List<ChatMessageDocument> findByRoomIdOrderByCreatedAtDesc(String roomId, Pageable pageable);
    List<ChatMessageDocument> findByRoomIdOrderByCreatedAtAsc(String roomId);
    long countByRoomId(String roomId);
    long countByRoomIdAndSenderId(String roomId, String senderId);
}
