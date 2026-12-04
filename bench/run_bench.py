# -*- coding: utf-8 -*-
"""依次跑 200/500/1000 并发，统计平均 RT、P95、错误率与数据库写入压力。"""
import csv
import json
import os
import subprocess
import time
import urllib.request

BASE = "http://127.0.0.1:8080"
ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
JMETER = r"D:\HuaweiMoveData\Users\31273\Documents\deepseek-harness\default-workspace\_tools\jmeter\apache-jmeter-5.6.3\bin\jmeter.bat"
MYSQL = r"C:\Program Files\MySQL\MySQL Server 8.0\bin\mysql.exe"
OUT = os.path.join(ROOT, "bench")

def http_post(path):
    req = urllib.request.Request(BASE + path, method="POST")
    with urllib.request.urlopen(req, timeout=60) as r:
        return json.loads(r.read().decode("utf-8"))

def http_get(path):
    with urllib.request.urlopen(BASE + path, timeout=60) as r:
        return json.loads(r.read().decode("utf-8"))

def mysql_scalar(sql):
    out = subprocess.check_output([MYSQL, "--host=127.0.0.1", "--port=3307", "--user=root",
                                   "-N", "-B", "-e", sql], text=True)
    return int(out.strip() or 0)

def db_status():
    keys = {"Innodb_rows_inserted": "SHOW GLOBAL STATUS LIKE 'Innodb_rows_inserted'",
            "Com_insert": "SHOW GLOBAL STATUS LIKE 'Com_insert'",
            "Questions": "SHOW GLOBAL STATUS LIKE 'Questions'",
            "Threads_connected": "SHOW GLOBAL STATUS LIKE 'Threads_connected'"}
    result = {}
    for name, sql in keys.items():
        out = subprocess.check_output([MYSQL, "--host=127.0.0.1", "--port=3307", "--user=root",
                                       "-N", "-B", "-e", sql], text=True).strip()
        result[name] = int(out.split("\t")[-1]) if out else 0
    return result

def percentile(values, p):
    if not values:
        return 0.0
    values = sorted(values)
    k = (len(values) - 1) * p / 100.0
    f = int(k)
    c = min(f + 1, len(values) - 1)
    return values[f] + (values[c] - values[f]) * (k - f)

def run_one(threads, duration=30):
    jtl = os.path.join(OUT, f"result_{threads}.jtl")
    if os.path.exists(jtl):
        os.remove(jtl)
    http_post(f"/seckill/reset?goodsId=1&stock=1000000")
    time.sleep(1)
    before = db_status()
    cmd = [JMETER, "-n", "-t", os.path.join(OUT, "seckill.jmx"),
           f"-Jthreads={threads}", f"-Jduration={duration}", f"-Jramp=5",
           "-l", jtl]
    env = dict(os.environ)
    env["HEAP"] = "-Xms1g -Xmx3g"
    start = time.time()
    subprocess.run(cmd, cwd=OUT, env=env, check=True, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
    elapsed = time.time() - start
    time.sleep(5)
    orders = 0
    last = -1
    for _ in range(15):
        orders = http_get("/seckill/orders/count")["count"]
        if orders == last:
            break
        last = orders
        time.sleep(2)
    after = db_status()
    rows = []
    with open(jtl, newline="", encoding="utf-8") as fh:
        reader = csv.DictReader(fh)
        for row in reader:
            rows.append(row)
    total = len(rows)
    elapsed_ms = [int(r["elapsed"]) for r in rows]
    errors = sum(1 for r in rows if r.get("success", "true").lower() != "true")
    avg = sum(elapsed_ms) / total if total else 0
    p95 = percentile(elapsed_ms, 95)
    write_qps = (after["Innodb_rows_inserted"] - before["Innodb_rows_inserted"]) / max(elapsed, 1)
    insert_qps = (after["Com_insert"] - before["Com_insert"]) / max(elapsed, 1)
    return {
        "threads": threads,
        "duration_s": duration,
        "samples": total,
        "tps": round(total / max(elapsed, 1), 1),
        "avg_rt_ms": round(avg, 2),
        "p95_rt_ms": round(p95, 2),
        "error_rate": round(errors / total * 100, 2) if total else 0,
        "orders_created": orders,
        "db_innodb_rows_insert_per_sec": round(write_qps, 1),
        "db_com_insert_per_sec": round(insert_qps, 1),
        "db_threads_connected": after["Threads_connected"],
    }

def main():
    os.makedirs(OUT, exist_ok=True)
    results = []
    for threads in (200, 500, 1000):
        print(f"running {threads} threads ...", flush=True)
        results.append(run_one(threads))
        print(json.dumps(results[-1], ensure_ascii=False), flush=True)
        time.sleep(3)
    with open(os.path.join(OUT, "result.json"), "w", encoding="utf-8") as fh:
        json.dump(results, fh, ensure_ascii=False, indent=2)
    print("saved bench/result.json")

if __name__ == "__main__":
    main()
