package com.watchparty.contracts.events;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.UUID;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonInclude(JsonInclude.Include.NON_NULL)
public class EventEnvelope<T> implements Serializable {
    private static final long serialVersionUID = 1L;

    private String type;
    private String roomId;
    private String senderId;
    private String deviceId;
    @Builder.Default
    private long timestamp = System.currentTimeMillis();
    @Builder.Default
    private String correlationId = UUID.randomUUID().toString();
    private T payload;

    public static <T> EventEnvelope<T> of(String type, String roomId, String senderId, String deviceId, T payload) {
        return EventEnvelope.<T>builder()
                .type(type)
                .roomId(roomId)
                .senderId(senderId)
                .deviceId(deviceId)
                .timestamp(System.currentTimeMillis())
                .correlationId(UUID.randomUUID().toString())
                .payload(payload)
                .build();
    }
}
