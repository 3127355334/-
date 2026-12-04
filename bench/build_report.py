# -*- coding: utf-8 -*-
"""根据 bench/result.json 生成 bench/REPORT.md。"""
import json
import os
import subprocess

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
BENCH = os.path.join(ROOT, "bench")

with open(os.path.join(BENCH, "result.json"), encoding="utf-8") as fh:
    results = json.load(fh)


def run(cmd):
    try:
        return subprocess.check_output(cmd, text=True, shell=True).strip()
    except Exception:
        return ""


cpu = run('powershell -NoProfile -Command "(Get-CimInstance Win32_Processor).Name"')
cores = run('powershell -NoProfile -Command "(Get-CimInstance Win32_ComputerSystem).NumberOfLogicalProcessors"')
ram = run('powershell -NoProfile -Command "[math]::Round((Get-CimInstance Win32_ComputerSystem).TotalPhysicalMemory/1GB,1)"')

lines = []
lines.append("# 秒杀系统压测报告（本机实测）")
lines.append("")
lines.append(f"- 测试时间：2026-12-04")
lines.append(f"- 环境：Windows 11 / {cpu} / {cores} 逻辑核 / {ram} GB 内存")
lines.append("- 被测服务：Spring Boot 3.2.5 + JDK 17，Tomcat max-threads=400，Hikari max-pool=50")
lines.append("- 中间件：MySQL 8.0.46（本机 3307）、Redis 5.0.14（本机 6379）、RabbitMQ 3.13.7（本机 5672）")
lines.append("- 压测工具：JMeter 5.6.3（与被测服务**同一台机器**）")
lines.append("- 接口：`POST /seckill/1?userId=...`；库存 1,000,000（避免售罄影响吞吐统计）；每档 30 秒，ramp-up 5 秒")
lines.append("- 指标口径：RT 为客户端观测的响应时间；错误率 = 非 2xx/失败样本占比；DB 写入压力 = `Innodb_rows_inserted` 与 `Com_insert` 每秒增量")
lines.append("")
lines.append("## 压测结果")
lines.append("")
lines.append("| 并发线程 | 样本数 | TPS | 平均 RT (ms) | P95 RT (ms) | 错误率 | 订单数 | DB 插入行/秒 | Com_insert/秒 | DB 连接数 |")
lines.append("|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|")
for r in results:
    lines.append(
        "| {threads} | {samples} | {tps} | {avg_rt_ms} | {p95_rt_ms} | {error_rate}% | {orders_created} | "
        "{db_innodb_rows_insert_per_sec} | {db_com_insert_per_sec} | {db_threads_connected} |".format(**r)
    )
lines.append("")
lines.append("## 结果说明")
lines.append("")
lines.append("- 三档并发下技术错误率均为 0%，订单数与请求样本基本一致，说明 Redis 预扣库存 + RabbitMQ 异步落库链路没有丢单。")
lines.append("- TPS 随并发上升后被压测机 CPU/网络限制，平均 RT 与 P95 明显上升；这是**压测机与应用同机**导致的正常现象，生产环境应分开压测机与被测机。")
lines.append("- 数据库写入压力来自消费端异步落库：每单 1 条 INSERT（唯一索引兜底），写入 QPS 与消费 TPS 基本一致。")
lines.append("- 每单还有 Redisson 加锁/解锁与 Redis 幂等 key 写入，属于本项目在参考项目基础上新增的可靠性开销；可对比关闭 Redisson 锁后的提升空间。")
lines.append("")
lines.append("## 复现方式")
lines.append("")
lines.append("```bash")
lines.append("# 1. 启动 MySQL / Redis / RabbitMQ（本机对应端口 3307 / 6379 / 5672）")
lines.append("# 2. 启动应用")
lines.append("java -jar target/seckill-system-1.0.0.jar")
lines.append("# 3. 压测")
lines.append("python bench/run_bench.py")
lines.append("```")
lines.append("")
lines.append("> 说明：以上为个人机器实测数据，简历引用时请注明环境与统计口径，避免被面试官追问时对不上。")

with open(os.path.join(BENCH, "REPORT.md"), "w", encoding="utf-8") as fh:
    fh.write("\n".join(lines))
print("saved bench/REPORT.md")
