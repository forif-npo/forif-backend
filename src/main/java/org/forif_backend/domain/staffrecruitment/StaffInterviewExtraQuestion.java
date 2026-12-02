package org.forif_backend.domain.staffrecruitment;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.forif_backend.common.BaseTimeEntity;
import org.forif_backend.common.exception.ErrorCode;
import org.forif_backend.common.exception.ForifException;
import org.forif_backend.domain.user.User;

/** 면접자 한 명에게만 묻는 기타 질문. 질문은 면접관이 함께 보고 답변은 각자 적는다. */
@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(name = "tb_staff_interview_extra_question")
public class StaffInterviewExtraQuestion extends BaseTimeEntity {

    private static final int MAX_CONTENT_LENGTH = 500;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "interview_extra_question_id")
    private Integer id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "application_id", nullable = false)
    private StaffApplication application;

    @Column(nullable = false, length = MAX_CONTENT_LENGTH)
    private String content;

    /** 만든 사람을 모르는 기존 질문과 탈퇴한 면접관의 질문은 null이다. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "created_by_user_id")
    private User createdBy;

    @Column(name = "display_order", nullable = false)
    private int displayOrder;

    private StaffInterviewExtraQuestion(StaffApplication application, User createdBy, String content,
                                        int displayOrder) {
        this.application = application;
        this.createdBy = createdBy;
        this.content = content;
        this.displayOrder = displayOrder;
    }

    public static StaffInterviewExtraQuestion create(StaffApplication application, User createdBy, String content,
                                                     int displayOrder) {
        return new StaffInterviewExtraQuestion(application, createdBy, normalize(content), displayOrder);
    }

    public void updateContent(String content) {
        this.content = normalize(content);
    }

    public boolean isCreatedBy(Long userId) {
        return this.createdBy != null && this.createdBy.getId().equals(userId);
    }

    private static String normalize(String content) {
        String trimmed = content == null ? "" : content.trim();
        if (trimmed.isEmpty() || trimmed.length() > MAX_CONTENT_LENGTH) {
            throw new ForifException(ErrorCode.INVALID_INPUT);
        }
        return trimmed;
    }
}
