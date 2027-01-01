package org.forif_backend.application.hackathon;

import org.forif_backend.common.exception.ErrorCode;
import org.forif_backend.domain.hackathon.HackathonEvent;
import org.forif_backend.domain.hackathon.HackathonRepository;
import org.forif_backend.domain.hackathon.HackathonStatus;
import org.forif_backend.domain.hackathon.CompetitionType;
import org.forif_backend.domain.semester.ActiveSemester;
import org.forif_backend.domain.semester.SemesterRepository;
import org.forif_backend.mock.DefaultMockitoTest;
import org.forif_backend.web.hackathon.dto.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.web.multipart.MultipartFile;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

public class HackathonServiceTest extends DefaultMockitoTest {

    @Autowired
    HackathonService hackathonService;

    @Autowired
    HackathonRepository hackathonRepository;

    @Autowired
    SemesterRepository semesterRepository;

    /**
     * 활동 학기 행이 없으면 SemesterService가 시스템 날짜로 학기를 계산하므로,
     * 실행 시점과 무관하게 테스트 데이터와 같은 학기(2026-2)로 고정한다.
     */
    @BeforeEach
    void setActiveSemester() {
        semesterRepository.save(ActiveSemester.create(2026, 2, null));
    }

    @Test
    @DisplayName("운영진(ADMIN) 계정 사용자는 해커톤에 참가 등록할 수 있고 중복 등록은 실패한다")
    @Sql({"/sql/user-test-data.sql"})
    @Sql(statements = {
            "INSERT INTO tb_staff_account (user_id, password, name, role, affiliation, created_at, updated_at) VALUES (1, 'pw', '표준성', 'ADMIN', '운영진', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)"
    })
    void registerParticipantByStaffAccount() {
        Long hackathonId = createDefaultHackathon();

        ParticipantResponse response = registerParticipant(hackathonId, 1L);

        assertThat(response.status().name()).isEqualTo("REGISTERED");
        assertThatThrownBy(() -> registerParticipant(hackathonId, 1L))
                .hasMessage(ErrorCode.HACKATHON_ALREADY_REGISTERED.getMessage());
    }

    @Test
    @DisplayName("이번 학기 멘토는 study_user에 없어도 해커톤에 참가 등록할 수 있다")
    @Sql({"/sql/user-test-data.sql"})
    @Sql(statements = {
            "INSERT INTO tb_study (study_id, act_year, act_semester, study_name, primary_mentor_id, primary_mentor_name, study_status, created_at, updated_at) VALUES (1001, 2026, 2, '웹 스터디', 1, '표준성', 'APPROVED', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)",
            "INSERT INTO tb_mentor_study (mentor_id, study_id, mentor_num) VALUES (1, 1001, 1)"
    })
    void registerParticipantByCurrentSemesterMentorStudy() {
        Long hackathonId = createDefaultHackathon();

        ParticipantResponse response = registerParticipant(hackathonId, 1L);

        assertThat(response.status().name()).isEqualTo("REGISTERED");
    }

    @Test
    @DisplayName("어드민 참가자 목록에서 참가자의 이번 학기 스터디를 함께 조회한다")
    @Sql({"/sql/user-test-data.sql"})
    @Sql(statements = {
            "INSERT INTO tb_study (study_id, act_year, act_semester, study_name, primary_mentor_id, primary_mentor_name, study_status, created_at, updated_at) VALUES (1001, 2026, 2, '웹 스터디', 1, '표준성', 'APPROVED', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)",
            "INSERT INTO tb_mentor_study (mentor_id, study_id, mentor_num) VALUES (1, 1001, 1)"
    })
    void getParticipantsIncludesCurrentSemesterStudies() {
        Long hackathonId = createDefaultHackathon();
        registerParticipant(hackathonId, 1L);

        ParticipantResponse participant = hackathonService.getParticipants(
                hackathonId,
                null,
                false
        ).get(0);

        assertThat(participant.studies()).hasSize(1);
        assertThat(participant.studies().get(0).studyName()).isEqualTo("웹 스터디");
        assertThat(participant.studies().get(0).role().name()).isEqualTo("MENTOR");
    }

    @Test
    @DisplayName("별도 팀 참가 신청에는 희망 팀원 메모가 필요하다")
    @Sql({"/sql/user-test-data.sql"})
    @Sql(statements = {
            "INSERT INTO tb_staff_account (user_id, password, name, role, affiliation, created_at, updated_at) VALUES (1, 'pw', '표준성', 'ADMIN', '운영진', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)"
    })
    void independentTeamRegistrationRequiresPreferredTeammates() {
        Long hackathonId = createDefaultHackathon();

        assertThatThrownBy(() -> hackathonService.registerParticipant(
                hackathonId,
                1L,
                new RegisterParticipantRequest(CompetitionType.HACKATHON, true, "  ")
        )).hasMessage(ErrorCode.INVALID_INPUT.getMessage());

        ParticipantResponse participant = hackathonService.registerParticipant(
                hackathonId,
                1L,
                new RegisterParticipantRequest(CompetitionType.HACKATHON, true, "  김민수, 이서준  ")
        );

        assertThat(participant.independentTeam()).isTrue();
        assertThat(participant.preferredTeammates()).isEqualTo("김민수, 이서준");
    }

    @Test
    @DisplayName("팀 생성자는 리더로 자동 등록되고 한 해커톤에서 두 팀에 들어갈 수 없다")
    @Sql({"/sql/user-test-data.sql"})
    @Sql(statements = {
            "INSERT INTO tb_staff_account (user_id, password, name, role, affiliation, created_at, updated_at) VALUES (1, 'pw', '표준성', 'ADMIN', '운영진', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)"
    })
    void createTeamRegistersLeader() {
        Long hackathonId = createDefaultHackathon();
        registerParticipant(hackathonId, 1L, CompetitionType.IDEATHON);

        TeamResponse team = createTeam(
                hackathonId,
                1L,
                new CreateTeamRequest("팀 A", "주제", "소개", CompetitionType.IDEATHON, 4)
        );

        assertThat(team.competitionType()).isEqualTo(CompetitionType.IDEATHON);
        assertThat(team.members()).hasSize(1);
        assertThat(team.members().get(0).role().name()).isEqualTo("LEADER");
        assertThatThrownBy(() -> createTeam(
                hackathonId,
                1L,
                new CreateTeamRequest("팀 B", "주제", "소개", CompetitionType.HACKATHON, 4)
        )).hasMessage(ErrorCode.HACKATHON_ALREADY_TEAM_MEMBER.getMessage());
    }

    @Test
    @DisplayName("같은 대회에 아이디어톤과 해커톤 팀을 각각 생성할 수 있다")
    @Sql({"/sql/user-test-data.sql"})
    @Sql(statements = {
            "INSERT INTO tb_staff_account (user_id, password, name, role, affiliation, created_at, updated_at) VALUES (1, 'pw', '표준성', 'ADMIN', '운영진', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)",
            "INSERT INTO tb_staff_account (user_id, password, name, role, affiliation, created_at, updated_at) VALUES (2, 'pw', '양병현', 'ADMIN', '운영진', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)"
    })
    void createTeamsWithDifferentCompetitionTypesInSameEvent() {
        Long hackathonId = createDefaultHackathon();
        registerParticipant(hackathonId, 1L, CompetitionType.IDEATHON);
        registerParticipant(hackathonId, 2L);

        TeamResponse ideathonTeam = createTeam(
                hackathonId, 1L, new CreateTeamRequest("아이디어팀", null, null, CompetitionType.IDEATHON, 4));
        TeamResponse hackathonTeam = createTeam(
                hackathonId, 2L, new CreateTeamRequest("개발팀", null, null, CompetitionType.HACKATHON, 4));

        assertThat(ideathonTeam.hackathonId()).isEqualTo(hackathonId);
        assertThat(hackathonTeam.hackathonId()).isEqualTo(hackathonId);
        assertThat(ideathonTeam.competitionType()).isEqualTo(CompetitionType.IDEATHON);
        assertThat(hackathonTeam.competitionType()).isEqualTo(CompetitionType.HACKATHON);
    }

    @Test
    @DisplayName("운영진 팀 생성은 팀원과 팀장을 함께 배정하고 확정 취소 후 재확정할 수 있다")
    @Sql({"/sql/user-test-data.sql"})
    @Sql(statements = {
            "INSERT INTO tb_staff_account (user_id, password, name, role, affiliation, created_at, updated_at) VALUES (1, 'pw', '표준성', 'ADMIN', '운영진', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)",
            "INSERT INTO tb_staff_account (user_id, password, name, role, affiliation, created_at, updated_at) VALUES (2, 'pw', '양병현', 'ADMIN', '운영진', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)"
    })
    void managedTeamCreationAssignsSingleLeaderAndCanBeReconfirmed() {
        Long hackathonId = createDefaultHackathon();
        registerParticipant(hackathonId, 1L);
        registerParticipant(hackathonId, 2L);

        AdminTeamResponse team = hackathonService.createManagedTeam(
                hackathonId,
                new CreateManagedTeamRequest("자율1팀", CompetitionType.HACKATHON, List.of(1L, 2L), 2L)
        );

        assertThat(team.managementLabel()).isEqualTo("자율1팀");
        assertThat(team.members()).hasSize(2);
        assertThat(team.members())
                .filteredOn(member -> member.role().name().equals("LEADER"))
                .extracting(TeamMemberResponse::userId)
                .containsExactly(2L);
        assertThat(hackathonService.getTeamsForParticipant(hackathonId, 1L)).isEmpty();
        assertThatThrownBy(() -> hackathonService.getMyTeam(hackathonId, 1L))
                .hasMessage(ErrorCode.HACKATHON_TEAM_NOT_FOUND.getMessage());

        hackathonService.updateTeamConfirmation(hackathonId, team.hackathonTeamId(), true);
        assertThat(hackathonService.getTeamsForParticipant(hackathonId, 1L)).hasSize(1);
        assertThat(hackathonService.getMyTeam(hackathonId, 2L).leaderId()).isEqualTo(2L);

        hackathonService.updateTeamConfirmation(hackathonId, team.hackathonTeamId(), false);
        assertThat(hackathonService.getTeamsForParticipant(hackathonId, 1L)).isEmpty();
        hackathonService.updateTeamConfirmation(hackathonId, team.hackathonTeamId(), true);
        assertThat(hackathonService.getTeamsForParticipant(hackathonId, 1L)).hasSize(1);
    }

    @Test
    @DisplayName("확정된 팀의 팀장만 대회 시작 후 팀 정보를 수정할 수 있다")
    @Sql({"/sql/user-test-data.sql"})
    @Sql(statements = {
            "INSERT INTO tb_staff_account (user_id, password, name, role, affiliation, created_at, updated_at) VALUES (1, 'pw', '테스트1', 'ADMIN', '운영진', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)",
            "INSERT INTO tb_staff_account (user_id, password, name, role, affiliation, created_at, updated_at) VALUES (2, 'pw', '테스트2', 'ADMIN', '운영진', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)"
    })
    void updateConfirmedTeamDetailsAfterStart() {
        Long hackathonId = createDefaultHackathon();
        registerParticipant(hackathonId, 1L);
        registerParticipant(hackathonId, 2L);
        AdminTeamResponse team = hackathonService.createManagedTeam(hackathonId,
                new CreateManagedTeamRequest("스터디", CompetitionType.HACKATHON, List.of(1L, 2L), 1L));
        hackathonService.updateTeamConfirmation(hackathonId, team.hackathonTeamId(), true);

        LocalDateTime now = LocalDateTime.now(java.time.ZoneId.of("Asia/Seoul"));
        hackathonRepository.findEventById(hackathonId).orElseThrow()
                .update(null, null, null, null, null, now.minusMinutes(1), now.plusHours(1));
        TeamResponse updated = hackathonService.updateTeamDetails(hackathonId, team.hackathonTeamId(), 1L,
                new UpdateTeamDetailsRequest("새 팀명", "새 주제", "새 소개"));
        assertThat(updated.name()).isEqualTo("새 팀명");
        assertThat(updated.topic()).isEqualTo("새 주제");
        assertThat(updated.description()).isEqualTo("새 소개");
        assertThat(updated.status().name()).isEqualTo("CONFIRMED");
        assertThatThrownBy(() -> hackathonService.updateTeamDetails(hackathonId, team.hackathonTeamId(), 2L,
                new UpdateTeamDetailsRequest("다른 팀명", "주제", null)))
                .hasMessage(ErrorCode.HACKATHON_TEAM_LEADER_REQUIRED.getMessage());
    }

    @Test
    @DisplayName("대회 시작 전에는 팀 정보 수정이 불가능하다")
    @Sql({"/sql/user-test-data.sql"})
    @Sql(statements = {
            "INSERT INTO tb_staff_account (user_id, password, name, role, affiliation, created_at, updated_at) VALUES (1, 'pw', '테스트1', 'ADMIN', '운영진', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)"
    })
    void updateTeamDetailsBeforeStartFails() {
        Long hackathonId = createDefaultHackathon();
        registerParticipant(hackathonId, 1L);
        AdminTeamResponse team = hackathonService.createManagedTeam(hackathonId,
                new CreateManagedTeamRequest("스터디", CompetitionType.HACKATHON, List.of(1L), 1L));
        hackathonService.updateTeamConfirmation(hackathonId, team.hackathonTeamId(), true);

        assertThatThrownBy(() -> hackathonService.updateTeamDetails(hackathonId, team.hackathonTeamId(), 1L,
                new UpdateTeamDetailsRequest("팀명", "주제", "소개")))
                .hasMessage(ErrorCode.HACKATHON_INVALID_STATUS.getMessage());
    }

    @Test
    @DisplayName("팀원 이동 후 비게 된 기존 팀은 해산되고 남은 팀장은 유지된다")
    @Sql({"/sql/user-test-data.sql"})
    @Sql(statements = {
            "INSERT INTO tb_staff_account (user_id, password, name, role, affiliation, created_at, updated_at) VALUES (1, 'pw', '표준성', 'ADMIN', '운영진', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)",
            "INSERT INTO tb_staff_account (user_id, password, name, role, affiliation, created_at, updated_at) VALUES (2, 'pw', '양병현', 'ADMIN', '운영진', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)",
            "INSERT INTO tb_staff_account (user_id, password, name, role, affiliation, created_at, updated_at) VALUES (3, 'pw', '김동현', 'ADMIN', '운영진', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)"
    })
    void movingTeamMembersDisbandsAnEmptiedTeam() {
        Long hackathonId = createDefaultHackathon();
        registerParticipant(hackathonId, 1L);
        registerParticipant(hackathonId, 2L);
        registerParticipant(hackathonId, 3L);
        AdminTeamResponse sourceTeam = hackathonService.createManagedTeam(
                hackathonId,
                new CreateManagedTeamRequest("스터디A팀", CompetitionType.HACKATHON, List.of(1L, 2L), 1L)
        );
        AdminTeamResponse targetTeam = hackathonService.createManagedTeam(
                hackathonId,
                new CreateManagedTeamRequest("자율1팀", CompetitionType.HACKATHON, List.of(3L), 3L)
        );

        hackathonService.setManagedTeamMembers(
                hackathonId,
                targetTeam.hackathonTeamId(),
                new SetTeamMembersRequest(List.of(1L, 2L, 3L), 2L)
        );

        assertThat(hackathonService.getAdminTeams(hackathonId))
                .extracting(AdminTeamResponse::hackathonTeamId)
                .containsExactly(targetTeam.hackathonTeamId());
        assertThat(hackathonRepository.findTeamMembers(sourceTeam.hackathonTeamId())).isEmpty();
        List<TeamMemberResponse> targetMembers = hackathonService.getAdminTeams(hackathonId).get(0).members();
        assertThat(targetMembers).hasSize(3);
        assertThat(targetMembers)
                .filteredOn(member -> member.role().name().equals("LEADER"))
                .extracting(TeamMemberResponse::userId)
                .containsExactly(2L);
    }

    @Test
    @DisplayName("해커톤 진행 중에도 팀장은 팀 정보를 수정할 수 있다")
    @Sql({"/sql/user-test-data.sql"})
    @Sql(statements = {
            "INSERT INTO tb_staff_account (user_id, password, name, role, affiliation, created_at, updated_at) VALUES (1, 'pw', '표준성', 'ADMIN', '운영진', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)"
    })
    void participantCannotUpdateManagedTeam() {
        Long hackathonId = createDefaultHackathon();
        registerParticipant(hackathonId, 1L);
        TeamResponse team = createTeam(
                hackathonId,
                1L,
                new CreateTeamRequest("팀 A", "기존 주제", "기존 소개", CompetitionType.HACKATHON, 4)
        );
        hackathonService.changeHackathonStatus(hackathonId, HackathonStatus.IN_PROGRESS);

        assertThatThrownBy(() -> hackathonService.updateTeam(
                hackathonId,
                team.hackathonTeamId(),
                1L,
                new UpdateTeamRequest("팀 B", "새 주제", "새 소개", CompetitionType.HACKATHON, 5)
        )).hasMessage(ErrorCode.HACKATHON_INVALID_STATUS.getMessage());
    }

    @Test
    @DisplayName("심사 단계에서는 팀 정보를 수정할 수 없다")
    @Sql({"/sql/user-test-data.sql"})
    @Sql(statements = {
            "INSERT INTO tb_staff_account (user_id, password, name, role, affiliation, created_at, updated_at) VALUES (1, 'pw', '표준성', 'ADMIN', '운영진', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)"
    })
    void updateTeamDuringJudgingFails() {
        Long hackathonId = createDefaultHackathon();
        registerParticipant(hackathonId, 1L);
        TeamResponse team = createTeam(
                hackathonId,
                1L,
                new CreateTeamRequest("팀 A", null, null, CompetitionType.HACKATHON, 4)
        );
        hackathonService.changeHackathonStatus(hackathonId, HackathonStatus.IN_PROGRESS);
        hackathonService.changeHackathonStatus(hackathonId, HackathonStatus.JUDGING);

        assertThatThrownBy(() -> hackathonService.updateTeam(
                hackathonId,
                team.hackathonTeamId(),
                1L,
                new UpdateTeamRequest("팀 B", null, null, null, 4)
        )).hasMessage(ErrorCode.HACKATHON_INVALID_STATUS.getMessage());
    }

    @Test
    @DisplayName("해커톤 생성 시 회차별 업로드 디렉터리를 준비한다")
    void createHackathonPreparesUploadDirectory() {
        createDefaultHackathon();

        verify(filePort).createDirectory("hackathons/2026-2");
    }

    @Test
    @DisplayName("한 학기에는 하나의 대회 회차만 만들 수 있다")
    void createHackathonRejectsAnotherRoundInTheSameSemester() {
        createDefaultHackathon();
        LocalDateTime now = LocalDateTime.now();

        assertThatThrownBy(() -> hackathonService.createHackathon(new CreateHackathonRequest(
                2026,
                2,
                "FORIF 아이디어톤",
                "설명",
                "장소",
                now.minusDays(2),
                now.plusDays(1),
                now.plusDays(3),
                now.plusDays(4)
        ))).hasMessage(ErrorCode.HACKATHON_ALREADY_EXISTS.getMessage());
    }

    @Test
    @DisplayName("삭제한 해커톤의 회차를 재사용해 같은 학기에 새 회차를 생성할 수 있다")
    void createHackathonAllowsRecreationAfterSoftDeletion() {
        Long deletedHackathonId = createDefaultHackathon();
        hackathonService.deleteHackathon(deletedHackathonId);
        LocalDateTime now = LocalDateTime.now();

        Long recreatedHackathonId = hackathonService.createHackathon(new CreateHackathonRequest(
                2026,
                2,
                "수정된 FORIF 해커톤",
                "설명",
                "장소",
                now.minusDays(2),
                now.plusDays(1),
                now.plusDays(3),
                now.plusDays(4)
        )).hackathonId();

        assertThat(recreatedHackathonId).isNotEqualTo(deletedHackathonId);
        assertThat(hackathonService.getHackathon(recreatedHackathonId).eventRound()).isEqualTo(1);
        assertThatThrownBy(() -> hackathonService.getHackathon(deletedHackathonId))
                .hasMessage(ErrorCode.HACKATHON_NOT_FOUND.getMessage());
    }

    @Test
    @DisplayName("삭제된 해커톤 참가자는 수료 요건의 해커톤 참여자로 집계하지 않는다")
    @Sql({"/sql/user-test-data.sql"})
    @Sql(statements = {
            "INSERT INTO tb_staff_account (user_id, password, name, role, affiliation, created_at, updated_at) VALUES (1, 'pw', '표준성', 'ADMIN', '운영진', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)"
    })
    void deletedHackathonParticipantsAreExcludedFromCertificateEligibility() {
        Long hackathonId = createDefaultHackathon();
        registerParticipant(hackathonId, 1L);

        assertThat(hackathonRepository.findRegisteredUserIdsBySemester(2026, 2)).containsExactly(1L);

        hackathonService.deleteHackathon(hackathonId);

        assertThat(hackathonRepository.findRegisteredUserIdsBySemester(2026, 2)).isEmpty();
    }

    @Test
    @DisplayName("새 대회에는 기존 최대 회차보다 1 큰 회차가 자동으로 부여된다")
    void createHackathonAssignsNextEventRound() {
        LocalDateTime now = LocalDateTime.now();
        hackathonRepository.saveEvent(HackathonEvent.create(
                2025, 2, 1, "기존 해커톤", "설명", "장소",
                now.minusDays(2), now.plusDays(1), now.plusDays(3), now.plusDays(4)
        ));

        Long hackathonId = hackathonService.createHackathon(new CreateHackathonRequest(
                2026,
                2,
                "FORIF 아이디어톤",
                "설명",
                "장소",
                now.minusDays(2),
                now.plusDays(1),
                now.plusDays(3),
                now.plusDays(4)
        )).hackathonId();

        assertThat(hackathonService.getHackathon(hackathonId).eventRound()).isEqualTo(2);
    }

    @Test
    @DisplayName("17회차 이벤트가 있으면 다음 대회에는 18회차가 자동 부여된다")
    void createHackathonAssignsEighteenthRoundAfterSeventeenthEvent() {
        LocalDateTime now = LocalDateTime.now();
        hackathonRepository.saveEvent(HackathonEvent.create(
                2025,
                2,
                17,
                "FORIF 해커톤",
                "설명",
                "장소",
                now.minusDays(2),
                now.plusDays(1),
                now.plusDays(3),
                now.plusDays(4)
        ));
        Long deletedHigherRoundId = hackathonRepository.saveEvent(HackathonEvent.create(
                2026,
                2,
                21,
                "삭제된 임시 해커톤",
                "설명",
                "장소",
                now.minusDays(2),
                now.plusDays(1),
                now.plusDays(3),
                now.plusDays(4)
        )).getId();
        hackathonService.deleteHackathon(deletedHigherRoundId);

        Long hackathonId = hackathonService.createHackathon(new CreateHackathonRequest(
                2026,
                2,
                "FORIF 아이디어톤",
                "설명",
                "장소",
                now.minusDays(2),
                now.plusDays(1),
                now.plusDays(3),
                now.plusDays(4)
        )).hackathonId();

        assertThat(hackathonService.getHackathon(hackathonId).eventRound()).isEqualTo(18);
    }

    @Test
    @DisplayName("해커톤 상태는 정해진 순서로만 전환할 수 있다")
    void changeStatusRequiresNextFlow() {
        Long hackathonId = createDefaultHackathon();

        assertThatThrownBy(() -> hackathonService.changeHackathonStatus(hackathonId, HackathonStatus.JUDGING))
                .hasMessage(ErrorCode.HACKATHON_INVALID_STATUS.getMessage());
        hackathonService.changeHackathonStatus(hackathonId, HackathonStatus.IN_PROGRESS);

        assertThatThrownBy(() -> hackathonService.changeHackathonStatus(hackathonId, HackathonStatus.RECRUITING))
                .hasMessage(ErrorCode.HACKATHON_INVALID_STATUS.getMessage());
    }

    @Test
    @DisplayName("모집 마감 뒤에도 대회 시작 전까지 모집 상태를 유지하며 참가 등록은 막힌다")
    void recruitmentClosesBeforeEventStatusChanges() {
        LocalDateTime now = LocalDateTime.now();
        Long hackathonId = hackathonService.createHackathon(new CreateHackathonRequest(
                2026,
                2,
                "자동 전환 해커톤",
                "설명",
                "장소",
                now.minusDays(2),
                now.minusHours(1),
                now.plusDays(2),
                now.plusDays(3)
        )).hackathonId();

        assertThat(hackathonService.getHackathon(hackathonId).status())
                .isEqualTo(HackathonStatus.RECRUITING);
        assertThatThrownBy(() -> registerParticipant(hackathonId, 1L))
                .hasMessage(ErrorCode.HACKATHON_REGISTRATION_CLOSED.getMessage());
    }

    @Test
    @DisplayName("해커톤 종료 시간이 지나면 자동으로 심사 상태로 전환된다")
    void autoPromoteToJudgingAfterHackathonEnds() {
        LocalDateTime now = LocalDateTime.now();
        Long hackathonId = hackathonService.createHackathon(new CreateHackathonRequest(
                2026,
                2,
                "심사 전환 해커톤",
                "설명",
                "장소",
                now.minusDays(4),
                now.minusDays(3),
                now.minusDays(2),
                now.minusDays(1)
        )).hackathonId();

        assertThat(hackathonService.getHackathon(hackathonId).status())
                .isEqualTo(HackathonStatus.JUDGING);
    }

    @Test
    @DisplayName("팀 목록은 해커톤 참가 등록자만 조회할 수 있다")
    @Sql({"/sql/user-test-data.sql"})
    @Sql(statements = {
            "INSERT INTO tb_staff_account (user_id, password, name, role, affiliation, created_at, updated_at) VALUES (1, 'pw', '표준성', 'ADMIN', '운영진', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)",
            "INSERT INTO tb_staff_account (user_id, password, name, role, affiliation, created_at, updated_at) VALUES (2, 'pw', '양병현', 'ADMIN', '운영진', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)"
    })
    void teamReadRequiresParticipant() {
        Long hackathonId = createDefaultHackathon();
        registerParticipant(hackathonId, 1L);
        createTeam(hackathonId, 1L, new CreateTeamRequest("팀 A", null, null, CompetitionType.HACKATHON, 4));

        assertThat(hackathonService.getTeamsForParticipant(hackathonId, 1L)).hasSize(1);
        assertThatThrownBy(() -> hackathonService.getTeamsForParticipant(hackathonId, 2L))
                .hasMessage(ErrorCode.HACKATHON_PARTICIPANT_REQUIRED.getMessage());
    }

    @Test
    @DisplayName("운영진이 팀을 삭제하면 팀원 배정이 제거된다")
    @Sql({"/sql/user-test-data.sql"})
    @Sql(statements = {
            "INSERT INTO tb_staff_account (user_id, password, name, role, affiliation, created_at, updated_at) VALUES (1, 'pw', '표준성', 'ADMIN', '운영진', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)",
            "INSERT INTO tb_staff_account (user_id, password, name, role, affiliation, created_at, updated_at) VALUES (2, 'pw', '양병현', 'ADMIN', '운영진', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)"
    })
    void adminDeleteTeamRemovesTeamMembers() {
        Long hackathonId = createDefaultHackathon();
        registerParticipant(hackathonId, 1L);
        TeamResponse team = createTeam(hackathonId, 1L, new CreateTeamRequest("팀 A", null, null, CompetitionType.HACKATHON, 4));

        hackathonService.deleteTeamByAdmin(hackathonId, team.hackathonTeamId());

        assertThat(hackathonRepository.findTeamMembers(team.hackathonTeamId())).isEmpty();
        assertThat(hackathonService.getTeamsForParticipant(hackathonId, 1L)).isEmpty();
        assertThat(createTeam(hackathonId, 1L, new CreateTeamRequest("팀 B", null, null, CompetitionType.HACKATHON, 4))
                .members()).hasSize(1);
    }

    @Test
    @DisplayName("제출 수정 시 발표자료를 새로 첨부하지 않으면 기존 파일 경로를 유지한다")
    @Sql({"/sql/user-test-data.sql"})
    @Sql(statements = {
            "INSERT INTO tb_staff_account (user_id, password, name, role, affiliation, created_at, updated_at) VALUES (1, 'pw', '표준성', 'ADMIN', '운영진', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)"
    })
    void updateSubmissionKeepsExistingPresentationFile() {
        when(filePort.uploadFile(any(MultipartFile.class), anyString()))
                .thenReturn("hackathons/2025-2/presentation-v1.pdf");
        Long hackathonId = createDefaultHackathon();
        registerParticipant(hackathonId, 1L);
        TeamResponse team = createTeam(hackathonId, 1L, new CreateTeamRequest("팀 A", null, null, CompetitionType.HACKATHON, 4));
        hackathonService.changeHackathonStatus(hackathonId, HackathonStatus.IN_PROGRESS);
        SubmissionRequest createRequest = new SubmissionRequest(
                "프로젝트",
                "요약",
                "설명",
                "https://github.com/forif/example",
                null,
                null,
                List.of("React")
        );
        MockMultipartFile presentation = new MockMultipartFile(
                "presentation",
                "presentation.pdf",
                "application/pdf",
                "pdf".getBytes()
        );
        hackathonService.createSubmission(hackathonId, team.hackathonTeamId(), 1L, createRequest, presentation);

        SubmissionResponse updated = hackathonService.updateSubmission(
                hackathonId,
                team.hackathonTeamId(),
                1L,
                new SubmissionRequest(
                        "프로젝트 수정",
                        "요약 수정",
                        "설명 수정",
                        "https://github.com/forif/example-updated",
                        null,
                        null,
                        List.of("React")
                ),
                null
        );

        assertThat(updated.presentationFile()).isEqualTo("http://mock-file-url.com/hackathons/2025-2/presentation-v1.pdf");
    }

    @Test
    @DisplayName("제출 수정 시 발표자료를 새로 첨부하면 새 파일 경로로 교체한다")
    @Sql({"/sql/user-test-data.sql"})
    @Sql(statements = {
            "INSERT INTO tb_staff_account (user_id, password, name, role, affiliation, created_at, updated_at) VALUES (1, 'pw', '표준성', 'ADMIN', '운영진', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)"
    })
    void updateSubmissionReplacesPresentationFile() {
        when(filePort.uploadFile(any(MultipartFile.class), anyString()))
                .thenReturn("hackathons/2025-2/presentation-v1.pdf", "hackathons/2025-2/presentation-v2.pdf");
        Long hackathonId = createDefaultHackathon();
        registerParticipant(hackathonId, 1L);
        TeamResponse team = createTeam(hackathonId, 1L, new CreateTeamRequest("팀 A", null, null, CompetitionType.HACKATHON, 4));
        hackathonService.changeHackathonStatus(hackathonId, HackathonStatus.IN_PROGRESS);
        SubmissionRequest request = new SubmissionRequest(
                "프로젝트",
                "요약",
                "설명",
                "https://github.com/forif/example",
                null,
                null,
                List.of("React")
        );
        MockMultipartFile firstPresentation = new MockMultipartFile(
                "presentation",
                "presentation-v1.pdf",
                "application/pdf",
                "pdf-v1".getBytes()
        );
        MockMultipartFile secondPresentation = new MockMultipartFile(
                "presentation",
                "presentation-v2.pdf",
                "application/pdf",
                "pdf-v2".getBytes()
        );
        hackathonService.createSubmission(hackathonId, team.hackathonTeamId(), 1L, request, firstPresentation);

        SubmissionResponse updated = hackathonService.updateSubmission(
                hackathonId,
                team.hackathonTeamId(),
                1L,
                request,
                secondPresentation
        );

        assertThat(updated.presentationFile()).isEqualTo("http://mock-file-url.com/hackathons/2025-2/presentation-v2.pdf");
    }

    @Test
    @DisplayName("50자를 초과한 해커톤 기술 태그는 저장할 수 없다")
    @Sql({"/sql/user-test-data.sql"})
    @Sql(statements = {
            "INSERT INTO tb_staff_account (user_id, password, name, role, affiliation, created_at, updated_at) VALUES (1, 'pw', '표준성', 'ADMIN', '운영진', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)"
    })
    void createSubmissionRejectsTooLongTechStack() {
        Long hackathonId = createDefaultHackathon();
        registerParticipant(hackathonId, 1L);
        TeamResponse team = createTeam(hackathonId, 1L, new CreateTeamRequest("팀 A", null, null, CompetitionType.HACKATHON, 4));
        hackathonService.changeHackathonStatus(hackathonId, HackathonStatus.IN_PROGRESS);

        SubmissionRequest request = new SubmissionRequest(
                "프로젝트",
                "요약",
                "설명",
                "https://github.com/forif/example",
                null,
                null,
                List.of("a".repeat(51))
        );

        assertThatThrownBy(() -> hackathonService.createSubmission(
                hackathonId,
                team.hackathonTeamId(),
                1L,
                request,
                null
        )).hasMessage(ErrorCode.HACKATHON_INVALID_TECH_STACK.getMessage());
    }

    @Test
    @DisplayName("기술 스택은 대소문자와 공백을 정규화하고 자유 입력을 저장한다")
    @Sql({"/sql/user-test-data.sql"})
    @Sql(statements = {
            "INSERT INTO tb_staff_account (user_id, password, name, role, affiliation, created_at, updated_at) VALUES (1, 'pw', '표준성', 'ADMIN', '운영진', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)"
    })
    void createSubmissionNormalizesKnownTechStacksAndAllowsCustomTechStack() {
        Long hackathonId = createDefaultHackathon();
        registerParticipant(hackathonId, 1L);
        TeamResponse team = createTeam(hackathonId, 1L,
                new CreateTeamRequest("팀 A", null, null, CompetitionType.HACKATHON, 4));
        hackathonService.changeHackathonStatus(hackathonId, HackathonStatus.IN_PROGRESS);

        SubmissionResponse response = hackathonService.createSubmission(
                hackathonId,
                team.hackathonTeamId(),
                1L,
                new SubmissionRequest(
                        "프로젝트",
                        "요약",
                        null,
                        null,
                        null,
                        null,
                        List.of(" react ", "REACT", "FastAPI")
                ),
                null
        );

        assertThat(response.techStacks()).containsExactly("React", "FastAPI");
    }

    @Test
    @DisplayName("공백 기술 스택은 무시하고 제출 결과물을 저장한다")
    @Sql({"/sql/user-test-data.sql"})
    @Sql(statements = {
            "INSERT INTO tb_staff_account (user_id, password, name, role, affiliation, created_at, updated_at) VALUES (1, 'pw', '표준성', 'ADMIN', '운영진', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)"
    })
    void createSubmissionIgnoresBlankTechStacks() {
        Long hackathonId = createDefaultHackathon();
        registerParticipant(hackathonId, 1L);
        TeamResponse team = createTeam(hackathonId, 1L,
                new CreateTeamRequest("팀 A", null, null, CompetitionType.HACKATHON, 4));
        hackathonService.changeHackathonStatus(hackathonId, HackathonStatus.IN_PROGRESS);

        SubmissionResponse response = hackathonService.createSubmission(
                hackathonId,
                team.hackathonTeamId(),
                1L,
                new SubmissionRequest("프로젝트", "요약", null, null, null, null, List.of(" ", "\t")),
                null
        );

        assertThat(response.techStacks()).isEmpty();
    }

    @Test
    @DisplayName("해커톤 기술 스택은 최대 4개까지만 저장할 수 있다")
    @Sql({"/sql/user-test-data.sql"})
    @Sql(statements = {
            "INSERT INTO tb_staff_account (user_id, password, name, role, affiliation, created_at, updated_at) VALUES (1, 'pw', '표준성', 'ADMIN', '운영진', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)"
    })
    void createSubmissionRejectsTooManyTechStacks() {
        Long hackathonId = createDefaultHackathon();
        registerParticipant(hackathonId, 1L);
        TeamResponse team = createTeam(hackathonId, 1L, new CreateTeamRequest("팀 A", null, null, CompetitionType.HACKATHON, 4));
        hackathonService.changeHackathonStatus(hackathonId, HackathonStatus.IN_PROGRESS);

        SubmissionRequest request = new SubmissionRequest(
                "프로젝트",
                "요약",
                "설명",
                "https://github.com/forif/example",
                null,
                null,
                List.of("React", "Next.js", "TypeScript", "PostgreSQL", "Supabase")
        );

        assertThatThrownBy(() -> hackathonService.createSubmission(
                hackathonId,
                team.hackathonTeamId(),
                1L,
                request,
                null
        )).hasMessage(ErrorCode.HACKATHON_INVALID_TECH_STACK.getMessage());
    }

    @Test
    @DisplayName("아카이브 제출작은 주요 수상 결과물 순서로 먼저 조회된다")
    @Sql({"/sql/user-test-data.sql"})
    @Sql(statements = {
            "INSERT INTO tb_staff_account (user_id, password, name, role, affiliation, created_at, updated_at) VALUES (1, 'pw', '표준성', 'ADMIN', '운영진', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)",
            "INSERT INTO tb_staff_account (user_id, password, name, role, affiliation, created_at, updated_at) VALUES (2, 'pw', '양병현', 'ADMIN', '운영진', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)",
            "INSERT INTO tb_staff_account (user_id, password, name, role, affiliation, created_at, updated_at) VALUES (3, 'pw', '김동현', 'ADMIN', '운영진', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)",
            "INSERT INTO tb_staff_account (user_id, password, name, role, affiliation, created_at, updated_at) VALUES (4, 'pw', '송준우', 'ADMIN', '운영진', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)",
            "INSERT INTO tb_staff_account (user_id, password, name, role, affiliation, created_at, updated_at) VALUES (5, 'pw', '이서준', 'ADMIN', '운영진', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)"
    })
    void getArchiveSubmissionsPrioritizesMajorAwards() {
        Long hackathonId = createDefaultHackathon();
        for (long userId = 1; userId <= 5; userId++) {
            registerParticipant(
                    hackathonId,
                    userId,
                    userId == 4 ? CompetitionType.IDEATHON : CompetitionType.HACKATHON
            );
        }
        TeamResponse normalTeam = createTeam(hackathonId, 1L, new CreateTeamRequest("코드 조립단", null, null, CompetitionType.HACKATHON, 4));
        TeamResponse excellenceTeam = createTeam(hackathonId, 2L, new CreateTeamRequest("우수상 팀", null, null, CompetitionType.HACKATHON, 4));
        TeamResponse grandPrizeTeam = createTeam(hackathonId, 3L, new CreateTeamRequest("대상 팀", null, null, CompetitionType.HACKATHON, 4));
        TeamResponse ideathonTeam = createTeam(hackathonId, 4L, new CreateTeamRequest("아이디어톤 팀", null, null, CompetitionType.IDEATHON, 4));
        TeamResponse topExcellenceTeam = createTeam(hackathonId, 5L, new CreateTeamRequest("최우수상 팀", null, null, CompetitionType.HACKATHON, 4));

        hackathonService.changeHackathonStatus(hackathonId, HackathonStatus.IN_PROGRESS);
        createSubmission(hackathonId, normalTeam, 1L, "일반 프로젝트");
        createSubmission(hackathonId, excellenceTeam, 2L, "우수상 프로젝트");
        createSubmission(hackathonId, grandPrizeTeam, 3L, "대상 프로젝트");
        createSubmission(hackathonId, ideathonTeam, 4L, "아이디어톤 프로젝트");
        createSubmission(hackathonId, topExcellenceTeam, 5L, "최우수상 프로젝트");

        hackathonService.createAward(hackathonId, new AwardRequest(excellenceTeam.hackathonTeamId(), "우수상", 3));
        hackathonService.createAward(hackathonId, new AwardRequest(grandPrizeTeam.hackathonTeamId(), "대상", 1));
        hackathonService.createAward(hackathonId, new AwardRequest(ideathonTeam.hackathonTeamId(), "아이디어톤 특별상", null));
        hackathonService.createAward(hackathonId, new AwardRequest(topExcellenceTeam.hackathonTeamId(), "최우수상", 2));
        hackathonService.changeHackathonStatus(hackathonId, HackathonStatus.JUDGING);
        hackathonService.changeHackathonStatus(hackathonId, HackathonStatus.ENDED);

        List<String> projectNames = hackathonService.getArchiveSubmissions(hackathonId, null, null).stream()
                .map(SubmissionResponse::projectName)
                .toList();

        assertThat(projectNames).containsExactly(
                "대상 프로젝트",
                "최우수상 프로젝트",
                "우수상 프로젝트",
                "아이디어톤 프로젝트",
                "일반 프로젝트"
        );

        assertThat(hackathonService.getArchiveSubmissions(hackathonId, "팀 1", null))
                .extracting(SubmissionResponse::projectName)
                .containsExactly("일반 프로젝트");
        assertThat(hackathonService.getArchiveSubmissions(hackathonId, "조립단", null)).isEmpty();
    }

    @Test
    @DisplayName("해커톤 기수와 학기는 정확한 형식으로만 검색한다")
    void getHackathonsSearchesEventRoundAndSemesterExactly() {
        LocalDateTime now = LocalDateTime.now();
        Long firstRound = hackathonRepository.saveEvent(HackathonEvent.create(
                2025, 2, 1, "봄 해커톤", "설명", "캠퍼스",
                now.minusDays(2), now.plusDays(1), now.plusDays(3), now.plusDays(4)
        )).getId();
        Long secondRound = hackathonRepository.saveEvent(HackathonEvent.create(
                2026, 1, 2, "여름 해커톤", "설명", "캠퍼스",
                now.minusDays(2), now.plusDays(1), now.plusDays(3), now.plusDays(4)
        )).getId();
        Long thirdRound = hackathonService.createHackathon(new CreateHackathonRequest(
                2026, 2, "가을 해커톤", "설명", "운동장",
                now.minusDays(2), now.plusDays(1), now.plusDays(3), now.plusDays(4)
        )).hackathonId();
        hackathonRepository.saveEvent(HackathonEvent.create(
                2027, 1, 10, "겨울 해커톤", "설명", "강의실",
                now.minusDays(2), now.plusDays(1), now.plusDays(3), now.plusDays(4)
        ));
        assertThat(searchHackathonIds("1")).containsExactly(firstRound);
        assertThat(searchHackathonIds("2")).containsExactly(secondRound);
        assertThat(searchHackathonIds("3기")).containsExactly(thirdRound);
        assertThat(searchHackathonIds("2025-2")).containsExactly(firstRound);
        assertThat(searchHackathonIds("2025")).isEmpty();
    }

    @Test
    @DisplayName("참가자는 본인 팀을 평가할 수 없고 다른 팀은 1~5점 객관식으로 평가한다")
    @Sql({"/sql/user-test-data.sql"})
    @Sql(statements = {
            // 운영진이 아니라 해당 학기 수강생으로 참가 자격을 얻는다.
            // 운영진(ADMIN) 계정이 있으면 평가자 유형이 ADMIN이 되어
            // 본인 팀 평가 금지 규칙을 검증할 수 없다.
            "INSERT INTO tb_study (study_id, act_year, act_semester, study_name, primary_mentor_id, primary_mentor_name, study_status, created_at, updated_at) VALUES (2001, 2026, 2, '평가 테스트 스터디', 1, '표준성', 'APPROVED', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)",
            "INSERT INTO tb_study_user (study_id, user_id) VALUES (2001, 2)",
            "INSERT INTO tb_study_user (study_id, user_id) VALUES (2001, 3)"
    })
    void participantEvaluationRules() {
        Long hackathonId = createDefaultHackathon();
        registerParticipant(hackathonId, 2L);
        registerParticipant(hackathonId, 3L);

        TeamResponse teamA = createTeam(hackathonId, 2L, new CreateTeamRequest("팀 A", null, null, CompetitionType.HACKATHON, 4));
        TeamResponse teamB = createTeam(hackathonId, 3L, new CreateTeamRequest("팀 B", null, null, CompetitionType.HACKATHON, 4));

        hackathonService.changeHackathonStatus(hackathonId, HackathonStatus.IN_PROGRESS);
        SubmissionRequest submissionRequest = new SubmissionRequest(
                "프로젝트",
                "요약",
                "설명",
                "https://github.com/forif/example",
                null,
                null,
                List.of("React")
        );
        hackathonService.createSubmission(hackathonId, teamA.hackathonTeamId(), 2L, submissionRequest, null);
        hackathonService.createSubmission(hackathonId, teamB.hackathonTeamId(), 3L, submissionRequest, null);

        hackathonService.createCriterion(hackathonId,
                new CriterionRequest(CompetitionType.HACKATHON, "창의성", null, 5, BigDecimal.ONE, 1));
        hackathonService.createCriterion(hackathonId,
                new CriterionRequest(CompetitionType.HACKATHON, "완성도", null, 5, BigDecimal.ONE, 2));
        List<CriterionResponse> criteria = hackathonService.getCriteria(hackathonId);
        EvaluationRequest evaluationRequest = new EvaluationRequest(List.of(
                new EvaluationRequest.Score(criteria.get(0).criterionId(), 5),
                new EvaluationRequest.Score(criteria.get(1).criterionId(), 4)
        ));

        hackathonService.changeHackathonStatus(hackathonId, HackathonStatus.JUDGING);

        assertThatThrownBy(() -> hackathonService.createEvaluation(
                hackathonId, teamA.hackathonTeamId(), 2L, evaluationRequest
        )).hasMessage(ErrorCode.HACKATHON_SELF_EVALUATION_NOT_ALLOWED.getMessage());

        EvaluationResponse evaluation = hackathonService.createEvaluation(
                hackathonId, teamB.hackathonTeamId(), 2L, evaluationRequest
        );

        assertThat(evaluation.totalScore()).isEqualByComparingTo(BigDecimal.valueOf(9));
        assertThat(evaluation.scores()).hasSize(2);
    }

    @Test
    @DisplayName("같은 대회 안에서도 팀 유형에 맞는 심사 기준만 적용한다")
    @Sql({"/sql/user-test-data.sql"})
    @Sql(statements = {
            "INSERT INTO tb_staff_account (user_id, password, name, role, affiliation, created_at, updated_at) VALUES (1, 'pw', '표준성', 'ADMIN', '운영진', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)",
            "INSERT INTO tb_staff_account (user_id, password, name, role, affiliation, created_at, updated_at) VALUES (2, 'pw', '참가자', 'ADMIN', '운영진', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)"
    })
    void evaluationsUseCriteriaForTheTargetTeamCompetitionType() {
        Long hackathonId = createDefaultHackathon();
        registerParticipant(hackathonId, 1L);
        registerParticipant(hackathonId, 2L, CompetitionType.IDEATHON);

        TeamResponse hackathonTeam = createTeam(
                hackathonId, 1L, new CreateTeamRequest("해커톤 팀", null, null, CompetitionType.HACKATHON, 4));
        TeamResponse ideathonTeam = createTeam(
                hackathonId, 2L, new CreateTeamRequest("아이디어톤 팀", null, null, CompetitionType.IDEATHON, 4));

        hackathonService.changeHackathonStatus(hackathonId, HackathonStatus.IN_PROGRESS);
        createSubmission(hackathonId, hackathonTeam, 1L, "해커톤 결과물");
        createSubmission(hackathonId, ideathonTeam, 2L, "아이디어톤 결과물");

        CriterionResponse hackathonCriterion = hackathonService.createCriterion(hackathonId,
                new CriterionRequest(CompetitionType.HACKATHON, "실현 가능성", null, 10, BigDecimal.ONE, 1));
        CriterionResponse ideathonCriterion = hackathonService.createCriterion(hackathonId,
                new CriterionRequest(CompetitionType.IDEATHON, "실현 가능성", null, 10, BigDecimal.valueOf(2), 1));
        assertThat(hackathonService.getCriteria(hackathonId, CompetitionType.HACKATHON))
                .extracting(CriterionResponse::criterionId).containsExactly(hackathonCriterion.criterionId());
        assertThat(hackathonService.getCriteria(hackathonId, CompetitionType.IDEATHON))
                .extracting(CriterionResponse::criterionId).containsExactly(ideathonCriterion.criterionId());

        hackathonService.changeHackathonStatus(hackathonId, HackathonStatus.JUDGING);

        EvaluationResponse hackathonEvaluation = hackathonService.createEvaluation(
                hackathonId, hackathonTeam.hackathonTeamId(), 1L,
                new EvaluationRequest(List.of(new EvaluationRequest.Score(hackathonCriterion.criterionId(), 8))));
        assertThat(hackathonEvaluation.totalScore()).isEqualByComparingTo(BigDecimal.valueOf(8));

        assertThatThrownBy(() -> hackathonService.createEvaluation(
                hackathonId, ideathonTeam.hackathonTeamId(), 1L,
                new EvaluationRequest(List.of(new EvaluationRequest.Score(hackathonCriterion.criterionId(), 8)))))
                .hasMessage(ErrorCode.HACKATHON_INVALID_EVALUATION_SCORE.getMessage());

        EvaluationResponse ideathonEvaluation = hackathonService.createEvaluation(
                hackathonId, ideathonTeam.hackathonTeamId(), 1L,
                new EvaluationRequest(List.of(new EvaluationRequest.Score(ideathonCriterion.criterionId(), 8))));
        assertThat(ideathonEvaluation.totalScore()).isEqualByComparingTo(BigDecimal.valueOf(16));

        assertThatThrownBy(() -> hackathonService.updateCriterion(hackathonId, hackathonCriterion.criterionId(),
                new CriterionRequest(CompetitionType.HACKATHON, "실현 가능성", null, 7, BigDecimal.ONE, 1)))
                .hasMessage(ErrorCode.HACKATHON_EVALUATION_CRITERION_MAX_SCORE_LOCKED.getMessage());
        assertThat(hackathonService.updateCriterion(hackathonId, hackathonCriterion.criterionId(),
                new CriterionRequest(CompetitionType.HACKATHON, "실현 가능성", null, 8, BigDecimal.ONE, 1)).maxScore())
                .isEqualTo(8);

        hackathonService.createAward(hackathonId, new AwardRequest(hackathonTeam.hackathonTeamId(), "대상", 1));
        assertThatThrownBy(() -> hackathonService.createAward(hackathonId,
                new AwardRequest(hackathonTeam.hackathonTeamId(), "대상", 2)))
                .hasMessage(ErrorCode.HACKATHON_AWARD_ALREADY_EXISTS.getMessage());
        AwardResponse ideathonAward = hackathonService.createAward(hackathonId,
                new AwardRequest(ideathonTeam.hackathonTeamId(), "대상", 1));
        assertThat(hackathonService.updateAward(hackathonId, ideathonAward.awardId(),
                new AwardRequest(ideathonTeam.hackathonTeamId(), "대상", 2)).awardRank()).isEqualTo(2);
    }

    @Test
    @DisplayName("같은 대회 유형의 평가 기준명과 표시 순서 중복은 구체적인 오류로 막는다")
    void rejectsDuplicateCriterionNameAndOrderPerCompetitionType() {
        Long hackathonId = createDefaultHackathon();
        CriterionResponse creativity = hackathonService.createCriterion(hackathonId,
                new CriterionRequest(CompetitionType.HACKATHON, "창의성", null, 10, BigDecimal.ONE, 1));
        CriterionResponse completeness = hackathonService.createCriterion(hackathonId,
                new CriterionRequest(CompetitionType.HACKATHON, "완성도", null, 10, BigDecimal.ONE, 2));

        assertThatThrownBy(() -> hackathonService.createCriterion(hackathonId,
                new CriterionRequest(CompetitionType.HACKATHON, "창의성", null, 10, BigDecimal.ONE, 3)))
                .hasMessage(ErrorCode.HACKATHON_EVALUATION_CRITERION_NAME_DUPLICATED.getMessage());
        assertThatThrownBy(() -> hackathonService.createCriterion(hackathonId,
                new CriterionRequest(CompetitionType.HACKATHON, "발표", null, 10, BigDecimal.ONE, 1)))
                .hasMessage(ErrorCode.HACKATHON_EVALUATION_CRITERION_ORDER_DUPLICATED.getMessage());
        assertThatThrownBy(() -> hackathonService.updateCriterion(hackathonId, completeness.criterionId(),
                new CriterionRequest(CompetitionType.HACKATHON, "창의성", null, 10, BigDecimal.ONE, 2)))
                .hasMessage(ErrorCode.HACKATHON_EVALUATION_CRITERION_NAME_DUPLICATED.getMessage());

        hackathonService.updateCriterion(hackathonId, creativity.criterionId(),
                new CriterionRequest(CompetitionType.HACKATHON, "창의성", "설명 추가", 10, BigDecimal.ONE, 1));
        hackathonService.createCriterion(hackathonId,
                new CriterionRequest(CompetitionType.IDEATHON, "창의성", null, 10, BigDecimal.ONE, 1));
        assertThat(hackathonService.getCriteria(hackathonId)).hasSize(3);
    }

    private ParticipantResponse registerParticipant(Long hackathonId, Long userId) {
        return registerParticipant(hackathonId, userId, CompetitionType.HACKATHON);
    }

    private ParticipantResponse registerParticipant(
            Long hackathonId,
            Long userId,
            CompetitionType competitionType
    ) {
        return hackathonService.registerParticipant(
                hackathonId,
                userId,
                new RegisterParticipantRequest(competitionType, false, null)
        );
    }

    private TeamResponse createTeam(Long hackathonId, Long userId, CreateTeamRequest request) {
        AdminTeamResponse team = hackathonService.createManagedTeam(
                hackathonId,
                new CreateManagedTeamRequest(
                        request.name(),
                        request.competitionType(),
                        List.of(userId),
                        userId
                )
        );
        hackathonService.updateTeamConfirmation(hackathonId, team.hackathonTeamId(), true);
        return hackathonService.getMyTeam(hackathonId, userId);
    }

    private SubmissionResponse createSubmission(Long hackathonId, TeamResponse team, Long userId, String projectName) {
        return hackathonService.createSubmission(
                hackathonId,
                team.hackathonTeamId(),
                userId,
                new SubmissionRequest(
                        projectName,
                        "요약",
                        "설명",
                        "https://github.com/forif/example",
                        null,
                        null,
                        List.of("React")
                ),
                null
        );
    }

    private Long createDefaultHackathon() {
        LocalDateTime now = LocalDateTime.now();
        return hackathonService.createHackathon(new CreateHackathonRequest(
                2026,
                2,
                "FORIF 해커톤",
                "설명",
                "장소",
                now.minusDays(2),
                now.plusDays(1),
                now.plusDays(3),
                now.plusDays(4)
        )).hackathonId();
    }

    private List<Long> searchHackathonIds(String search) {
        return hackathonService.getHackathons(null, null, null, search, null, 0, 20)
                .content()
                .stream()
                .map(HackathonResponse::hackathonId)
                .toList();
    }
}
