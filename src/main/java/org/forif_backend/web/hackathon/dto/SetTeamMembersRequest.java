package org.forif_backend.web.hackathon.dto;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

import java.util.List;

public record SetTeamMembersRequest(
        @NotEmpty List<@NotNull Long> userIds,
        @NotNull Long leaderId
) {
}
