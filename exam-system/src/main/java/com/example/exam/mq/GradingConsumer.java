package com.example.exam.mq;

import com.example.exam.config.RabbitConfig;
import com.example.exam.entity.Attempt;
import com.example.exam.entity.Exam;
import com.example.exam.entity.Paper;
import com.example.exam.entity.Question;
import com.example.exam.mapper.AttemptMapper;
import com.example.exam.mapper.ExamMapper;
import com.example.exam.mapper.PaperMapper;
import com.example.exam.mapper.QuestionMapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

@Component
public class GradingConsumer {
    private final AttemptMapper attemptMapper;
    private final ExamMapper examMapper;
    private final PaperMapper paperMapper;
    private final QuestionMapper questionMapper;
    private final ObjectMapper objectMapper;

    public GradingConsumer(AttemptMapper attemptMapper, ExamMapper examMapper, PaperMapper paperMapper,
                           QuestionMapper questionMapper, ObjectMapper objectMapper) {
        this.attemptMapper = attemptMapper;
        this.examMapper = examMapper;
        this.paperMapper = paperMapper;
        this.questionMapper = questionMapper;
        this.objectMapper = objectMapper;
    }

    @SuppressWarnings("unchecked")
    @RabbitListener(queues = RabbitConfig.QUEUE)
    public void onMessage(String attemptIdStr) {
        try {
            long attemptId = Long.parseLong(attemptIdStr);
            Attempt attempt = attemptMapper.selectById(attemptId);
            if (attempt == null || attempt.getStatus() != 1) {
                return;
            }
            Exam exam = examMapper.selectById(attempt.getExamId());
            Paper paper = paperMapper.selectById(exam.getPaperId());
            int total = 0;
            Map<String, String> answers = objectMapper.readValue(attempt.getAnswers(), Map.class);
            for (String qid : paper.getQuestionIds().split(",")) {
                Question q = questionMapper.selectById(Long.parseLong(qid.trim()));
                if (q == null) {
                    continue;
                }
                String studentAnswer = normalize(answers.getOrDefault(String.valueOf(q.getId()), ""));
                if (studentAnswer.equals(normalize(q.getAnswer()))) {
                    total += q.getScore();
                }
            }
            attempt.setScore(total);
            attempt.setStatus(2);
            attemptMapper.updateById(attempt);
        } catch (Exception e) {
            System.err.println("grading failed: " + attemptIdStr + " -> " + e.getMessage());
        }
    }

    private String normalize(String value) {
        if (value == null) {
            return "";
        }
        return Arrays.stream(value.toUpperCase().split("[,，\\s]+"))
            .filter(s -> !s.isBlank())
            .sorted(Comparator.naturalOrder())
            .collect(Collectors.joining(","));
    }
}
