package org.forif_backend.application.staffrecruitment.dto;

import java.util.List;

/** 회장단 비교용. 면접관 한 명이 지원자 한 명에게 적은 답변 전체다. 질문 내용은 기록지에서 읽는다. */
public record StaffInterviewerRecordDetail(
        Long interviewerId,
        String interviewerName,
        List<Answer> answers,
        List<ExtraAnswer> extraAnswers
) {

    public record Answer(Integer questionId, String answer) {
    }

    public record ExtraAnswer(Integer extraQuestionId, String answer) {
    }
}
