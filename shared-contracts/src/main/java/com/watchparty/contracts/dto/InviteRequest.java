package com.watchparty.contracts.dto;

import jakarta.validation.constraints.NotEmpty;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class InviteRequest implements Serializable {
    private static final long serialVersionUID = 1L;

    @NotEmpty(message = "phoneNumbers cannot be empty")
    private List<String> phoneNumbers;
}
