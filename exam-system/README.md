# 在线考试与智能组卷平台（Spring Boot 3）

> 参考开源考试方案的业务模型，独立实现后端：题库、组卷、考试、交卷、异步判卷、成绩查询。
> 技术栈：Spring Boot 3.2 + Spring Security + JWT + MyBatis-Plus + MySQL + Redis + RabbitMQ + Redisson。

## 功能

| 角色 | 接口 | 说明 |
|---|---|---|
| 公共 | `POST /api/auth/login` | 登录，返回 JWT（teacher/123456、student/123456） |
| 教师 | `POST /api/teacher/questions` | 新增题目 |
| 教师 | `GET /api/teacher/questions` | 题库列表 |
| 教师 | `POST /api/teacher/papers/generate` | 按题型/难度随机组卷（`single/multiple/judge`） |
| 教师 | `POST /api/teacher/exams` | 发布考试 |
| 学生 | `GET /api/student/exams` | 考试列表 |
| 学生 | `POST /api/student/exams/{id}/start` | 开考，返回试卷（Redis 缓存试卷快照） |
| 学生 | `POST /api/student/exams/{id}/submit` | 交卷（Redisson 锁 + 数据库唯一索引防重；MQ 异步判卷） |
| 学生 | `GET /api/student/exams/{id}/score` | 查询成绩（status：1 判卷中 / 2 完成） |

## 本地运行

```bash
# 依赖：JDK 17、Maven、MySQL 8、Redis、RabbitMQ
mysql -h127.0.0.1 -P3307 -uroot -e "CREATE DATABASE IF NOT EXISTS exam DEFAULT CHARSET utf8mb4"
mvn -q package -DskipTests
java -jar target/exam-system-1.0.0.jar
```

启动后自动建表并初始化账号（teacher/student，密码 123456）与 7 道示例题、1 张试卷、1 场考试。

## 快速验证

```bash
# 教师登录
TOKEN=$(curl -s -X POST http://127.0.0.1:8081/api/auth/login -H 'Content-Type: application/json'   -d '{"username":"teacher","password":"123456"}' | python -c "import sys,json;print(json.load(sys.stdin)['token'])")
# 组卷
curl -s -X POST http://127.0.0.1:8081/api/teacher/papers/generate -H "Authorization: Bearer $TOKEN"   -H 'Content-Type: application/json' -d '{"single":2,"multiple":1,"judge":1}'
# 学生登录、开考、交卷、查成绩
STOKEN=$(curl -s -X POST http://127.0.0.1:8081/api/auth/login -H 'Content-Type: application/json'   -d '{"username":"student","password":"123456"}' | python -c "import sys,json;print(json.load(sys.stdin)['token'])")
curl -s -X POST http://127.0.0.1:8081/api/student/exams/1/start -H "Authorization: Bearer $STOKEN"
curl -s -X POST http://127.0.0.1:8081/api/student/exams/1/submit -H "Authorization: Bearer $STOKEN"   -H 'Content-Type: application/json' -d '{"answers":{"1":"C","2":"A","3":"D","4":"A,C","5":"A,B,C,D","6":"B","7":"A"}}'
curl -s http://127.0.0.1:8081/api/student/exams/1/score -H "Authorization: Bearer $STOKEN"
```

## 技术栈与关键问题

### 技术栈
- **Spring Security + JWT**：无状态鉴权，`@PreAuthorize` 做教师/学生接口级权限。
- **MyBatis-Plus**：题库/试卷/考试/答卷 CRUD，通用 Mapper 减少样板代码。
- **MySQL**：事务与唯一索引；`attempt uk_exam_student(exam_id, student_id)` 防重复交卷。
- **Redis**：开考时缓存试卷快照（`exam:paper:{paperId}`，2 小时 TTL），减少 DB 读。
- **RabbitMQ**：交卷后异步判卷，削峰、解耦，判卷失败可重试。
- **Redisson**：交卷时按「考试+学生」加锁，防并发重复提交。
- **Docker**：提供 Dockerfile（本机未安装 Docker，未实际构建镜像）。

### 关键问题与处理
1. **随机组卷**：按题型、难度筛选后洗牌抽取，数量不足直接失败提示补题；试卷保存题目 id 列表，保证可复现。
2. **试卷一致性**：开考时把题目固化为快照并缓存 Redis，考试期间题库修改不影响已开考学生。
3. **重复交卷**：Redisson 锁 + `attempt` 唯一索引双保险；重复提交直接返回已有答卷。
4. **异步判卷**：交卷先落库（status=1），发 MQ；消费者按题目答案比对计分，更新 status=2；消息失败可重试。
5. **权限**：教师/学生角色隔离，学生只能查自己的成绩（从 JWT 取用户名）。
6. **成绩查询**：按 `(exam_id, student_id)` 唯一索引查询，单行命中。

## 后续可优化
- 判卷消息失败重试与死信队列、判卷结果通知（WebSocket）。
- 主观题人工判卷、成绩分析报表。
- 开考接口压测与 Redis 缓存优化；Docker 镜像实际构建与部署。
