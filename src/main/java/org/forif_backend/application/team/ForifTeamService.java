package org.forif_backend.application.team;

import lombok.RequiredArgsConstructor;
import org.forif_backend.common.exception.ErrorCode;
import org.forif_backend.common.exception.ForifException;
import org.forif_backend.application.semester.SemesterService;
import org.forif_backend.application.semester.dto.SemesterInfo;
import org.forif_backend.application.staff.StaffAccountService;
import org.forif_backend.application.user.UserService;
import org.forif_backend.domain.team.ForifTeam;
import org.forif_backend.domain.team.ForifTeamRepository;
import org.forif_backend.domain.user.User;
import org.forif_backend.domain.user.UserRepository;
import org.forif_backend.web.team.dto.ForifTeamResponse;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Objects;

@Service
@RequiredArgsConstructor
public class ForifTeamService {

    private final ForifTeamRepository forifTeamRepository;
    private final UserRepository userRepository;
    private final SemesterService semesterService;
    private final UserService userService;
    private final StaffAccountService staffAccountService;
    private final ClubDepartmentService clubDepartmentService;

    @Transactional(readOnly = true)
    public List<ForifTeamResponse> getAllMembers() {
        return forifTeamRepository.findAll().stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<ForifTeamResponse> getMembersByYearAndSemester(int actYear, int actSemester) {
        return forifTeamRepository.findByYearAndSemester(actYear, actSemester).stream()
                .map(this::toResponse)
                .toList();
    }

    /**
     * 운영진 명단에 추가 (회장단 전용 — 권한 검증은 호출부에서 수행).
     * 학기를 지정하지 않으면 현재 활동 학기에 추가한다.
     */
    @Transactional
    public ForifTeamResponse addMember(Long requesterId, Long userId, Integer actYear, Integer actSemester,
                                       String clubDepartment, String userTitle) {
        return addMemberInternal(requesterId, userId, actYear, actSemester, clubDepartment, userTitle,
                semesterService.getActive());
    }

    /** 확정된 모집의 합격자를 등록한다. */
    @Transactional
    public ForifTeamResponse addFinalizedRecruitmentMember(Long requesterId, Long userId, int actYear,
                                                             int actSemester, String clubDepartment) {
        staffAccountService.requirePresidentTeam(requesterId);
        return addMemberInternal(requesterId, userId, actYear, actSemester, clubDepartment, "팀원",
                semesterService.getActive());
    }

    private ForifTeamResponse addMemberInternal(Long requesterId, Long userId, Integer actYear,
                                                 Integer actSemester, String clubDepartment, String userTitle,
                                                 SemesterInfo active) {
        User user = userRepository.findUserById(userId)
                .orElseThrow(() -> new ForifException(ErrorCode.USER_NOT_FOUND));

        int year = actYear != null ? actYear : active.actYear();
        int semester = actSemester != null ? actSemester : active.actSemester();

        validateLeadershipChange(requesterId, year, semester, userId, null, userTitle, null, clubDepartment);
        if (forifTeamRepository.existsByActYearAndActSemesterAndUserId(year, semester, userId)) {
            throw new ForifException(ErrorCode.FORIF_TEAM_MEMBER_ALREADY_EXISTS);
        }

        ForifTeam forifTeam = ForifTeam.create(user, year, semester, clubDepartment);
        if (clubDepartment != null && !clubDepartment.isBlank()) {
            forifTeam.assignClubDepartment(clubDepartmentService.getOrCreate(clubDepartment));
        }
        if (userTitle != null && !userTitle.isBlank()) {
            forifTeam.update(userTitle, null, null, null, null);
        }
        return toResponse(forifTeamRepository.save(forifTeam));
    }

    @Transactional
    public ForifTeamResponse updateMember(Long requesterId, Long id, String userTitle, String clubDepartment,
                                          String introTag, String selfIntro, Integer graduateYear) {
        ForifTeam forifTeam = forifTeamRepository.findById(id)
                .orElseThrow(() -> new ForifException(ErrorCode.FORIF_TEAM_MEMBER_NOT_FOUND));

        if (staffAccountService.isPresidentTeam(requesterId)) {
            validateLeadershipChange(requesterId, forifTeam.getActYear(), forifTeam.getActSemester(),
                    forifTeam.getUser().getId(), forifTeam.getUserTitle(), userTitle,
                    forifTeam.getClubDepartment(), clubDepartment);
            forifTeam.update(userTitle, clubDepartment, introTag, selfIntro, graduateYear);
            if (clubDepartment != null) {
                forifTeam.assignClubDepartment(clubDepartment.isBlank()
                        ? null : clubDepartmentService.getOrCreate(clubDepartment));
            }
        } else {
            validateOwner(requesterId, forifTeam);
            validateSelfUpdateFields(forifTeam, userTitle, clubDepartment);
            forifTeam.update(null, null, introTag, selfIntro, graduateYear);
        }

        return toResponse(forifTeam);
    }

    @Transactional
    public ForifTeamResponse updateMemberProfileImage(Long requesterId, Long id, MultipartFile profileImage) {
        ForifTeam forifTeam = forifTeamRepository.findById(id)
                .orElseThrow(() -> new ForifException(ErrorCode.FORIF_TEAM_MEMBER_NOT_FOUND));

        if (!staffAccountService.isPresidentTeam(requesterId)) {
            validateOwner(requesterId, forifTeam);
        }

        userService.updateUserProfileImage(forifTeam.getUser().getId(), profileImage);
        return toResponse(forifTeam);
    }

    @Transactional
    public void deleteMember(Long requesterId, Long id) {
        ForifTeam member = forifTeamRepository.findById(id)
                .orElseThrow(() -> new ForifException(ErrorCode.FORIF_TEAM_MEMBER_NOT_FOUND));
        if (isLeadershipTitle(member.getUserTitle())) {
            staffAccountService.requireIncumbentPresident(requesterId);
        }
        forifTeamRepository.deleteById(id);
    }

    private void validateLeadershipChange(Long requesterId, int year, int semester, Long userId,
                                          String previousTitle, String requestedTitle,
                                          String previousDepartment, String requestedDepartment) {
        String targetTitle = requestedTitle != null ? requestedTitle : previousTitle;
        String targetDepartment = requestedDepartment != null ? requestedDepartment : previousDepartment;
        boolean titleChanged = requestedTitle != null && !Objects.equals(previousTitle, requestedTitle);

        if (titleChanged && (isLeadershipTitle(previousTitle) || isLeadershipTitle(requestedTitle))) {
            staffAccountService.requireIncumbentPresident(requesterId);
            if (isLeadershipTitle(requestedTitle)) {
                if (!staffAccountService.isAdminAccount(userId)) {
                    throw new ForifException(ErrorCode.STAFF_NOT_FOUND);
                }
                boolean duplicate = forifTeamRepository.findByYearAndSemester(year, semester).stream()
                        .anyMatch(member -> requestedTitle.equals(member.getUserTitle())
                                && !userId.equals(member.getUser().getId()));
                if (duplicate) throw new ForifException(ErrorCode.FORIF_TEAM_LEADERSHIP_ALREADY_EXISTS);
            }
        }

        boolean teamLeaderAssignmentChanged = "팀장".equals(targetTitle)
                && (titleChanged || !Objects.equals(
                        ClubDepartmentService.normalizeName(previousDepartment),
                        ClubDepartmentService.normalizeName(targetDepartment)));
        String normalizedDepartment = ClubDepartmentService.normalizeName(targetDepartment);
        if (teamLeaderAssignmentChanged && normalizedDepartment != null && !normalizedDepartment.isBlank()) {
            boolean duplicate = forifTeamRepository.findByYearAndSemester(year, semester).stream()
                    .anyMatch(member -> "팀장".equals(member.getUserTitle())
                            && !userId.equals(member.getUser().getId())
                            && normalizedDepartment.equals(
                                    ClubDepartmentService.normalizeName(member.getClubDepartment())));
            if (duplicate) throw new ForifException(ErrorCode.FORIF_TEAM_DEPARTMENT_LEADER_ALREADY_EXISTS);
        }
    }

    private boolean isLeadershipTitle(String title) {
        return "회장".equals(title) || "부회장".equals(title);
    }

    private void validateOwner(Long requesterId, ForifTeam forifTeam) {
        if (!forifTeam.getUser().getId().equals(requesterId)) {
            throw new ForifException(ErrorCode.INSUFFICIENT_PERMISSION);
        }
    }

    private void validateSelfUpdateFields(ForifTeam forifTeam, String userTitle, String clubDepartment) {
        if ((userTitle != null && !Objects.equals(userTitle, forifTeam.getUserTitle()))
                || (clubDepartment != null && !Objects.equals(
                        ClubDepartmentService.normalizeName(clubDepartment),
                        ClubDepartmentService.normalizeName(forifTeam.getClubDepartment())))) {
            throw new ForifException(ErrorCode.INSUFFICIENT_PERMISSION);
        }
    }

    private ForifTeamResponse toResponse(ForifTeam forifTeam) {
        return ForifTeamResponse.from(
                forifTeam,
                userService.getProfileImageUrl(forifTeam.getUser().getImgUrl())
        );
    }
}
