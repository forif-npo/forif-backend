package org.forif_backend.web.hackathon.dto;

import jakarta.validation.constraints.NotNull;
import org.forif_backend.domain.hackathon.CompetitionType;

public record RegisterParticipantRequest(
        @NotNull CompetitionType competitionType,
        @NotNull Boolean independentTeam,
        String preferredTeammates
) {
}
