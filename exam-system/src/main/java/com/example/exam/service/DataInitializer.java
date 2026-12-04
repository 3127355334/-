package com.example.exam.service;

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
import java.util.List;
import java.util.stream.Collectors;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

@Component
public class DataInitializer implements CommandLineRunner {
    private final UserMapper userMapper;
    private final QuestionMapper questionMapper;
    private final PaperMapper paperMapper;
    private final ExamMapper examMapper;
    private final PasswordEncoder passwordEncoder;

    public DataInitializer(UserMapper userMapper, QuestionMapper questionMapper, PaperMapper paperMapper,
                           ExamMapper examMapper, PasswordEncoder passwordEncoder) {
        this.userMapper = userMapper;
        this.questionMapper = questionMapper;
        this.paperMapper = paperMapper;
        this.examMapper = examMapper;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    public void run(String... args) {
        if (userMapper.selectCount(new QueryWrapper<>()) == 0) {
            seedUser("teacher", "TEACHER");
            seedUser("student", "STUDENT");
        }
        if (questionMapper.selectCount(new QueryWrapper<>()) == 0) {
            seedQuestion("SINGLE", "EASY", "Java基础", "Java 中 int 类型占几个字节？", "A.1 B.2 C.4 D.8", "C");
            seedQuestion("SINGLE", "EASY", "计算机网络", "HTTP 协议默认端口是？", "A.80 B.443 C.8080 D.3306", "A");
            seedQuestion("SINGLE", "MEDIUM", "Java基础", "下列哪个不是 JVM 运行时数据区？", "A.堆 B.栈 C.方法区 D.寄存器", "D");
            seedQuestion("MULTIPLE", "MEDIUM", "数据库", "下列属于关系型数据库的是？", "A.MySQL B.Redis C.Oracle D.MongoDB", "A,C");
            seedQuestion("MULTIPLE", "HARD", "Redis", "Redis 常见数据结构包括？", "A.String B.Hash C.List D.Set", "A,B,C,D");
            seedQuestion("JUDGE", "EASY", "JVM", "JVM 垃圾回收只发生在堆内存。", "A.正确 B.错误", "B");
            seedQuestion("JUDGE", "EASY", "Spring", "Spring Boot 内嵌 Tomcat，可直接打成 jar 运行。", "A.正确 B.错误", "A");
        }
        if (paperMapper.selectCount(new QueryWrapper<>()) == 0) {
            List<Long> ids = questionMapper.selectList(new QueryWrapper<Question>()
                .orderByAsc("id")).stream().map(Question::getId).collect(Collectors.toList());
            Paper paper = new Paper();
            paper.setTitle("Java 后端综合测试卷");
            paper.setTeacherId(userMapper.selectOne(new QueryWrapper<User>().eq("username", "teacher")).getId());
            paper.setQuestionIds(ids.stream().map(String::valueOf).collect(Collectors.joining(",")));
            paper.setCreatedAt(LocalDateTime.now());
            paperMapper.insert(paper);

            Exam exam = new Exam();
            exam.setPaperId(paper.getId());
            exam.setTitle("2026 届 Java 后端模拟考试");
            exam.setStartTime(LocalDateTime.now().minusHours(1));
            exam.setEndTime(LocalDateTime.now().plusDays(30));
            examMapper.insert(exam);
        }
    }

    private void seedUser(String username, String role) {
        User user = new User();
        user.setUsername(username);
        user.setPassword(passwordEncoder.encode("123456"));
        user.setRole(role);
        userMapper.insert(user);
    }

    private void seedQuestion(String type, String difficulty, String point, String content, String options, String answer) {
        Question q = new Question();
        q.setType(type);
        q.setDifficulty(difficulty);
        q.setKnowledgePoint(point);
        q.setContent(content);
        q.setOptions(options);
        q.setAnswer(answer);
        q.setScore(10);
        questionMapper.insert(q);
    }
}
