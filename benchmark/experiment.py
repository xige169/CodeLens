"""Batch C++17 benchmark runner. Only an explicit online run can contact a model."""
import argparse
import contextlib
import datetime
from collections import Counter
from hashlib import sha256
import json
import math
import os
from pathlib import Path
import subprocess
import uuid
import zipfile

import tool
from tool import require

JAR = tool.ROOT.parent / "backend/target/backend-1.0.0.jar"
STRATEGIES = ("TRADITIONAL", "LLM_ONLY", "RULE_LLM")
PROBLEM_FIELDS = ("title", "description", "difficulty", "inputSpec", "outputSpec", "timeLimitMs", "memoryMb")


def load_data(release):
    data = tool.load(release or tool.DATA)
    if release is None:
        return data, {}, None
    meta = tool.read(release / "release.json")
    require(meta["state"] == "FROZEN" and meta["datasetSha256"] == data["datasetSha256"]
            and meta["humanLabels"] == len(data["samples"]), "需要与样本对应的完整冻结包")
    require(meta["sha256"] == {k: tool.digest(release / k) for k in ("labels.jsonl", "coverage.json")},
            "冻结包散列不匹配")
    labels = tool.index(map(tool.parse, (release / "labels.jsonl").read_text(encoding="utf-8").splitlines()), "sampleId")
    coverage = tool.index(tool.read(release / "coverage.json"), "id")
    require(labels.keys() == coverage.keys() == data["samples"].keys(), "标注和覆盖率清单必须覆盖全部样本")
    for sid, row in labels.items():
        require(coverage[sid]["compileFailed"] is data["facts"][sid]["compileFailed"]
                and coverage[sid]["diagnosticLabel"] is True and tool.text(row["reviewer"]), f"{sid} 资格或标注缺失")
        tool.validate_entry(data, {k: v for k, v in row.items() if k not in ("scores", "reviewer")})
        require(row["scores"] == tool.scores(data, sid, row["marks"]), f"{sid} 人工成绩不一致")
    return data, labels, tool.digest(release / "release.json")


def job(data, run_id, strategy, number, sid, attempt):
    s = data["samples"][sid]
    p = data["problems"][s["problemId"]]
    payload = dict(runId=run_id, datasetSha256=data["datasetSha256"], round=number, strategy=strategy,
                   sampleId=sid, attempt=attempt, problem={k: p[k] for k in PROBLEM_FIELDS},
                   reference=p["referenceCode"], source=s["sourceCode"])
    if strategy != "LLM_ONLY":
        f = data["facts"][sid]
        payload["cases"] = [dict(case, problemId=p["id"]) for case in p["cases"]]
        payload["evidence"] = {k: f[k] for k in ("compileFailed", "compileLog", "cases")}
    return payload


def worker_hash():
    # Archive timestamps change on repackaging. Hash executable content, not the zip envelope.
    h = sha256()
    with zipfile.ZipFile(JAR) as archive:
        for name in sorted(n for n in archive.namelist() if n.startswith("BOOT-INF/")):
            h.update(name.encode())
            h.update(sha256(archive.read(name)).digest())
    return h.hexdigest()


def receive(proc):
    line = proc.stdout.readline()
    if not line:
        raise RuntimeError("实验进程已停止，检查上方 Java 日志和数据库连接")
    return tool.parse(line)


@contextlib.contextmanager
def worker(mode):
    require(JAR.exists(), "请先运行 ./backend/mvnw -f backend/pom.xml -DskipTests package")
    java = str(Path(os.environ["JAVA_HOME"]) / "bin/java") if os.environ.get("JAVA_HOME") else "java"
    with subprocess.Popen([java, "-jar", str(JAR), "--experiment-worker", mode],
                          text=True, encoding="utf-8", stdin=subprocess.PIPE, stdout=subprocess.PIPE) as proc:
        config = receive(proc)

        def evaluate(payload):
            proc.stdin.write(json.dumps(payload, ensure_ascii=False) + "\n")
            proc.stdin.flush()
            return receive(proc)

        try:
            yield config, evaluate
        finally:
            proc.stdin.close()
            if proc.wait(timeout=75):
                raise RuntimeError("Java 实验进程退出异常，请检查最后一次调用")


def save(path, data):
    temp = path.with_suffix(".tmp")
    temp.write_text(json.dumps(data, ensure_ascii=False, indent=2, allow_nan=False)+"\n", encoding="utf-8")
    temp.replace(path)


def mode_for(args):
    if args.online:
        require(args.release and args.strategies != ["TRADITIONAL"], "在线运行必须指定冻结包和模型方案")
        require(os.getenv("LLM_MODE") == "ONLINE", "在线运行需要 LLM_MODE=ONLINE")
        return "ONLINE"
    if args.strategies == ["TRADITIONAL"]:
        return "RULES"
    require(not args.release, "正式模型实验需要显式指定 --online")
    return "REHEARSAL"


def read_run(folder, data, release_hash, *, resume=False):
    config = tool.read(folder / "run.json")
    strategies = config["strategies"]
    require(isinstance(strategies, list) and strategies and len(set(strategies)) == len(strategies)
            and set(strategies) <= set(STRATEGIES), "批次方案为空、重复或未知")
    require(type(config["rounds"]) is int and config["rounds"] > 0
            and type(config["tolerance"]) in (int, float) and math.isfinite(config["tolerance"])
            and config["tolerance"] >= 0, "批次轮次或容差无效")
    require(config["datasetSha256"] == data["datasetSha256"] and config["releaseSha256"] == release_hash,
            "运行与当前候选集或冻结包不匹配")
    expected_mode = ("RULES" if config["strategies"] == ["TRADITIONAL"]
                     else "ONLINE" if release_hash else "REHEARSAL")
    require(config["worker"]["mode"] == expected_mode, "批次模式与冻结状态不一致")
    latest = {}
    path = folder / "attempts.jsonl"
    digest = sha256()
    require(path.is_file(), "缺少 attempts.jsonl，不能把日志丢失当作未执行")
    checkpoint = None
    if resume and (folder / "summary.json").exists():
        previous = tool.read(folder / "summary.json")["config"]
        require(previous["runId"] == config["runId"], "summary.json 不属于本批次")
        checkpoint = previous["attemptsSha256"]
        require(isinstance(checkpoint, str) and len(checkpoint) == 64, "上次报告缺少有效的日志指纹")
    if resume:
        require(path.stat().st_size, "attempts.jsonl 为空，无法确认是否已执行，请核对原始日志")
    with path.open("rb") as lines:
        for index, line in enumerate(lines, 1):
            if resume:
                require(line.endswith(b"\n"), f"attempts.jsonl 第 {index} 行缺少换行，拒绝追加")
            digest.update(line)
            # An interrupted resume may have appended more complete rows since the last report.
            if checkpoint is not None and digest.hexdigest() == checkpoint:
                checkpoint = None
            try:
                r = tool.parse(line.decode("utf-8"))
            except ValueError as err:
                raise ValueError(f"attempts.jsonl 第 {index} 行无法解析，请核对中断记录") from err
            require(all(type(r[k]) is int for k in ("round", "sampleId", "attempt")),
                    f"attempts.jsonl 第 {index} 行编号不是整数")
            require(r["status"] in ("COMPLETED", "PARTIAL", "FAILED")
                    and (r["status"] != "PARTIAL" or r["strategy"] == "RULE_LLM")
                    and (r["status"] == "COMPLETED") == (r["callStatus"] in ("OK", "NOT_USED")),
                    f"attempts.jsonl 第 {index} 行任务状态与调用结果不符")
            key = r["strategy"], r["round"], r["sampleId"]
            require(r["runId"] == config["runId"] and key[0] in config["strategies"]
                    and 1 <= key[1] <= config["rounds"] and key[2] in data["samples"], "混入其他批次或未知任务")
            expected_sim = config["worker"]["mode"] == "REHEARSAL" and key[0] != "TRADITIONAL"
            require(r["simulated"] is expected_sim, "结果的模拟标志与运行模式不符")
            last = latest.get(key)
            require(r["attempt"] == (last["attempt"]+1 if last else 1)
                    or (last and r["attempt"] == last["attempt"] and last["callStatus"] == "INTERRUPTED"),
                    "尝试序号不连续或结果重复")
            # A pre-call marker and its response describe the same attempt.
            prior = Counter(last["priorFailures"] if last else {})
            if last and last["attempt"] < r["attempt"] and last["status"] != "COMPLETED":
                prior[last["callStatus"]] += 1
            r["priorFailures"] = prior
            latest[key] = r
    require(checkpoint is None, "attempts.jsonl 未保留上次报告对应的完整日志，拒绝续跑")
    # Fingerprint precisely the bytes consumed, including superseded failures and pre-call markers.
    return dict(config, attemptsSha256=digest.hexdigest()), latest


def run(args, data, release_hash):
    mode = mode_for(args)
    require(args.rounds > 0 and args.max_jobs > 0 and math.isfinite(args.tolerance)
            and args.tolerance >= 0, "轮次和任务上限须为正数，容差须为非负有限数")
    require(len(set(args.strategies)) == len(args.strategies), "方案不能重复")
    require(not args.retry_failed or args.resume, "重试必须与 --resume 一起使用")
    if not args.resume:
        require(not args.out.exists(), "批次目录已存在，请使用新目录或 --resume")
    else:
        require((args.out / "run.json").is_file(), "未找到要续跑的批次")
    with worker(mode) as (info, evaluate):
        require(info.pop("standards") == data["standards"], "后端标准或分类字典与候选版本不同")
        plan = dict(worker=info, workerSha256=worker_hash(), runnerSha256=tool.digest(Path(__file__)),
                    validatorSha256=tool.digest(tool.ROOT/"tool.py"),
                    strategies=args.strategies, rounds=args.rounds,
                    datasetSha256=data["datasetSha256"], releaseSha256=release_hash, tolerance=args.tolerance,
                    datasetVersion=data["manifest"]["version"], ruleVersion=data["standards"]["version"])
        if not args.resume:
            args.out.mkdir(parents=True, mode=0o700)
        lock = args.out / "running.lock"
        with lock.open("x") as f:
            f.write(str(os.getpid()))
        try:
            if args.resume:
                config, latest = read_run(args.out, data, release_hash, resume=True)
                require(all(config.get(k) == v for k, v in plan.items()), "配置或程序版本已变更，不能合并批次")
            else:
                config = dict(plan, runId=uuid.uuid4().hex, createdAt=datetime.datetime.now(datetime.timezone.utc).isoformat())
                save(args.out / "run.json", config)
                latest = {}
            with (args.out / "attempts.jsonl").open("r+" if args.resume else "x", encoding="utf-8", newline="\n") as stream:
                stream.seek(0, os.SEEK_END)
                execute(config, latest, data, evaluate, stream, args.retry_failed, args.max_jobs)
        finally:
            lock.unlink()


def execute(config, latest, data, evaluate, stream, retry, limit):
    def append(row):
        stream.write(json.dumps(row, ensure_ascii=False, allow_nan=False)+"\n")
        stream.flush()
        if config["worker"]["mode"] == "ONLINE":
            os.fsync(stream.fileno())

    processed = 0
    for number in range(1, config["rounds"]+1):
        for sid in sorted(data["samples"]):
            for strategy in config["strategies"]:
                last = latest.get((strategy, number, sid))
                if last and (not retry or last["status"] == "COMPLETED"):
                    continue
                if processed >= limit:
                    return
                attempt = last["attempt"]+1 if last else 1
                request = job(data, config["runId"], strategy, number, sid, attempt)
                metadata = {k: request[k] for k in ("runId", "strategy", "round", "sampleId", "attempt")}
                if config["worker"]["mode"] == "ONLINE" and strategy != "TRADITIONAL":
                    # A crash after the provider accepted a request must not silently cause another charge.
                    append(dict(metadata, status="FAILED", callStatus="INTERRUPTED", simulated=False,
                                scores={}, tags=[], feedback=None, elapsedMs=None))
                result = evaluate(request)
                # Eligibility is applied only after the blind baseline has made its prediction.
                if data["facts"][sid]["compileFailed"]:
                    result["scores"] = dict.fromkeys(result["scores"])
                append(dict(metadata, **result))
                processed += 1
                if processed % 100 == 0:
                    print(f"第 {number} 轮，累计新执行 {processed} 次", flush=True)


def main():
    cli = argparse.ArgumentParser(description=__doc__)
    sub = cli.add_subparsers(dest="action", required=True)
    batch = sub.add_parser("run", help="默认只演练，不连接在线模型")
    batch.add_argument("--rounds", type=int, default=3)
    batch.add_argument("--strategies", nargs="+", choices=STRATEGIES, default=list(STRATEGIES))
    batch.add_argument("--online", action="store_true", help="使用在线模型，需冻结包，将产生真实调用")
    batch.add_argument("--resume", action="store_true")
    batch.add_argument("--retry-failed", action="store_true")
    batch.add_argument("--max-jobs", type=int, default=2**31, help="本次最多执行的任务数，保留全部分母")
    batch.add_argument("--tolerance", type=float, default=5.0)
    report = sub.add_parser("report", help="只读现有结果并重新生成统计")
    report.add_argument("--ratings", type=Path, help="人工诊断和反馈质量评价 JSONL")
    reviews = sub.add_parser("reviews", help="从正式结果导出匿名人工质量评价材料")
    reviews.add_argument("--output", required=True, type=Path)
    for cmd in (batch, report, reviews):
        cmd.add_argument("--out", type=Path, required=True, help="独立的本地实验目录")
        cmd.add_argument("--release", type=Path, help="第三阶段冻结包目录")
    args = cli.parse_args()
    try:
        data, labels, release_hash = load_data(args.release)
        if args.action == "run":
            run(args, data, release_hash)
        config, latest = read_run(args.out, data, release_hash)
        from reporting import generate, export_reviews
        if args.action == "reviews":
            export_reviews(args.output, config, latest, data)
            return
        generate(args.out, config, latest, data, labels, getattr(args, "ratings", None))
    except (OSError, ValueError, KeyError, TypeError, RuntimeError, subprocess.SubprocessError) as err:
        cli.error(str(err))


if __name__ == "__main__":
    main()
