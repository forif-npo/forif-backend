package org.forif_backend.application.user;

import org.springframework.transaction.annotation.Transactional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.forif_backend.application.auth.RefreshTokenService;
import org.forif_backend.application.dues.DuesService;
import org.forif_backend.application.department.DepartmentService;
import org.forif_backend.application.file.port.out.FilePort;
import org.forif_backend.application.user.dto.*;
import org.forif_backend.common.auth.JwtProvider;
import org.forif_backend.application.semester.SemesterService;
import org.forif_backend.application.semester.dto.SemesterInfo;
import org.forif_backend.common.exception.ErrorCode;
import org.forif_backend.common.exception.ForifException;
import org.forif_backend.common.dto.response.CursorPageResponse;
import org.forif_backend.common.type.SortCriteria;
import org.forif_backend.domain.staff.StaffAccountRepository;
import org.forif_backend.domain.staff.StaffRole;
import org.forif_backend.domain.study.*;
import org.forif_backend.domain.user.GoogleOAuthClient;
import org.forif_backend.domain.user.User;
import org.forif_backend.domain.user.UserRepository;
import org.forif_backend.common.util.DateUtils;
import org.forif_backend.common.util.PhoneNumberUtils;
import org.forif_backend.domain.user.*;
import org.forif_backend.domain.department.Department;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.forif_backend.application.file.FileViewUrls;
import org.forif_backend.application.file.TransactionalFileCleanup;

@Service
@RequiredArgsConstructor
@Slf4j
public class UserService {

    private static final String FILE_CLEANUP_CONTEXT = "프로필 이미지";
    private static final String PROFILE_IMAGE_DIRECTORY = "users/profiles";
    private static final long MAX_PROFILE_IMAGE_SIZE = 50 * 1024 * 1024;
    private static final Set<String> PROFILE_IMAGE_CONTENT_TYPES = Set.of(
            MediaType.IMAGE_JPEG_VALUE,
            MediaType.IMAGE_PNG_VALUE,
            "image/jpg"
    );

    private final SemesterService semesterService;
    private final UserRepository userRepository;
    private final UserApplyRepository userApplyRepository;
    private final StudyRepository studyRepository;
    private final StudyUserRepository studyUserRepository;
    private final DuesService duesService;
    private final StaffAccountRepository staffAccountRepository;
    private final JwtProvider jwtProvider;
    private final GoogleOAuthClient googleOAuthClient;
    private final RefreshTokenService refreshTokenService;
    private final FilePort filePort;
    private final DepartmentService departmentService;

    /**
     * 부원 회원가입
     */
    @Transactional
    public UserSignUpResult userSignUp(UserSignUpCommand command) {
        // 1. 한양대 이메일 도메인 검증
        if (!command.email().endsWith("@hanyang.ac.kr")) {
            throw new ForifException(ErrorCode.INVALID_EMAIL_DOMAIN);
        }

        // 2. 중복 확인
        if (userRepository.existsById(command.studentId())) {
            throw new ForifException(ErrorCode.STUDENT_ID_ALREADY_EXISTS);
        }
        if (userRepository.existsByEmail(command.email())) {
            throw new ForifException(ErrorCode.EMAIL_ALREADY_EXISTS);
        }

        // 3. 사용자 생성
        Department department = departmentService.getRequired(
                command.departmentId(), command.legacyDepartmentName());
        User user = User.createUser(
                command.studentId(),
                command.userName(),
                command.email(),
                PhoneNumberUtils.normalizePhoneNumber(command.phoneNum()),
                department.getDepartmentName()
        );
        user.updateDepartment(department);

        User savedUser = userRepository.save(user);

        // 4. JWT 토큰 생성
        String role = "USER";
        String userId = savedUser.getId().toString();
        String accessToken = jwtProvider.generateAccessToken(userId, role);
        String refreshToken = jwtProvider.generateRefreshToken(userId, role);

        // 5. Refresh Token을 Redis에 저장
        refreshTokenService.saveRefreshToken(userId, role, refreshToken);

        return new UserSignUpResult(
                accessToken,
                refreshToken,
                role
        );
    }


    /**
     * 부원 로그인
     */
    public UserSignInResult userSignIn(UserSignInCommand command) {
        // 1. 한양대 이메일 도메인 검증
        if (!command.email().endsWith("@hanyang.ac.kr")) {
            throw new ForifException(ErrorCode.INVALID_EMAIL_DOMAIN);
        }


        // 2. 기존 사용자 조회
        User user = userRepository.findByEmail(command.email())
                .orElseThrow(() -> new ForifException(ErrorCode.USER_NOT_FOUND));

        // 3. JWT 토큰 생성
        String role = "USER";
        String userId = user.getId().toString();
        String accessToken = jwtProvider.generateAccessToken(userId, role);
        String refreshToken = jwtProvider.generateRefreshToken(userId, role);

        // 4. Refresh Token을 Redis에 저장
        refreshTokenService.saveRefreshToken(userId, role, refreshToken);


        return new UserSignInResult(
                accessToken,
                refreshToken,
                role
        );
    }


    /**
     * Google OAuth Access Token으로 사용자 이메일 조회
     */
    public String getEmailFromGoogleToken(String token) {
        return googleOAuthClient.getEmailFromToken(token);
    }

    /**
     * Refresh Token으로 새로운 Access Token 발급 (토큰 로테이션 적용)
     */
    public RefreshTokenResult refreshAccessToken(RefreshTokenCommand command) {
        // Refresh Token 로테이션 (기존 토큰 무효화 + DB에서 현재 role 조회 + 새 토큰 발급)
        RefreshTokenService.TokenPair tokenPair = refreshTokenService.rotateRefreshToken(command.refreshToken());

        return new RefreshTokenResult(tokenPair.accessToken(), tokenPair.refreshToken());
    }

    /**
     * 멘티 스터디 신청서 목록 조회
     */
    @Transactional(readOnly = true)
    public GetStudyApplicationsResult getStudyApplications(Long userId) {
        List<UserApply> userApplies = userApplyRepository.findAllUserApplyByUserId(userId);

        // 모든 스터디 ID를 수집하여 배치 조회
        List<Integer> studyIds = userApplies.stream()
                .flatMap(ua -> {
                    List<Integer> ids = new ArrayList<>();
                    ids.add(ua.getPrimaryStudy());
                    if (ua.getSecondaryStudy() != null) {
                        ids.add(ua.getSecondaryStudy());
                    }
                    return ids.stream();
                })
                .distinct()
                .toList();

        Map<Integer, Study> studyMap = studyRepository.findStudiesByIdsWithTags(studyIds);

        List<StudyApplicationDto> applications = userApplies.stream()
                .map(userApply -> {
                    Study primaryStudy = studyMap.get(userApply.getPrimaryStudy());
                    ApplicationDetailDto primaryApplication = createApplicationDetailDto(
                            "PRIMARY", primaryStudy, userApply.getPrimaryStatus(), userApply.getPrimaryIntro()
                    );

                    ApplicationDetailDto secondaryApplication = null;
                    if (userApply.getSecondaryStudy() != null) {
                        Study secondaryStudy = studyMap.get(userApply.getSecondaryStudy());
                        secondaryApplication = createApplicationDetailDto(
                                "SECONDARY", secondaryStudy, userApply.getSecondaryStatus(), userApply.getSecondaryIntro()
                        );
                    }

                    return new StudyApplicationDto(
                            userApply.getId(),
                            userApply.getApplyYear(),
                            userApply.getApplySemester(),
                            userApply.getCreatedAt().toLocalDate(),
                            userApply.getApplier().getDepartment(),
                            userApply.getPayStatus(),
                            primaryApplication,
                            secondaryApplication
                    );
                })
                .collect(Collectors.toList());

        return new GetStudyApplicationsResult(applications);
    }

    /**
     * 멘토 스터디 개설 신청서 목록 조회
     */
    @Transactional(readOnly = true)
    public GetStudyCreationApplicationsResult getStudyCreationApplications(Long userId) {
        List<Study> studies = studyRepository.findAllStudiesByMentorId(userId);

        List<StudyCreationApplicationDto> applications = studies.stream()
                .map(study -> {
                    boolean isPrimaryMentor = study.getPrimaryMentor() != null &&
                            study.getPrimaryMentor().getId().equals(userId);
                    String role = isPrimaryMentor ? "PRIMARY_MENTOR" : "SECONDARY_MENTOR";

                    // 멘토 연관은 지연 로딩이라 비정규화 컬럼을 쓴다
                    String partnerMentorName = isPrimaryMentor
                            ? study.getSecondaryMentorName()
                            : study.getPrimaryMentorName();

                    List<String> tags = study.getTags().stream()
                            .map(StudyTag::getName)
                            .collect(Collectors.toList());

                    return new StudyCreationApplicationDto(
                            study.getId(),
                            study.getStudyName(),
                            tags,
                            study.getOneLiner(),
                            study.getExplanation(),
                            study.getStartTime(),
                            study.getEndTime(),
                            study.getWeekDay(),
                            study.getLocation(),
                            study.getDifficulty() != null ? study.getDifficulty().getLevel() : null,
                            study.getActYear(),
                            study.getActSemester(),
                            role,
                            partnerMentorName,
                            study.getCreatedAt(),
                            study.getStudyStatus().getValue(),
                            study.getRejectReason()
                    );
                })
                .collect(Collectors.toList());

        return new GetStudyCreationApplicationsResult(applications);
    }

    private ApplicationDetailDto createApplicationDetailDto(String priority, Study study, UserApplyStatus status, String intro) {
        if (study == null) {
            return null;
        }

        StudyInfoDto studyInfo = new StudyInfoDto(
                study.getId(),
                study.getStudyName(),
                study.getPrimaryMentorName(),
                study.getSecondaryMentorName(),
                study.getTags().stream()
                        .map(StudyTag::getName)
                        .collect(Collectors.toList()),
                study.getOneLiner(),
                study.getWeekDay(),
                study.getStartTime(),
                study.getEndTime(),
                study.getLocation(),
                study.getDifficulty() != null ? study.getDifficulty().getLevel() : null,
                study.getImgUrl(),
                resolveThumbnailImage(study),
                study.isAutonomousStudy()
        );

        Integer statusValue = status != null ? status.ordinal() : null;

        return new ApplicationDetailDto(priority, studyInfo, statusValue, intro);
    }

    private String resolveThumbnailImage(Study study) {
        return FileViewUrls.resolveViewUrl(filePort, study.getThumbnailImage());
    }

    /**
     * 인증서 조회
     */
    @Transactional(readOnly = true)
    public GetCertificateResult getCertificate(Long userId, Integer studyId) {
        // 1. StudyUser 조회
        StudyUser studyUser = studyUserRepository.findByUserIdAndStudyId(userId, studyId)
                .orElseThrow(() -> new ForifException(ErrorCode.CERTIFICATE_NOT_ISSUED));

        // 2. certificate_status 확인 (0: 미발급, 1: 발급)
        if (studyUser.getCertificateStatus() == null || studyUser.getCertificateStatus() == 0) {
            throw new ForifException(ErrorCode.CERTIFICATE_NOT_ISSUED);
        }

        // 3. 수료증 파일 object key 확인
        String certificateObjectKey = studyUser.getCertificateObjectKey();
        if (certificateObjectKey == null || certificateObjectKey.isBlank()) {
            throw new ForifException(ErrorCode.CERTIFICATE_NOT_ISSUED);
        }

        // 과거 발급분은 Presigned URL 자체가 저장되어 있을 수 있어 그대로 반환한다.
        if (certificateObjectKey.startsWith("http://") || certificateObjectKey.startsWith("https://")) {
            return new GetCertificateResult(certificateObjectKey);
        }

        return new GetCertificateResult(
                filePort.generatePresignedViewUrl(certificateObjectKey).presignedUrl()
        );
    }

    /**
     * 현재 로그인한 사용자 정보 조회
     */
    @Transactional
    public User getUserInfo(Long userId) {
        return userRepository.findById(userId)
                .orElseThrow(() -> new ForifException(ErrorCode.USER_NOT_FOUND));
    }

    @Transactional
    public User updateUserProfile(
            Long userId,
            Long departmentId,
            String legacyDepartmentName,
            MultipartFile profileImage
    ) {
        User user = getUserInfo(userId);
        user.updateDepartment(departmentService.getRequired(departmentId, legacyDepartmentName));
        user.updateProfile(null, uploadProfileImage(user, profileImage));
        return user;
    }

    public User updateUserProfile(Long userId, Long departmentId, MultipartFile profileImage) {
        return updateUserProfile(userId, departmentId, null, profileImage);
    }

    public User updateUserProfile(Long userId, String legacyDepartmentName, MultipartFile profileImage) {
        return updateUserProfile(userId, null, legacyDepartmentName, profileImage);
    }

    /** 운영진 관리 등 다른 경로에서도 같은 부원 프로필 사진을 갱신한다. */
    @Transactional
    public User updateUserProfileImage(Long userId, MultipartFile profileImage) {
        User user = getUserInfo(userId);
        user.updateProfile(null, uploadProfileImage(user, profileImage));
        return user;
    }

    @Transactional
    public User updateUserPhoneNum(Long userId, String phoneNum) {
        User user = getUserInfo(userId);
        user.updatePhoneNum(PhoneNumberUtils.normalizePhoneNumber(phoneNum));
        return user;
    }

    /** 어드민이 부원의 변경 가능한 기본 정보만 수정한다. 학번과 이름은 수정 대상이 아니다. */
    @Transactional
    public void updateMemberInfo(Long userId, Long departmentId, String legacyDepartmentName, String phoneNum) {
        User user = getUserInfo(userId);
        user.updateDepartment(departmentService.getRequired(departmentId, legacyDepartmentName));
        user.updatePhoneNum(PhoneNumberUtils.normalizePhoneNumber(phoneNum));
    }

    public void updateMemberInfo(Long userId, Long departmentId, String phoneNum) {
        updateMemberInfo(userId, departmentId, null, phoneNum);
    }

    public void updateMemberInfo(Long userId, String legacyDepartmentName, String phoneNum) {
        updateMemberInfo(userId, null, legacyDepartmentName, phoneNum);
    }

    public String getProfileImageUrl(String imgUrl) {
        return FileViewUrls.resolveViewUrl(filePort, imgUrl);
    }

    private void validateProfileImage(MultipartFile file) {
        if (file.getSize() > MAX_PROFILE_IMAGE_SIZE
                || !PROFILE_IMAGE_CONTENT_TYPES.contains(file.getContentType())) {
            throw new ForifException(ErrorCode.INVALID_FILE_ATTACHMENT);
        }
    }

    private String uploadProfileImage(User user, MultipartFile profileImage) {
        if (profileImage == null || profileImage.isEmpty()) {
            return null;
        }

        validateProfileImage(profileImage);
        String profileImageObjectKey = filePort.uploadFile(profileImage, PROFILE_IMAGE_DIRECTORY);
        registerProfileImageCleanup(user.getImgUrl(), profileImageObjectKey);
        return profileImageObjectKey;
    }

    private void registerProfileImageCleanup(String previousObjectKey, String uploadedObjectKey) {
        boolean registered = TransactionalFileCleanup.replaceAfterCompletion(
                filePort, singletonKey(previousObjectKey), singletonKey(uploadedObjectKey), FILE_CLEANUP_CONTEXT);

        if (!registered) {
            deleteProfileImageQuietly(uploadedObjectKey);
            throw new IllegalStateException("프로필 이미지 변경 트랜잭션이 활성화되지 않았습니다.");
        }
    }

    private void deleteProfileImageQuietly(String objectKey) {
        TransactionalFileCleanup.deleteQuietly(filePort, singletonKey(objectKey), FILE_CLEANUP_CONTEXT);
    }

    private static List<String> singletonKey(String objectKey) {
        return objectKey == null ? List.of() : List.of(objectKey);
    }

    /**
     * 전체 부원 목록 조회 (커서 기반 페이지네이션)
     */
    @Transactional(readOnly = true)
    public CursorPageResponse<MemberInfo> getAllMembers(Long cursor, Integer page, int size, String search, List<SortCriteria> sorting) {
        long totalElements = userRepository.countUsers(search);
        SemesterInfo active = semesterService.getActive();
        int currentYear = active.actYear();
        int currentSemester = active.actSemester();

        CursorPageResponse<User> users = CursorPageResponse.paginate(
                page, size, totalElements,
                () -> userRepository.searchUsersWithOffset(page, size, search, sorting),
                () -> userRepository.searchUsersWithCursor(cursor, size, search),
                user -> user.getId().intValue());

        return users.withContent(buildMemberInfos(users.content(), currentYear, currentSemester));
    }

    /**
     * 학기별 부원 목록 조회 (커서/오프셋 페이지네이션)
     */
    @Transactional(readOnly = true)
    public CursorPageResponse<MemberInfo> getAllMembers(int year, int semester, Long cursor, Integer page, int size, String search, List<SortCriteria> sorting) {
        return getAllMembers(year, semester, cursor, page, size, search, sorting, false);
    }

    /** 학기별 부원 목록을 신규 부원만 보기 조건과 함께 조회한다. */
    @Transactional(readOnly = true)
    public CursorPageResponse<MemberInfo> getAllMembers(int year, int semester, Long cursor, Integer page, int size,
                                                         String search, List<SortCriteria> sorting, boolean newMemberOnly) {
        long totalElements = newMemberOnly
                ? userRepository.countNewUsersByYearSemester(year, semester, search)
                : userRepository.countUsersByYearSemester(year, semester, search);

        CursorPageResponse<User> users = CursorPageResponse.paginate(
                page, size, totalElements,
                () -> newMemberOnly
                        ? userRepository.searchNewUsersByYearSemesterWithOffset(year, semester, page, size, search, sorting)
                        : userRepository.searchUsersByYearSemesterWithOffset(year, semester, page, size, search, sorting),
                () -> newMemberOnly
                        ? userRepository.searchNewUsersByYearSemester(year, semester, cursor, size, search)
                        : userRepository.searchUsersByYearSemester(year, semester, cursor, size, search),
                user -> user.getId().intValue());

        return users.withContent(buildMemberInfos(users.content(), year, semester));
    }

    /** 다운로드 시점의 활동 학기를 기준으로 재등록원 전체를 조회한다. */
    @Transactional(readOnly = true)
    public ReturningMemberRoster getReturningMemberRoster() {
        SemesterInfo active = semesterService.getActive();
        int previousYear = active.actSemester() == 1 ? active.actYear() - 1 : active.actYear();
        int previousSemester = active.actSemester() == 1 ? 2 : 1;
        List<ReturningMemberRoster.Member> members = userRepository.findReturningMembers(
                        active.actYear(), active.actSemester(), previousYear, previousSemester)
                .stream().map(ReturningMemberRoster.Member::from).toList();
        return new ReturningMemberRoster(active.actYear(), active.actSemester(), members);
    }

    /** 현재 활동 학기 부원 명단에서 제외하고, 합격 결과는 유지한다. */
    @Transactional
    public void deleteCurrentSemesterMember(Long userId) {
        SemesterInfo active = semesterService.getActive();
        duesService.withdrawCurrentSemesterRegistrations(List.of(userId));

        log.info("현재 학기 부원 등록 철회: userId={}, {}년 {}학기",
                userId, active.actYear(), active.actSemester());
    }

    /** 현재 학기 전체 신청자 목록 조회. 대기중 신청자도 포함한다. */
    @Transactional(readOnly = true)
    public CursorPageResponse<MemberInfo> getApplicants(int year, int semester, Long cursor, int size, String search) {
        long totalElements = userRepository.countApplicantsByYearSemester(year, semester, search);
        List<User> users = userRepository.searchApplicantsByYearSemester(year, semester, cursor, size, search);
        boolean hasNext = users.size() > size;
        List<User> content = hasNext ? users.subList(0, size) : users;
        List<MemberInfo> responses = buildMemberInfos(content, year, semester, true);
        Long nextCursor = hasNext ? content.get(content.size() - 1).getId() : null;
        return CursorPageResponse.ofCursor(responses, nextCursor != null ? nextCursor.intValue() : null, hasNext, totalElements);
    }

    /** 현재 학기 심사가 완료된 신청자 목록 조회. 대기중 신청자는 제외한다. */
    @Transactional(readOnly = true)
    public CursorPageResponse<MemberInfo> getResolvedApplicants(int year, int semester, Long cursor, int size, String search) {
        long totalElements = userRepository.countResolvedApplicantsByYearSemester(year, semester, search);
        List<User> users = userRepository.searchResolvedApplicantsByYearSemester(year, semester, cursor, size, search);
        return toCursorMemberPage(users, totalElements, size, year, semester, true);
    }

    /** 현재 학기 정규스터디 합격자 목록 조회. 자율부원 합격자는 별도 목록으로 분리한다. */
    @Transactional(readOnly = true)
    public CursorPageResponse<MemberInfo> getRegularStudyAcceptedApplicants(
            int year, int semester, Long cursor, int size, String search
    ) {
        long totalElements = userRepository.countRegularStudyAcceptedApplicantsByYearSemester(year, semester, search);
        List<User> users = userRepository.searchRegularStudyAcceptedApplicantsByYearSemester(year, semester, cursor, size, search);
        return toCursorMemberPage(users, totalElements, size, year, semester, true);
    }

    /** 현재 학기 자율부원 합격자 목록 조회. */
    @Transactional(readOnly = true)
    public CursorPageResponse<MemberInfo> getAutonomousStudyAcceptedApplicants(
            int year, int semester, Long cursor, int size, String search
    ) {
        long totalElements = userRepository.countAutonomousStudyAcceptedApplicantsByYearSemester(year, semester, search);
        List<User> users = userRepository.searchAutonomousStudyAcceptedApplicantsByYearSemester(
                year, semester, cursor, size, search);
        return toCursorMemberPage(users, totalElements, size, year, semester, true);
    }

    /** 현재 학기에 지원한 모든 순위가 불합격 처리된 신청자 목록 조회. 대기중 신청자는 제외한다. */
    @Transactional(readOnly = true)
    public CursorPageResponse<MemberInfo> getRejectedApplicants(
            int year, int semester, Long cursor, int size, String search
    ) {
        long totalElements = userRepository.countRejectedApplicantsByYearSemester(year, semester, search);
        List<User> users = userRepository.searchRejectedApplicantsByYearSemester(year, semester, cursor, size, search);
        return toCursorMemberPage(users, totalElements, size, year, semester);
    }

    /** 문자 발송 수신자용 전체 부원 조회. 검색은 이름 또는 학번으로만 수행한다. */
    @Transactional(readOnly = true)
    public CursorPageResponse<MemberInfo> getNotificationMembers(Long cursor, int size, String search) {
        SemesterInfo active = semesterService.getActive();
        long totalElements = userRepository.countNotificationUsers(search);
        List<User> users = userRepository.searchNotificationUsersWithCursor(cursor, size, search);
        return toCursorMemberPage(users, totalElements, size, active.actYear(), active.actSemester());
    }

    /** 문자 발송 수신자용 학기 부원 조회. 검색은 이름 또는 학번으로만 수행한다. */
    @Transactional(readOnly = true)
    public CursorPageResponse<MemberInfo> getNotificationMembers(
            int year, int semester, Long cursor, int size, String search
    ) {
        long totalElements = userRepository.countNotificationUsersByYearSemester(year, semester, search);
        List<User> users = userRepository.searchNotificationUsersByYearSemester(year, semester, cursor, size, search);
        return toCursorMemberPage(users, totalElements, size, year, semester);
    }

    /** 회비 미납 상태인 현재 학기 합격자 조회. */
    @Transactional(readOnly = true)
    public CursorPageResponse<MemberInfo> getAcceptedUsersMissingDues(
            int year, int semester, Long cursor, int size, String search
    ) {
        long totalElements = userRepository.countAcceptedUsersMissingDuesByYearSemester(year, semester, search);
        List<User> users = userRepository.searchAcceptedUsersMissingDuesByYearSemester(year, semester, cursor, size, search);
        return toCursorMemberPage(users, totalElements, size, year, semester, true);
    }

    /** 구글폼을 미제출한 현재 학기 합격자 조회. */
    @Transactional(readOnly = true)
    public CursorPageResponse<MemberInfo> getAcceptedUsersMissingGoogleForm(
            int year, int semester, Long cursor, int size, String search
    ) {
        long totalElements = userRepository.countAcceptedUsersMissingGoogleFormByYearSemester(year, semester, search);
        List<User> users = userRepository.searchAcceptedUsersMissingGoogleFormByYearSemester(year, semester, cursor, size, search);
        return toCursorMemberPage(users, totalElements, size, year, semester, true);
    }

    private CursorPageResponse<MemberInfo> toCursorMemberPage(
            List<User> users,
            long totalElements,
            int size,
            int year,
            int semester
    ) {
        return toCursorMemberPage(users, totalElements, size, year, semester, false);
    }

    private CursorPageResponse<MemberInfo> toCursorMemberPage(
            List<User> users,
            long totalElements,
            int size,
            int year,
            int semester,
            boolean includeAcceptedStudyFallback
    ) {
        boolean hasNext = users.size() > size;
        List<User> content = hasNext ? users.subList(0, size) : users;
        List<MemberInfo> responses = buildMemberInfos(content, year, semester, includeAcceptedStudyFallback);
        Long nextCursor = hasNext ? content.get(content.size() - 1).getId() : null;
        return CursorPageResponse.ofCursor(responses, nextCursor != null ? nextCursor.intValue() : null, hasNext, totalElements);
    }

    private List<MemberInfo> buildMemberInfos(List<User> users, int year, int semester) {
        return buildMemberInfos(users, year, semester, false);
    }

    private List<MemberInfo> buildMemberInfos(
            List<User> users,
            int year,
            int semester,
            boolean includeAcceptedStudyFallback
    ) {
        List<Long> userIds = users.stream().map(User::getId).toList();

        Map<Long, String> studyNameMap = new HashMap<>(
                studyRepository.findCurrentStudyNamesByUserIds(userIds, year, semester));
        if (includeAcceptedStudyFallback) {
            userApplyRepository.findAcceptedStudyNamesByUserIdsAndYearSemester(userIds, year, semester)
                    .forEach(studyNameMap::putIfAbsent);
        }
        Map<Long, StaffRole> staffRoleMap = staffAccountRepository.findStaffRolesByUserIds(userIds);
        // 멘토는 계정이 아니라 해당 학기 스터디의 멘토 관계로 판정한다
        Set<Long> mentorUserIds = studyRepository.findMentorUserIdsByUserIds(userIds, year, semester);

        return users.stream()
                .map(u -> MemberInfo.builder()
                        .userId(u.getId())
                        .departmentId(u.getDepartmentId())
                        .department(u.getDepartment())
                        .userName(u.getUserName())
                        .phoneNum(u.getPhoneNum())
                        .currentStudyName(studyNameMap.get(u.getId()))
                        .isMentor(mentorUserIds.contains(u.getId()))
                        .isAdmin(staffRoleMap.get(u.getId()) == StaffRole.ADMIN)
                        .build())
                .toList();
    }
}
