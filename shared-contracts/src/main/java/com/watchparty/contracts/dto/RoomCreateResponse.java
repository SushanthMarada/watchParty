package com.watchparty.contracts.dto;

import com.watchparty.contracts.enums.RoomStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.time.Instant;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RoomCreateResponse implements Serializable {
    private static final long serialVersionUID = 1L;

    private String roomId;
    private String contentId;
    private String title;
    private String hostUserId;
    private int maxParticipants;
    private RoomStatus status;
    private Instant createdAt;
}
