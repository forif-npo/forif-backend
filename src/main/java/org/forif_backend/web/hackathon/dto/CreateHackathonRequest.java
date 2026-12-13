package org.forif_backend.web.hackathon.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.time.LocalDateTime;

public record CreateHackathonRequest(
        @NotNull Integer heldYear,
        @NotNull Integer heldSemester,
        @NotBlank String title,
        String description,
        String location,
        @NotNull LocalDateTime recruitStartsAt,
        @NotNull LocalDateTime recruitEndsAt,
        @NotNull LocalDateTime startsAt,
        @NotNull LocalDateTime endsAt
) {
}
