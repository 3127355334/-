package com.example.exam.api;

import com.example.exam.entity.Attempt;
import com.example.exam.entity.Exam;
import com.example.exam.entity.Paper;
import com.example.exam.entity.Question;
import com.example.exam.entity.User;
import com.example.exam.mapper.AttemptMapper;
import com.example.exam.mapper.ExamMapper;
import com.example.exam.mapper.PaperMapper;
import com.example.exam.mapper.QuestionMapper;
import com.example.exam.mapper.UserMapper;
import com.example.exam.config.RabbitConfig;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/student")
@PreAuthorize("hasRole('STUDENT')")
public class StudentController {
    private final ExamMapper examMapper;
    private final PaperMapper paperMapper;
    private final QuestionMapper questionMapper;
    private final AttemptMapper attemptMapper;
    private final UserMapper userMapper;
    private final StringRedisTemplate redis;
    private final RabbitTemplate rabbitTemplate;
    private final RedissonClient redisson;
    private final ObjectMapper objectMapper;

    public StudentController(ExamMapper examMapper, PaperMapper paperMapper, QuestionMapper questionMapper,
                             AttemptMapper attemptMapper, UserMapper userMapper, StringRedisTemplate redis,
                             RabbitTemplate rabbitTemplate, RedissonClient redisson, ObjectMapper objectMapper) {
        this.examMapper = examMapper;
        this.paperMapper = paperMapper;
        this.questionMapper = questionMapper;
        this.attemptMapper = attemptMapper;
        this.userMapper = userMapper;
        this.redis = redis;
        this.rabbitTemplate = rabbitTemplate;
        this.redisson = redisson;
        this.objectMapper = objectMapper;
    }

    @GetMapping("/exams")
    public List<Exam> exams() {
        return examMapper.selectList(null);
    }

    @PostMapping("/exams/{examId}/start")
    public Map<String, Object> start(@PathVariable long examId) {
        Exam exam = examMapper.selectById(examId);
        if (exam == null) {
            throw new IllegalArgumentException("考试不存在");
        }
        LocalDateTime now = LocalDateTime.now();
        if (now.isBefore(exam.getStartTime()) || now.isAfter(exam.getEndTime())) {
            throw new IllegalArgumentException("不在考试时间内");
        }
        Paper paper = paperMapper.selectById(exam.getPaperId());
        String cacheKey = "exam:paper:" + paper.getId();
        String cached = redis.opsForValue().get(cacheKey);
        List<Map<String, Object>> questions;
        try {
            if (cached != null) {
                questions = objectMapper.readValue(cached, List.class);
            } else {
                questions = loadQuestions(paper);
                redis.opsForValue().set(cacheKey, objectMapper.writeValueAsString(questions), 2, TimeUnit.HOURS);
            }
        } catch (Exception e) {
            throw new IllegalStateException("读取试卷失败", e);
        }
        return Map.of("examId", examId, "paperId", paper.getId(), "title", exam.getTitle(),
            "durationMinutes", 60, "questions", questions);
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> loadQuestions(Paper paper) {
        List<Map<String, Object>> result = new ArrayList<>();
        for (String id : paper.getQuestionIds().split(",")) {
            Question q = questionMapper.selectById(Long.parseLong(id.trim()));
            if (q == null) {
                continue;
            }
            Map<String, Object> item = new HashMap<>();
            item.put("id", q.getId());
            item.put("type", q.getType());
            item.put("content", q.getContent());
            item.put("options", q.getOptions());
            item.put("score", q.getScore());
            result.add(item);
        }
        return result;
    }

    @PostMapping("/exams/{examId}/submit")
    public Map<String, Object> submit(@PathVariable long examId, @RequestBody Map<String, Object> body) {
        String username = SecurityContextHolder.getContext().getAuthentication().getName();
        User student = userMapper.selectOne(new com.baomidou.mybatisplus.core.conditions.query.QueryWrapper<User>()
            .eq("username", username));
        Attempt existing = attemptMapper.selectOne(new com.baomidou.mybatisplus.core.conditions.query.QueryWrapper<Attempt>()
            .eq("exam_id", examId).eq("student_id", student.getId()));
        if (existing != null) {
            return Map.of("attemptId", existing.getId(), "status", existing.getStatus(),
                "score", existing.getScore() == null ? -1 : existing.getScore(), "msg", "请勿重复提交");
        }
        RLock lock = redisson.getLock("exam:submit:" + examId + ":" + student.getId());
        lock.lock(5, TimeUnit.SECONDS);
        try {
            existing = attemptMapper.selectOne(new com.baomidou.mybatisplus.core.conditions.query.QueryWrapper<Attempt>()
                .eq("exam_id", examId).eq("student_id", student.getId()));
            if (existing != null) {
                return Map.of("attemptId", existing.getId(), "status", existing.getStatus(), "msg", "请勿重复提交");
            }
            Object answers = body.get("answers");
            Attempt attempt = new Attempt();
            attempt.setExamId(examId);
            attempt.setStudentId(student.getId());
            attempt.setAnswers(objectMapper.writeValueAsString(answers == null ? Map.of() : answers));
            attempt.setStatus(1);
            attemptMapper.insert(attempt);
            rabbitTemplate.convertAndSend(RabbitConfig.EXCHANGE, RabbitConfig.ROUTING_KEY,
                String.valueOf(attempt.getId()));
            return Map.of("attemptId", attempt.getId(), "status", 1, "msg", "交卷成功，判卷中");
        } catch (Exception e) {
            throw new IllegalStateException("交卷失败: " + e.getMessage(), e);
        } finally {
            if (lock.isHeldByCurrentThread()) {
                lock.unlock();
            }
        }
    }

    @GetMapping("/exams/{examId}/score")
    public Map<String, Object> score(@PathVariable long examId) {
        String username = SecurityContextHolder.getContext().getAuthentication().getName();
        User student = userMapper.selectOne(new com.baomidou.mybatisplus.core.conditions.query.QueryWrapper<User>()
            .eq("username", username));
        Attempt attempt = attemptMapper.selectOne(new com.baomidou.mybatisplus.core.conditions.query.QueryWrapper<Attempt>()
            .eq("exam_id", examId).eq("student_id", student.getId()));
        if (attempt == null) {
            return Map.of("status", 0, "msg", "尚未交卷");
        }
        return Map.of("attemptId", attempt.getId(), "status", attempt.getStatus(),
            "score", attempt.getScore() == null ? -1 : attempt.getScore());
    }
}
