package org.forif_backend.web.hackathon.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record UpdateTeamDetailsRequest(
        @NotBlank @Size(max = 100) String name,
        @NotBlank @Size(max = 200) String topic,
        String description
) {
}
