package org.forif_backend.web.hackathon.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.forif_backend.domain.hackathon.CompetitionType;

public record CreateManagedTeamRequest(
        @NotBlank String managementLabel,
        @NotNull CompetitionType competitionType
) {
}
