package org.forif_backend.application.staffrecruitment;

import lombok.RequiredArgsConstructor;
import org.forif_backend.application.staff.StaffAccountService;
import org.forif_backend.application.staffrecruitment.dto.StaffInterviewBoardDetail;
import org.forif_backend.application.staffrecruitment.dto.StaffInterviewBoardDetail.Card;
import org.forif_backend.application.staffrecruitment.dto.StaffInterviewScheduleDetail.Slot;
import org.forif_backend.application.staffrecruitment.dto.StaffInterviewSheetDetail;
import org.forif_backend.application.staffrecruitment.dto.StaffInterviewSheetDetail.DepartmentQuestions;
import org.forif_backend.application.staffrecruitment.dto.StaffInterviewSheetDetail.ExtraQuestion;
import org.forif_backend.application.staffrecruitment.dto.StaffInterviewSheetDetail.PassedDepartment;
import org.forif_backend.application.staffrecruitment.dto.StaffInterviewSheetDetail.QuestionAnswer;
import org.forif_backend.application.staffrecruitment.dto.StaffInterviewerRecordDetail;
import org.forif_backend.common.exception.ErrorCode;
import org.forif_backend.common.exception.ForifException;
import org.forif_backend.domain.staffrecruitment.*;
import org.forif_backend.domain.user.User;
import org.forif_backend.domain.user.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

/**
 * 면접 관리 보드와 면접 기록.
 *
 * 회장단이 지원자 카드를 면접 전 → 면접 완료 → 합격·불합격으로 옮긴다.
 * 면접관(회장단과 유효한 열람자)은 같은 질문을 보고 답변은 각자 하나씩 적으며 본인 답변만 본다.
 * 면접관별 답변 비교는 회장단만 한다. 누가 부를 수 있는지는 컨트롤러가 검사한다.
 * 보드는 끌어 옮기는 화면이라 상태 사이의 이동을 막지 않는다.
 * 기록을 바꾸는 작업은 모집이 마감된 회차에서만 한다.
 */
@Service
@RequiredArgsConstructor
public class StaffInterviewBoardService {

    private final StaffRecruitmentRepository staffRecruitmentRepository;
    private final StaffApplicationRepository staffApplicationRepository;
    private final StaffInterviewPlanRepository staffInterviewPlanRepository;
    private final StaffInterviewScheduleRepository staffInterviewScheduleRepository;
    private final StaffInterviewQuestionRepository staffInterviewQuestionRepository;
    private final StaffInterviewRecordRepository staffInterviewRecordRepository;
    private final UserRepository userRepository;
    private final StaffAccountService staffAccountService;

    @Transactional(readOnly = true)
    public StaffInterviewBoardDetail getBoard(Integer recruitmentId) {
        StaffRecruitment recruitment = requireRecruitment(recruitmentId);

        Map<Integer, Slot> assigned = assignedSlots(recruitmentId);
        Map<Integer, StaffInterviewRecord> records = staffInterviewRecordRepository
                .findRecordsByRecruitmentId(recruitmentId).stream()
                .collect(Collectors.toMap(record -> record.getApplication().getId(), record -> record));

        List<Card> cards = staffApplicationRepository.findAllWithChoicesByRecruitmentId(recruitmentId).stream()
                .map(application -> {
                    Optional<StaffInterviewRecord> record = Optional.ofNullable(records.get(application.getId()));
                    return new Card(
                            application.getId(),
                            application.getApplicantName(),
                            assigned.get(application.getId()),
                            departmentName(application, StaffApplicationChoice.FIRST_PRIORITY),
                            departmentName(application, StaffApplicationChoice.SECOND_PRIORITY),
                            record.map(StaffInterviewRecord::getStatus).orElse(StaffInterviewStatus.BEFORE),
                            passedDepartment(record));
                })
                // 같은 칸 안에서는 면접 시각이 빠른 순, 시각이 없으면 맨 뒤
                .sorted(Comparator.comparing(Card::assignedSlot,
                        Comparator.nullsLast(Comparator.comparing(Slot::date).thenComparingInt(Slot::startMinute))))
                .toList();

        return new StaffInterviewBoardDetail(slotMinutes(recruitmentId), cards,
                recruitment.getInterviewResultsFinalizedAt() != null);
    }

    /** 모든 지원자의 합격·불합격이 정해진 뒤 면접 결과를 확정한다. */
    @Transactional
    public StaffInterviewBoardDetail finalizeResults(Integer recruitmentId) {
        StaffRecruitment recruitment = requireRecruitmentForUpdate(recruitmentId);
        if (recruitment.getStatus() != StaffRecruitmentStatus.CLOSED) {
            throw new ForifException(ErrorCode.STAFF_RECRUITMENT_INVALID_STATUS);
        }
        StaffInterviewBoardDetail board = getBoard(recruitmentId);
        if (recruitment.getInterviewResultsFinalizedAt() == null) {
            if (board.cards().isEmpty() || board.cards().stream()
                    .anyMatch(card -> card.status() != StaffInterviewStatus.PASSED
                            && card.status() != StaffInterviewStatus.FAILED)) {
                throw new ForifException(ErrorCode.STAFF_INTERVIEW_RESULTS_INCOMPLETE);
            }
            recruitment.finalizeInterviewResults(LocalDateTime.now());
        }
        return new StaffInterviewBoardDetail(board.slotMinutes(), board.cards(), true);
    }

    @Transactional(readOnly = true)
    public StaffInterviewSheetDetail getSheet(Long userId, Integer recruitmentId, Integer applicationId) {
        requireRecruitment(recruitmentId);
        StaffApplication application = requireApplication(recruitmentId, applicationId);
        return sheet(userId, recruitmentId, application);
    }

    /** 지원자 한 명에 대한 면접관별 답변. 작성자를 모르는 기존 답변은 담지 않는다. */
    @Transactional(readOnly = true)
    public List<StaffInterviewerRecordDetail> getInterviewerRecords(Integer recruitmentId, Integer applicationId) {
        requireRecruitment(recruitmentId);
        requireApplication(recruitmentId, applicationId);
        Map<Long, List<StaffInterviewAnswer>> answers = staffInterviewRecordRepository
                .findAnswersWithInterviewer(applicationId).stream()
                .collect(Collectors.groupingBy(answer -> answer.getInterviewer().getId()));
        Map<Long, List<StaffInterviewExtraAnswer>> extras = staffInterviewRecordRepository
                .findExtraAnswersWithInterviewer(applicationId).stream()
                .collect(Collectors.groupingBy(answer -> answer.getInterviewer().getId()));
        Map<Long, User> interviewers = new HashMap<>();
        answers.forEach((id, items) -> interviewers.put(id, items.get(0).getInterviewer()));
        extras.forEach((id, items) -> interviewers.put(id, items.get(0).getInterviewer()));

        return interviewers.values().stream()
                .sorted(Comparator.comparing(User::getUserName, Comparator.nullsLast(Comparator.naturalOrder()))
                        .thenComparing(User::getId))
                .map(user -> new StaffInterviewerRecordDetail(
                        user.getId(),
                        user.getUserName(),
                        answers.getOrDefault(user.getId(), List.of()).stream()
                                .map(answer -> new StaffInterviewerRecordDetail.Answer(
                                        answer.getQuestion().getId(), answer.getAnswer()))
                                .toList(),
                        extras.getOrDefault(user.getId(), List.of()).stream()
                                .map(answer -> new StaffInterviewerRecordDetail.ExtraAnswer(
                                        answer.getExtraQuestion().getId(), answer.getAnswer()))
                                .toList()))
                .toList();
    }

    /**
     * 면접 상태를 바꾼다. 합격이면 해당 모집 회차의 부서 중 배정할 부서를 함께 받는다.
     * 부서를 생략하면 지원자의 지망이 하나일 때만 그 부서로 배정한다.
     */
    @Transactional
    public StaffInterviewSheetDetail changeStatus(Long userId, Integer recruitmentId, Integer applicationId,
                                                  StaffInterviewStatus status, Integer passedDepartmentId) {
        StaffRecruitment recruitment = requireRecruitmentForUpdate(recruitmentId);
        if (recruitment.getStatus() != StaffRecruitmentStatus.CLOSED) {
            throw new ForifException(ErrorCode.STAFF_RECRUITMENT_INVALID_STATUS);
        }
        if (recruitment.getInterviewResultsFinalizedAt() != null) {
            throw new ForifException(ErrorCode.STAFF_INTERVIEW_RESULTS_FINALIZED);
        }
        StaffApplication application = requireApplication(recruitmentId, applicationId);
        if (status == null) {
            throw new ForifException(ErrorCode.INVALID_INPUT);
        }
        StaffRecruitmentDepartment passedDepartment = status == StaffInterviewStatus.PASSED
                ? recruitmentDepartment(recruitment, application, passedDepartmentId)
                : null;
        staffInterviewRecordRepository.findRecordByApplicationId(applicationId)
                .ifPresentOrElse(
                        record -> record.changeStatus(status, passedDepartment),
                        () -> staffInterviewRecordRepository.saveRecord(
                                StaffInterviewRecord.create(application, status, passedDepartment)));
        staffInterviewRecordRepository.flush();
        return sheet(userId, recruitmentId, application);
    }

    /**
     * 공통·부서 질문에 본인 답변을 적는다. 빈 답변을 보내면 본인 답변만 지운다.
     * 그 지원자의 1·2지망이 아닌 부서 질문에는 적을 수 없다.
     */
    @Transactional
    public StaffInterviewSheetDetail saveAnswer(Long userId, Integer recruitmentId, Integer applicationId,
                                                Integer questionId, String answer) {
        requireClosed(recruitmentId);
        StaffApplication application = requireApplication(recruitmentId, applicationId);
        StaffInterviewQuestion question = staffInterviewQuestionRepository.findById(questionId)
                .filter(candidate -> candidate.getRecruitment().getId().equals(recruitmentId))
                .orElseThrow(() -> new ForifException(ErrorCode.STAFF_INTERVIEW_QUESTION_NOT_FOUND));
        if (!question.isCommon() && !chosenDepartmentIds(application).contains(question.getDepartment().getId())) {
            throw new ForifException(ErrorCode.INVALID_INPUT);
        }

        Optional<StaffInterviewAnswer> current =
                staffInterviewRecordRepository.findAnswer(applicationId, questionId, userId);
        if (answer == null || answer.isBlank()) {
            current.ifPresent(staffInterviewRecordRepository::deleteAnswer);
        } else {
            current.ifPresentOrElse(
                    saved -> saved.updateAnswer(answer),
                    () -> staffInterviewRecordRepository.saveAnswer(
                            StaffInterviewAnswer.create(application, question, requireUser(userId), answer)));
        }
        staffInterviewRecordRepository.flush();
        return sheet(userId, recruitmentId, application);
    }

    @Transactional
    public StaffInterviewSheetDetail addExtraQuestion(Long userId, Integer recruitmentId, Integer applicationId,
                                                      String content) {
        requireClosed(recruitmentId);
        StaffApplication application = requireApplication(recruitmentId, applicationId);
        int nextOrder = staffInterviewRecordRepository.findExtraQuestionsByApplicationId(applicationId).stream()
                .mapToInt(StaffInterviewExtraQuestion::getDisplayOrder)
                .max()
                .orElse(0) + 1;
        staffInterviewRecordRepository.saveExtraQuestion(
                StaffInterviewExtraQuestion.create(application, requireUser(userId), content, nextOrder));
        staffInterviewRecordRepository.flush();
        return sheet(userId, recruitmentId, application);
    }

    /** 내용과 답변 중 보낸 것만 바꾼다. 내용은 만든 사람과 회장단만 고치고, 답변은 각자 본인 것만 적는다. */
    @Transactional
    public StaffInterviewSheetDetail updateExtraQuestion(Long userId, Integer recruitmentId, Integer applicationId,
                                                         Integer extraQuestionId, String content, String answer) {
        requireClosed(recruitmentId);
        StaffApplication application = requireApplication(recruitmentId, applicationId);
        StaffInterviewExtraQuestion extra = requireExtra(applicationId, extraQuestionId);
        if (content != null) {
            requireExtraEditable(userId, extra);
            extra.updateContent(content);
        }
        if (answer != null) {
            saveExtraAnswer(userId, extra, answer);
        }
        staffInterviewRecordRepository.flush();
        return sheet(userId, recruitmentId, application);
    }

    /** 만든 사람과 회장단만 지운다. 다른 면접관의 답변이 있으면 그 기록이 사라지지 않도록 막는다. */
    @Transactional
    public StaffInterviewSheetDetail deleteExtraQuestion(Long userId, Integer recruitmentId, Integer applicationId,
                                                         Integer extraQuestionId) {
        requireClosed(recruitmentId);
        StaffApplication application = requireApplication(recruitmentId, applicationId);
        StaffInterviewExtraQuestion extra = requireExtra(applicationId, extraQuestionId);
        requireExtraEditable(userId, extra);
        if (staffInterviewRecordRepository.existsExtraAnswerByOthers(extraQuestionId, userId)) {
            throw new ForifException(ErrorCode.STAFF_INTERVIEW_QUESTION_ANSWERED);
        }
        staffInterviewRecordRepository.findExtraAnswer(extraQuestionId, userId)
                .ifPresent(staffInterviewRecordRepository::deleteExtraAnswer);
        staffInterviewRecordRepository.deleteExtraQuestion(extra);
        staffInterviewRecordRepository.flush();
        return sheet(userId, recruitmentId, application);
    }

    private void saveExtraAnswer(Long userId, StaffInterviewExtraQuestion extra, String answer) {
        Optional<StaffInterviewExtraAnswer> current =
                staffInterviewRecordRepository.findExtraAnswer(extra.getId(), userId);
        if (answer.isBlank()) {
            current.ifPresent(staffInterviewRecordRepository::deleteExtraAnswer);
            return;
        }
        current.ifPresentOrElse(
                saved -> saved.updateAnswer(answer),
                () -> staffInterviewRecordRepository.saveExtraAnswer(
                        StaffInterviewExtraAnswer.create(extra, requireUser(userId), answer)));
    }

    private StaffInterviewSheetDetail sheet(Long userId, Integer recruitmentId, StaffApplication application) {
        Integer applicationId = application.getId();
        Map<Integer, String> answers = staffInterviewRecordRepository.findAnswersByInterviewer(applicationId, userId)
                .stream()
                .collect(Collectors.toMap(answer -> answer.getQuestion().getId(), StaffInterviewAnswer::getAnswer));
        List<StaffInterviewQuestion> questions = staffInterviewQuestionRepository.findAllByRecruitmentId(recruitmentId);

        List<QuestionAnswer> common = questions.stream()
                .filter(StaffInterviewQuestion::isCommon)
                .map(question -> new QuestionAnswer(question.getId(), question.getContent(), answers.get(question.getId())))
                .toList();

        Optional<StaffInterviewRecord> record = staffInterviewRecordRepository.findRecordByApplicationId(applicationId);
        StaffInterviewStatus status = record.map(StaffInterviewRecord::getStatus).orElse(StaffInterviewStatus.BEFORE);
        Map<Integer, String> extraAnswers = staffInterviewRecordRepository
                .findExtraAnswersByInterviewer(applicationId, userId).stream()
                .collect(Collectors.toMap(answer -> answer.getExtraQuestion().getId(),
                        StaffInterviewExtraAnswer::getAnswer));
        boolean presidentTeam = staffAccountService.isPresidentTeam(userId);
        List<ExtraQuestion> extras = staffInterviewRecordRepository.findExtraQuestionsByApplicationId(applicationId)
                .stream()
                .map(extra -> new ExtraQuestion(extra.getId(), extra.getContent(), extraAnswers.get(extra.getId()),
                        presidentTeam || extra.isCreatedBy(userId)))
                .toList();

        StaffRecruitment recruitment = requireRecruitment(recruitmentId);
        return new StaffInterviewSheetDetail(
                applicationId,
                application.getApplicantName(),
                status,
                assignedSlots(recruitmentId).get(applicationId),
                slotMinutes(recruitmentId),
                common,
                departmentQuestions(application, StaffApplicationChoice.FIRST_PRIORITY, questions, answers),
                departmentQuestions(application, StaffApplicationChoice.SECOND_PRIORITY, questions, answers),
                extras,
                passedDepartment(record),
                recruitment.getDepartments().stream()
                        .map(department -> new StaffInterviewSheetDetail.AssignableDepartment(
                                department.getId(), department.getName()))
                        .toList(),
                recruitment.getInterviewResultsFinalizedAt() != null);
    }

    private PassedDepartment passedDepartment(Optional<StaffInterviewRecord> record) {
        return record.map(StaffInterviewRecord::getPassedDepartment)
                .map(department -> new PassedDepartment(department.getId(), department.getName()))
                .orElse(null);
    }

    /** 해당 모집 회차의 부서로 배정한다. 생략하면 지망이 하나일 때만 그 부서로 정한다. */
    private StaffRecruitmentDepartment recruitmentDepartment(StaffRecruitment recruitment,
                                                             StaffApplication application,
                                                             Integer departmentId) {
        List<StaffRecruitmentDepartment> chosen = application.getChoices().stream()
                .map(StaffApplicationChoice::getDepartment)
                .toList();
        if (departmentId == null) {
            if (chosen.size() == 1) {
                return chosen.get(0);
            }
            throw new ForifException(ErrorCode.INVALID_INPUT);
        }
        return recruitment.getDepartments().stream()
                .filter(department -> department.getId().equals(departmentId))
                .findFirst()
                .orElseThrow(() -> new ForifException(ErrorCode.INVALID_INPUT));
    }

    private DepartmentQuestions departmentQuestions(StaffApplication application, int priority,
                                                    List<StaffInterviewQuestion> questions,
                                                    Map<Integer, String> answers) {
        return application.getChoices().stream()
                .filter(choice -> choice.getPriority() == priority)
                .findFirst()
                .map(choice -> new DepartmentQuestions(
                        choice.getDepartment().getId(),
                        choice.getDepartment().getName(),
                        questions.stream()
                                .filter(question -> !question.isCommon()
                                        && question.getDepartment().getId().equals(choice.getDepartment().getId()))
                                .map(question -> new QuestionAnswer(
                                        question.getId(), question.getContent(), answers.get(question.getId())))
                                .toList()))
                .orElse(null);
    }

    private Set<Integer> chosenDepartmentIds(StaffApplication application) {
        return application.getChoices().stream()
                .map(choice -> choice.getDepartment().getId())
                .collect(Collectors.toSet());
    }

    private String departmentName(StaffApplication application, int priority) {
        return application.getChoices().stream()
                .filter(choice -> choice.getPriority() == priority)
                .findFirst()
                .map(choice -> choice.getDepartment().getName())
                .orElse(null);
    }

    private Map<Integer, Slot> assignedSlots(Integer recruitmentId) {
        return staffInterviewScheduleRepository.findAssignments(recruitmentId).stream()
                .collect(Collectors.toMap(
                        assignment -> assignment.getApplication().getId(),
                        assignment -> new Slot(assignment.getSlotDate(), assignment.getStartMinute())));
    }

    private Integer slotMinutes(Integer recruitmentId) {
        return staffInterviewPlanRepository.findByRecruitmentId(recruitmentId)
                .map(StaffInterviewPlan::getSlotMinutes)
                .orElse(null);
    }

    private StaffRecruitment requireRecruitment(Integer recruitmentId) {
        return staffRecruitmentRepository.findById(recruitmentId)
                .orElseThrow(() -> new ForifException(ErrorCode.STAFF_RECRUITMENT_NOT_FOUND));
    }

    private StaffRecruitment requireRecruitmentForUpdate(Integer recruitmentId) {
        return staffRecruitmentRepository.findByIdForUpdate(recruitmentId)
                .orElseThrow(() -> new ForifException(ErrorCode.STAFF_RECRUITMENT_NOT_FOUND));
    }

    private void requireClosed(Integer recruitmentId) {
        if (requireRecruitment(recruitmentId).getStatus() != StaffRecruitmentStatus.CLOSED) {
            throw new ForifException(ErrorCode.STAFF_RECRUITMENT_INVALID_STATUS);
        }
    }

    private StaffApplication requireApplication(Integer recruitmentId, Integer applicationId) {
        return staffApplicationRepository.findDetailById(applicationId)
                .filter(application -> application.getRecruitment().getId().equals(recruitmentId))
                .orElseThrow(() -> new ForifException(ErrorCode.STAFF_APPLICATION_NOT_FOUND));
    }

    private User requireUser(Long userId) {
        return userRepository.findById(userId)
                .orElseThrow(() -> new ForifException(ErrorCode.USER_NOT_FOUND));
    }

    private void requireExtraEditable(Long userId, StaffInterviewExtraQuestion extra) {
        if (!extra.isCreatedBy(userId) && !staffAccountService.isPresidentTeam(userId)) {
            throw new ForifException(ErrorCode.INSUFFICIENT_PERMISSION);
        }
    }

    private StaffInterviewExtraQuestion requireExtra(Integer applicationId, Integer extraQuestionId) {
        return staffInterviewRecordRepository.findExtraQuestionById(extraQuestionId)
                .filter(extra -> extra.getApplication().getId().equals(applicationId))
                .orElseThrow(() -> new ForifException(ErrorCode.STAFF_INTERVIEW_EXTRA_QUESTION_NOT_FOUND));
    }
}
