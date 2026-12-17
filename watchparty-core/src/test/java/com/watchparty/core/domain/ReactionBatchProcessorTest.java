package com.watchparty.core.domain;

import com.watchparty.contracts.enums.ReactionType;
import com.watchparty.contracts.models.SingleReaction;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ReactionBatchProcessorTest {

    private ReactionBatchProcessor processor;

    @BeforeEach
    void setUp() {
        processor = new ReactionBatchProcessor();
    }

    @Test
    @DisplayName("Should aggregate multiple emoji occurrences into counts")
    void testAggregateReactions() {
        List<ReactionType> incoming = List.of(
                ReactionType.FIRE,
                ReactionType.FIRE,
                ReactionType.HEART,
                ReactionType.FIRE,
                ReactionType.LAUGH,
                ReactionType.HEART
        );

        List<SingleReaction> aggregated = processor.aggregate(incoming);

        assertThat(aggregated).hasSize(3);
        assertThat(aggregated).anySatisfy(r -> {
            if (r.getEmoji() == ReactionType.FIRE) assertThat(r.getCount()).isEqualTo(3);
        });
        assertThat(aggregated).anySatisfy(r -> {
            if (r.getEmoji() == ReactionType.HEART) assertThat(r.getCount()).isEqualTo(2);
        });
        assertThat(aggregated).anySatisfy(r -> {
            if (r.getEmoji() == ReactionType.LAUGH) assertThat(r.getCount()).isEqualTo(1);
        });
    }

    @Test
    @DisplayName("Should return empty list when no reactions provided")
    void testAggregateReactions_Empty() {
        assertThat(processor.aggregate(List.of())).isEmpty();
        assertThat(processor.aggregate(null)).isEmpty();
    }
}
