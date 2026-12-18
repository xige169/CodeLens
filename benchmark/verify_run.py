"""Read-only, offline reproduction check for a CodeLens experiment folder."""
import argparse
from collections import Counter
from contextlib import redirect_stdout
from hashlib import sha256
import io
import json
from pathlib import Path
import re
import tempfile
from zipfile import BadZipFile

import experiment
import reporting
import tool
from tool import require


REPORTS = ("summary.json", "report.md")
TABLES = ("confusion.csv", "secondary.csv")


def fingerprint(files):
    """Stable over a move/rename of the run folder; sensitive to exact file bytes."""
    manifest = json.dumps(files, sort_keys=True, separators=(",", ":"))
    return sha256(manifest.encode()).hexdigest()


def snapshot(folder, frozen, ratings):
    require(not (folder / "running.lock").exists(), "检测到 running.lock，请确认批次已停止后再核验")
    if not frozen:
        require(not any((folder / name).exists() for name in TABLES), "候选集目录混有正式实验表格")
    names = ("run.json", "attempts.jsonl", *REPORTS, *(TABLES if frozen else ()))
    files = {name: tool.digest(folder / name) for name in names}
    if ratings:
        files["ratings.jsonl"] = tool.digest(ratings)
    return files


def task_coverage(config, latest, sample_count):
    """Count completed task slots, not score validity or evidence of live calls."""
    strategies, rounds = config["strategies"], config["rounds"]
    by_strategy = {}
    full_sets = []
    for strategy in strategies:
        rows = [(sid, row["status"]) for (name, _, sid), row in latest.items() if name == strategy]
        statuses = Counter(status for _, status in rows)
        successes = Counter(sid for sid, status in rows if status == "COMPLETED")
        full = {sid for sid, count in successes.items() if count == rounds}
        full_sets.append(full)
        by_strategy[strategy] = dict(completed=statuses["COMPLETED"], failed=statuses["FAILED"],
                                     partial=statuses["PARTIAL"], missing=sample_count * rounds - len(rows),
                                     samplesCompletedAllRounds=len(full))
    return dict(rounds=rounds, samples=sample_count, byStrategy=by_strategy,
                samplesCompletedAcrossPlan=len(set.intersection(*full_sets)))


def verify(folder, release=None, ratings=None, *, check_worker=False, require_complete=False,
           require_frozen=False, expect=None, require_comparison=False):
    require(not require_frozen or release is not None, "要求正式冻结包，请提供 --release")
    require(not ratings or release is not None, "人工评价需要冻结包")
    before = snapshot(folder, release is not None, ratings)
    signature = fingerprint(before)
    require(expect is None or signature == expect, "批次文件指纹与留存值不同")
    data, labels, release_hash = experiment.load_data(release)
    config, latest = experiment.read_run(folder, data, release_hash)
    require(config["datasetVersion"] == data["manifest"]["version"]
            and config["ruleVersion"] == data["standards"]["version"], "数据版本或规则版本不匹配")
    require(config["runnerSha256"] == tool.digest(tool.ROOT / "experiment.py")
            and config["validatorSha256"] == tool.digest(tool.ROOT / "tool.py"),
            "批次使用的运行器或校验脚本不同，请切回当时的版本")
    require(config["attemptsSha256"] == before["attempts.jsonl"], "尝试日志在核验过程中发生变化")
    require(re.fullmatch(r"[0-9a-f]{64}", config["workerSha256"]), "无效的工作程序指纹")
    if check_worker:
        require(config["workerSha256"] == experiment.worker_hash(), "本地后端 JAR 与批次不匹配")
    recorded = tool.read(folder / "summary.json")
    require(recorded["ratingsSha256"] == before.get("ratings.jsonl"),
            "人工评价文件与报告不匹配，请核对 --ratings")
    require(recorded["metricsSha256"] == tool.digest(tool.ROOT / "metrics.py")
            and recorded["reportingSha256"] == tool.digest(tool.ROOT / "reporting.py"),
            "统计实现已变更，请切回报告生成时的版本")
    # report normally overwrites the given destination. Always replay elsewhere.
    with tempfile.TemporaryDirectory() as temporary, redirect_stdout(io.StringIO()):
        replay = Path(temporary)
        reporting.generate(replay, config, latest, data, labels, ratings)
        for path in replay.iterdir():
            require(before.get(path.name) == tool.digest(path), f"{path.name} 与离线复算不一致")
        require({p.name for p in replay.iterdir()} == set(REPORTS + (TABLES if labels else ())),
                "复算产物不完整")
    require(snapshot(folder, release is not None, ratings) == before, "核验期间文件发生变化，请稍后重试")
    planned = len(config["strategies"]) * config["rounds"] * len(data["samples"])
    missing = planned - len(latest)
    partial = sum(row["status"] == "PARTIAL" for row in latest.values())
    failed = sum(row["status"] == "FAILED" for row in latest.values())
    interrupted = sum(row["callStatus"] == "INTERRUPTED" for row in latest.values())
    complete = not (missing or failed or partial)
    coverage = task_coverage(config, latest, len(data["samples"]))
    if require_comparison:
        absent = sorted(set(experiment.STRATEGIES) - set(config["strategies"]))
        require(not absent, f"对比计划缺少方案：{', '.join(absent)}")
        require(config["rounds"] >= 2, "重复对比至少需要两轮")
    require(not (require_complete or require_comparison) or complete,
            f"批次未完整成功：未执行 {missing}、部分完成 {partial}、失败 {failed}（含中断 {interrupted}）")
    return dict(state="REPLAY_VERIFIED", mode=config["worker"]["mode"], frozen=bool(release_hash),
                origin=data["manifest"]["origin"], workerChecked=check_worker,
                taskCoverage=coverage, planned=planned, completed=len(latest) - partial - failed, missing=missing,
                partial=partial, failed=failed, interrupted=interrupted, allTasksCompleted=complete,
                simulated=sum(row["simulated"] for row in latest.values()), files=before,
                bundleSha256=signature)


def main():
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("--out", type=Path, required=True, help="已有实验目录；只读，不覆盖报告")
    cli.add_argument("--release", type=Path, help="原始冻结包（正式实验必需）")
    cli.add_argument("--ratings", type=Path, help="生成报告时使用的人工质量评价 JSONL")
    cli.add_argument("--check-worker", action="store_true", help="同时核对本地后端 JAR 内容，不启动 Java")
    cli.add_argument("--require-complete", action="store_true", help="拒绝缺失、部分完成或失败的任务")
    cli.add_argument("--require-comparison", action="store_true",
                     help="要求三种方案、至少两轮且任务全部成功（演练也可通过；正式实验另加 --require-frozen）")
    cli.add_argument("--require-frozen", action="store_true", help="拒绝未冻结的候选集")
    cli.add_argument("--expect", help="与此前另存的 bundleSha256 比较")
    args = cli.parse_args()
    try:
        result = verify(args.out, args.release, args.ratings, check_worker=args.check_worker,
                        require_complete=args.require_complete, require_frozen=args.require_frozen,
                        expect=args.expect, require_comparison=args.require_comparison)
        print(json.dumps(result, ensure_ascii=False, indent=2))
    except (OSError, ValueError, KeyError, TypeError, AttributeError, IndexError, ArithmeticError,
            BadZipFile) as error:
        cli.error(str(error))


if __name__ == "__main__":
    main()
