package org.forif_backend.web.hackathon.dto;

import jakarta.validation.constraints.NotBlank;

public record UpdateManagedTeamRequest(@NotBlank String managementLabel) {
}
