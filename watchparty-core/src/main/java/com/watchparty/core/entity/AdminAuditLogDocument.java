package com.watchparty.core.entity;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;
import java.util.Map;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = "admin_audit_logs")
public class AdminAuditLogDocument {

    @Id
    private String id;

    @Indexed
    private String eventType;

    @Indexed
    private String roomId;

    private String actorId;
    private Map<String, Object> details;

    @Indexed
    private Instant timestamp;
}
