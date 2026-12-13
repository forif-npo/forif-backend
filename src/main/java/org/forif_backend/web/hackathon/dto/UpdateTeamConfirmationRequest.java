package org.forif_backend.web.hackathon.dto;

import jakarta.validation.constraints.NotNull;

public record UpdateTeamConfirmationRequest(@NotNull Boolean confirmed) {
}
