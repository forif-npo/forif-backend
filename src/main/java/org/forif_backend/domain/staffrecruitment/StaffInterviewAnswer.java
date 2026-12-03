package org.forif_backend.domain.staffrecruitment;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.forif_backend.common.BaseTimeEntity;
import org.forif_backend.domain.user.User;

/** 공통·부서 면접 질문에 대한 면접자의 답변. 질문마다 면접관 한 명당 하나다. */
@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(name = "tb_staff_interview_answer")
public class StaffInterviewAnswer extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "interview_answer_id")
    private Integer id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "application_id", nullable = false)
    private StaffApplication application;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "interview_question_id", nullable = false)
    private StaffInterviewQuestion question;

    /** 작성자를 모르는 기존 답변과 탈퇴한 면접관의 답변은 null이다. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "interviewer_user_id")
    private User interviewer;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String answer;

    private StaffInterviewAnswer(StaffApplication application, StaffInterviewQuestion question, User interviewer,
                                 String answer) {
        this.application = application;
        this.question = question;
        this.interviewer = interviewer;
        this.answer = answer;
    }

    public static StaffInterviewAnswer create(StaffApplication application, StaffInterviewQuestion question,
                                              User interviewer, String answer) {
        return new StaffInterviewAnswer(application, question, interviewer, answer);
    }

    public void updateAnswer(String answer) {
        this.answer = answer;
    }
}
