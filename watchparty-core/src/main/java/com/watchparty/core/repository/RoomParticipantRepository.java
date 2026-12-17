package com.watchparty.core.repository;

import com.watchparty.core.entity.RoomParticipantDocument;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface RoomParticipantRepository extends MongoRepository<RoomParticipantDocument, String> {
    List<RoomParticipantDocument> findByRoomId(String roomId);
    List<RoomParticipantDocument> findByRoomIdAndStatus(String roomId, String status);
    Optional<RoomParticipantDocument> findByRoomIdAndUserId(String roomId, String userId);
    long countByRoomIdAndStatus(String roomId, String status);
}
