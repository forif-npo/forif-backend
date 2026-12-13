package org.forif_backend.web.hackathon.dto;

import jakarta.validation.constraints.NotNull;

import java.util.List;

public record SetTeamMembersRequest(
        @NotNull List<Long> userIds,
        Long leaderId
) {
}
