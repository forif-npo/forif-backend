package org.forif_backend.web.hackathon.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record UpdateManagedTeamRequest(@NotBlank @Size(max = 100) String managementLabel) {
}
