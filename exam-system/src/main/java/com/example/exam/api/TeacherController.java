package com.example.exam.api;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.example.exam.entity.Exam;
import com.example.exam.entity.Paper;
import com.example.exam.entity.Question;
import com.example.exam.entity.User;
import com.example.exam.mapper.ExamMapper;
import com.example.exam.mapper.PaperMapper;
import com.example.exam.mapper.QuestionMapper;
import com.example.exam.mapper.UserMapper;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/teacher")
@PreAuthorize("hasRole('TEACHER')")
public class TeacherController {
    private final QuestionMapper questionMapper;
    private final PaperMapper paperMapper;
    private final ExamMapper examMapper;
    private final UserMapper userMapper;

    public TeacherController(QuestionMapper questionMapper, PaperMapper paperMapper,
                             ExamMapper examMapper, UserMapper userMapper) {
        this.questionMapper = questionMapper;
        this.paperMapper = paperMapper;
        this.examMapper = examMapper;
        this.userMapper = userMapper;
    }

    @PostMapping("/questions")
    public Question createQuestion(@RequestBody Question question) {
        questionMapper.insert(question);
        return question;
    }

    @GetMapping("/questions")
    public List<Question> questions() {
        return questionMapper.selectList(new QueryWrapper<Question>().orderByAsc("id"));
    }

    @PostMapping("/papers/generate")
    public Map<String, Object> generatePaper(@RequestBody Map<String, Object> req) {
        int single = ((Number) req.getOrDefault("single", 2)).intValue();
        int multiple = ((Number) req.getOrDefault("multiple", 1)).intValue();
        int judge = ((Number) req.getOrDefault("judge", 1)).intValue();
        String difficulty = (String) req.get("difficulty");

        List<Question> picked = new ArrayList<>();
        picked.addAll(pick("SINGLE", single, difficulty));
        picked.addAll(pick("MULTIPLE", multiple, difficulty));
        picked.addAll(pick("JUDGE", judge, difficulty));
        if (picked.size() < single + multiple + judge) {
            throw new IllegalArgumentException("题库数量不足，无法组卷");
        }

        User teacher = userMapper.selectOne(new QueryWrapper<User>().eq("username",
            org.springframework.security.core.context.SecurityContextHolder.getContext()
                .getAuthentication().getName()));
        Paper paper = new Paper();
        paper.setTitle((String) req.getOrDefault("title", "Java 后端测试卷"));
        paper.setTeacherId(teacher.getId());
        paper.setQuestionIds(picked.stream().map(q -> q.getId().toString()).reduce((a, b) -> a + "," + b).orElse(""));
        paper.setCreatedAt(LocalDateTime.now());
        paperMapper.insert(paper);

        List<Map<String, Object>> questions = picked.stream().map(q -> Map.<String, Object>of(
            "id", q.getId(), "type", q.getType(), "difficulty", q.getDifficulty(),
            "knowledgePoint", q.getKnowledgePoint(), "content", q.getContent(),
            "options", q.getOptions(), "score", q.getScore())).toList();
        return Map.of("paperId", paper.getId(), "title", paper.getTitle(), "questions", questions);
    }

    @PostMapping("/exams")
    public Exam createExam(@RequestBody Map<String, Object> req) {
        Exam exam = new Exam();
        exam.setPaperId(((Number) req.get("paperId")).longValue());
        exam.setTitle((String) req.getOrDefault("title", "模拟考试"));
        exam.setStartTime(LocalDateTime.parse((String) req.getOrDefault("startTime", LocalDateTime.now().toString())));
        exam.setEndTime(LocalDateTime.parse((String) req.getOrDefault("endTime", LocalDateTime.now().plusDays(7).toString())));
        examMapper.insert(exam);
        return exam;
    }

    private List<Question> pick(String type, int count, String difficulty) {
        if (count <= 0) {
            return List.of();
        }
        QueryWrapper<Question> wrapper = new QueryWrapper<Question>().eq("type", type);
        if (difficulty != null && !difficulty.isBlank()) {
            wrapper.eq("difficulty", difficulty);
        }
        List<Question> list = new ArrayList<>(questionMapper.selectList(wrapper));
        Collections.shuffle(list);
        return list.subList(0, Math.min(count, list.size()));
    }
}
