package com.watchparty.core.repository;

import com.watchparty.core.entity.RoomAnalyticsDocument;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface RoomAnalyticsRepository extends MongoRepository<RoomAnalyticsDocument, String> {
    Optional<RoomAnalyticsDocument> findByRoomId(String roomId);
}
