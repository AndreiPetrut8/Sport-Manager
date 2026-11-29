package com.teammanager.core.dto;

import com.teammanager.contracts.domain.SportCode;
import com.teammanager.contracts.domain.TacticVisibility;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.Map;

public final class TacticDtos {

    private TacticDtos() {
    }

    public record TacticRequest(
            @NotBlank @Size(max = 120) String name,
            @NotBlank
            @Pattern(regexp = "^\\d{1,2}(-\\d{1,2}){1,4}$", message = "Formația trebuie să fie de forma 4-3-3")
            String formation,
            @Size(max = 4000) String description,
            Map<String, Object> instructions,
            @NotNull TacticVisibility visibility
    ) {
    }

    public record TacticResponse(Long id, Long teamId, String teamName, SportCode sportCode, String name,
                                 String formation, String description, Map<String, Object> instructions,
                                 TacticVisibility visibility, String createdByName, boolean ownedByMe,
                                 Instant createdAt, Instant updatedAt) {
    }
}
