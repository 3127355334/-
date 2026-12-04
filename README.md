# 秒杀系统（Spring Boot + MyBatis + MySQL + Redis + RabbitMQ）

> 参考项目：**[daydreamdev/seconds-kill](https://github.com/daydreamdev/seconds-kill)**（MIT）。
> 该项目原实现为 Spring Boot + MyBatis + MySQL + Redis + **Kafka** + Nginx，本项目在其思路上**独立重写**，
> 并将异步链路改为 **RabbitMQ**，补充 Redisson 锁、令牌桶限流与 JMeter 压测脚本。

## 相对参考项目改了什么

| # | 参考项目（seconds-kill） | 本项目 | 说明 |
|---|---|---|---|
| 1 | Kafka 异步下单 | **RabbitMQ**（TopicExchange + 队列） | 换掉 Kafka，改为 RabbitMQ 削峰；消费失败可进死信/重试 |
| 2 | Redis 预扣库存 | Redis + **Lua** 原子校验并扣减 | 避免超卖；售罄/未初始化分开返回 |
| 3 | 无统一防重 | **Redis SETNX 幂等 + 数据库唯一索引**双层防重 | 同一用户同一商品只产生一单 |
| 4 | 无分布式锁 | **Redisson 可重入锁**（消费端按用户+商品加锁） | 防止并发消费重复写 |
| 5 | 无接口限流 | **Redis 令牌桶**（Lua 实现） | 抵御突发流量 |
| 6 | 无压测脚本 | **JMeter 压测计划 + 指标统计脚本** | 并发 / 平均 RT / P95 / 错误率 / DB 写入压力 |
| 7 | Spring Boot 2.x + Kafka | Spring Boot 3.2 + Java 17 | 升级到 JDK 17 |

## 接口

| 方法 | 路径 | 说明 |
|---|---|---|
| POST | `/seckill/{goodsId}?userId=xxx` | 秒杀下单（返回 code：0 成功排队 / 1 售罄 / 2 重复 / 3 限流 / 4 未初始化 / 5 系统繁忙） |
| GET | `/seckill/stock/{goodsId}` | Redis 当前库存 |
| GET | `/seckill/orders/count` | 数据库订单数 |
| POST | `/seckill/reset?goodsId=1&stock=1000000` | 重置订单与库存（压测前用） |

## 本地运行

依赖：JDK 17、Maven、MySQL 8、Redis、RabbitMQ（默认端口 3306/3307、6379、5672）。

```bash
# 1. 建库
mysql -h127.0.0.1 -P3307 -uroot -e "CREATE DATABASE IF NOT EXISTS seckill DEFAULT CHARSET utf8mb4"
# 2. 打包
mvn -q package -DskipTests
# 3. 启动
java -jar target/seckill-system-1.0.0.jar
```

表结构与初始数据由 `schema.sql` / `data.sql` 自动初始化。

## 压测

```bash
# 重置库存（100 万，避免售罄影响吞吐统计）
curl -X POST "http://127.0.0.1:8080/seckill/reset?goodsId=1&stock=1000000"
# 200 / 500 / 1000 并发，各 30s
python bench/run_bench.py
```

### 本机实测结果（2026-12-04，JMeter 与被测服务同机）

| 并发 | 样本数 | TPS | 平均 RT | P95 | 错误率 | 订单数 | MySQL 写入行/秒 |
|---:|---:|---:|---:|---:|---:|---:|---:|
| 200 | 37914 | 1137 | 146 ms | 409 ms | 0% | 37901 | 1136.8 |
| 500 | 37167 | 1109 | 374 ms | 849 ms | 0% | 37000 | 1104.1 |
| 1000 | 43491 | 1285 | 651 ms | 1054 ms | 0% | 43303 | 1279.7 |

详细环境与口径见 `bench/REPORT.md`；JSON 见 `bench/result.json`。

## 说明

- 本项目为学习/求职作品，参考了上述 MIT 项目并重写核心链路；不包含参考项目的任何原始代码。
- `guest/guest` 仅用于本地 RabbitMQ 默认账号，生产请使用独立账号并开启 TLS。

## 同仓库其他项目

- exam-system/：在线考试与智能组卷平台（Spring Boot 3 + Spring Security/JWT + MyBatis-Plus + MySQL + Redis + RabbitMQ + Redisson），
  含组卷、开考（Redis 试卷快照）、交卷防重（Redisson + 唯一索引）、RabbitMQ 异步判卷、成绩查询；启动后自动初始化账号与示例题。
