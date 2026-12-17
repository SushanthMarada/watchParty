package com.watchparty.contracts.models;

import com.watchparty.contracts.enums.ReactionType;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class SingleReaction implements Serializable {
    private static final long serialVersionUID = 1L;

    private ReactionType emoji;
    private int count;
}
