package com.watchparty.core.domain;

import com.watchparty.contracts.enums.ReactionType;
import com.watchparty.contracts.models.SingleReaction;
import org.springframework.stereotype.Component;

import java.util.*;

@Component
public class ReactionBatchProcessor {

    /**
     * Aggregates individual reaction emissions into batched count objects.
     */
    public List<SingleReaction> aggregate(List<ReactionType> reactions) {
        if (reactions == null || reactions.isEmpty()) {
            return Collections.emptyList();
        }

        Map<ReactionType, Integer> counts = new EnumMap<>(ReactionType.class);
        for (ReactionType r : reactions) {
            if (r != null) {
                counts.put(r, counts.getOrDefault(r, 0) + 1);
            }
        }

        List<SingleReaction> result = new ArrayList<>();
        counts.forEach((emoji, count) -> result.add(new SingleReaction(emoji, count)));
        return result;
    }
}
