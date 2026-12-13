package org.forif_backend.web.hackathon.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.forif_backend.domain.hackathon.CompetitionType;

import java.util.List;

public record CreateManagedTeamRequest(
        @NotBlank @Size(max = 100) String managementLabel,
        @NotNull CompetitionType competitionType,
        @NotEmpty List<@NotNull Long> userIds,
        @NotNull Long leaderId
) {
}
