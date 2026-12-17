package com.watchparty.core.repository;

import com.watchparty.contracts.enums.RoomStatus;
import com.watchparty.core.entity.RoomDocument;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface RoomRepository extends MongoRepository<RoomDocument, String> {
    List<RoomDocument> findByStatus(RoomStatus status);
    List<RoomDocument> findByHostUserId(String hostUserId);
}
