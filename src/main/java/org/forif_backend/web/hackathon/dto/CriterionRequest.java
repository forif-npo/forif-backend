package org.forif_backend.web.hackathon.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.forif_backend.domain.hackathon.CompetitionType;

import java.math.BigDecimal;

public record CriterionRequest(
        @NotNull CompetitionType competitionType,
        @NotBlank String name,
        String description,
        Integer maxScore,
        BigDecimal weight,
        @NotNull Integer displayOrder
) {
}
