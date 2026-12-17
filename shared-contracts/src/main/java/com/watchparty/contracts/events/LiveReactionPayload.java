package com.watchparty.contracts.events;

import com.watchparty.contracts.models.SingleReaction;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class LiveReactionPayload implements Serializable {
    private static final long serialVersionUID = 1L;

    private String senderId;
    @Builder.Default
    private List<SingleReaction> reactions = new ArrayList<>();
    private long timestamp;
}
