package org.forif_backend.web.hackathon.dto;

import org.forif_backend.domain.hackathon.HackathonTeam;
import org.forif_backend.domain.hackathon.CompetitionType;
import org.forif_backend.domain.hackathon.TeamStatus;

import java.util.List;

public record AdminTeamResponse(
        Long hackathonTeamId,
        Long hackathonId,
        String managementLabel,
        String name,
        CompetitionType competitionType,
        Long leaderId,
        String leaderName,
        Integer maxMembers,
        long memberCount,
        TeamStatus status,
        List<TeamMemberResponse> members
) {
    public static AdminTeamResponse of(HackathonTeam team, long memberCount, List<TeamMemberResponse> members) {
        return new AdminTeamResponse(
                team.getId(), team.getHackathon().getId(), team.getManagementLabel(), team.getName(),
                team.getCompetitionType(),
                team.getLeader() == null ? null : team.getLeader().getId(),
                team.getLeader() == null ? null : team.getLeader().getUserName(),
                team.getMaxMembers(), memberCount, team.getStatus(), members
        );
    }
}
