"""Scope offline review materials without changing the candidate or label format."""
import argparse
from hashlib import sha256
import json
from pathlib import Path

import tool
from tool import require

LEVELS = ("EASY", "MEDIUM", "HARD")


def assignment(data, kind, values):
    problems, samples = data["problems"], data["samples"]
    if kind == "pilot":
        require(type(values) is int and values >= 0, "种子须为非负整数")
        def rank(pid):
            return sha256(f"{data['datasetSha256']}:{values}:{pid}".encode()).digest()
        groups = [[i for i, p in problems.items() if p["difficulty"] == level] for level in LEVELS]
        require(all(groups), "试标需要简单、中等和困难题")
        pids = sorted(min(group, key=rank) for group in groups)
    else:
        require(kind in ("problems", "samples") and isinstance(values, list) and values
                and all(type(i) is int for i in values) and len(set(values)) == len(values),
                "请提供非空且无重复的整数编号")
        require(set(values) <= (samples.keys() if kind == "samples" else problems.keys()), "含未知编号")
        pids = sorted({samples[i]["problemId"] for i in values}) if kind == "samples" else sorted(values)
        values = sorted(values)
    ids = values if kind == "samples" else sorted(i for i, s in samples.items() if s["problemId"] in pids)
    return dict(format="review-pack-v1", datasetSha256=data["datasetSha256"], selection=kind,
                value=values, problemIds=pids, sampleIds=ids)


def create(data, plan, dest):
    ids = plan["sampleIds"]
    scoped = dict(data, assignment=plan,
                  problems={i: data["problems"][i] for i in plan["problemIds"]},
                  samples={i: data["samples"][i] for i in ids},
                  facts={i: data["facts"][i] for i in ids})
    dest.mkdir(mode=0o700, parents=True, exist_ok=False)
    with (dest / "assignment.json").open("x", encoding="utf-8", newline="\n") as f:
        json.dump(plan, f, indent=2, sort_keys=True)
    tool.review(scoped, dest / "review.html")
    print(f"题号 {plan['problemIds']}，共 {len(ids)} 份；未生成标注。")


def check(data, path, packet):
    plan = tool.read(path)
    expected = assignment(data, plan["selection"], plan["value"])
    require(json.dumps(plan, sort_keys=True) == json.dumps(expected, sort_keys=True),
            "分工清单与候选版本或选取规则不符")
    rows = tool.annotations(data, [packet])
    target = set(plan["sampleIds"])
    require(target == rows.keys(), f"缺少编号 {sorted(target - rows.keys())}；范围外编号 {sorted(rows.keys() - target)}")
    print(f"分工范围校验通过：{len(rows)} 份。独立性及结论仍需人工核对。")


def main():
    cli = argparse.ArgumentParser(description=__doc__)
    commands = cli.add_subparsers(dest="command", required=True)
    build = commands.add_parser("create", help="生成仅含指定材料的离线标注页")
    select = build.add_mutually_exclusive_group(required=True)
    select.add_argument("--pilot", type=int, metavar="SEED", help="指定种子，每档难度选一整题")
    select.add_argument("--problems", nargs="+", type=int, help="整题分工的题号")
    select.add_argument("--samples", nargs="+", type=int, help="第三人复核的样本号")
    build.add_argument("--out", type=Path, required=True, help="新建目录")
    verify = commands.add_parser("check", help="核对单份回收包是否恰好覆盖该分工")
    verify.add_argument("manifest", type=Path)
    verify.add_argument("packet", type=Path)
    args = cli.parse_args()
    try:
        data = tool.load()
        if args.command == "check":
            check(data, args.manifest, args.packet)
        else:
            kind = next(k for k in ("pilot", "problems", "samples") if getattr(args, k) is not None)
            create(data, assignment(data, kind, getattr(args, kind)), args.out)
    except (ValueError, TypeError, KeyError, OSError, AttributeError) as err:
        cli.error(str(err))


if __name__ == "__main__":
    main()
