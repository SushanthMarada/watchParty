package com.watchparty.core.repository;

import com.watchparty.core.entity.AdminAuditLogDocument;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface AdminAuditLogRepository extends MongoRepository<AdminAuditLogDocument, String> {
    List<AdminAuditLogDocument> findByRoomIdOrderByTimestampDesc(String roomId);
}
