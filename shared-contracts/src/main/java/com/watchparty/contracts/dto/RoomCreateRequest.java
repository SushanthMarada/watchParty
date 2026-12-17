package com.watchparty.contracts.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RoomCreateRequest implements Serializable {
    private static final long serialVersionUID = 1L;

    @NotBlank(message = "contentId is required")
    private String contentId;

    @NotBlank(message = "title is required")
    private String title;

    @Builder.Default
    @Positive(message = "maxParticipants must be positive")
    private int maxParticipants = 100;
}
