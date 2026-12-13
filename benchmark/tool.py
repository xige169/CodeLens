"""Check the candidate, prepare offline annotation and publish reviewed labels."""
import argparse
from collections import Counter
from decimal import Decimal, ROUND_HALF_UP
from hashlib import sha256
import json
from pathlib import Path
import shutil
import tempfile

ROOT = Path(__file__).resolve().parent
DATA = ROOT / "v1"
FILES = ("problems.json", "samples.jsonl", "evidence.jsonl", "standards.json")


def require(ok, message):
    if not ok:
        raise ValueError(message)


def digest(path):
    return sha256(path.read_bytes()).hexdigest()


def distinct(pairs):
    obj = dict(pairs)
    require(len(obj) == len(pairs), "JSON 包含重复键")
    return obj


def parse(text):
    return json.loads(text, object_pairs_hook=distinct)


def read(path):
    return parse(path.read_text(encoding="utf-8"))


def index(rows, key):
    result = {}
    for row in rows:
        i = row[key]
        require(type(i) is int and i > 0 and i not in result, f"{key} 无效或重复：{i}")
        result[i] = row
    return result


def load(folder=DATA):
    manifest = read(folder / "manifest.json")
    require(manifest["state"] == "AWAITING_HUMAN_REVIEW" and manifest["origin"] == "SYNTHETIC", "候选状态错误")
    require(manifest["sha256"] == {name: digest(folder / name) for name in FILES}, "候选文件散列不匹配")
    problems = index(read(folder / "problems.json"), "id")
    require(len(problems) == len({p["title"] for p in problems.values()}) == 50, "须有 50 道不同题目")
    for p in problems.values():
        cases = p["cases"]
        index(cases, "id")
        require({t["kind"] for t in cases} == {"NORMAL", "BOUNDARY"}
                and len({t["inputData"] for t in cases}) == len(cases)
                and any(t["visible"] for t in cases) and any(not t["visible"] for t in cases),
                f"题目 {p['id']} 用例缺失或重复")
    samples, facts = [index(map(parse, (folder / f).read_text(encoding="utf-8").splitlines()), "sampleId")
                      for f in ("samples.jsonl", "evidence.jsonl")]
    require(samples.keys() == facts.keys(), "源码与编译清单的样本编号不一致")
    require(Counter(s["problemId"] for s in samples.values()) == {pid: 10 for pid in problems},
            "每题须有 10 份源码")
    hashes = set()
    for sid, s in samples.items():
        fact = facts[sid]
        src = s["sourceCode"]
        key = sha256(src.encode()).hexdigest()
        require(src.strip() and key == fact["sourceSha256"] and key not in hashes, f"{sid} 源码重复或错配")
        hashes.add(key)
        require(type(fact["compileFailed"]) is bool and fact["compileFailed"] == bool(fact["compileLog"]),
                f"{sid} 编译记录错误")
        cases = problems[s["problemId"]]["cases"]
        for test, trial in zip(cases, fact["cases"], strict=True):
            actual = trial["actualOutput"]
            status = trial["verdict"]
            if fact["compileFailed"]:
                valid = status == "NOT_RUN" and actual is None
            elif status == "TLE":
                valid = actual is None
            elif status == "RE":
                valid = isinstance(actual, str)
            else:
                match = actual.replace("\r\n", "\n").rstrip() == test["expectedOutput"].replace("\r\n", "\n").rstrip()
                valid = status == ("AC" if match else "WA")
            require(trial["caseId"] == test["id"] and valid, f"{sid} 测试证据不一致")
    ce = sum(r["compileFailed"] for r in facts.values())
    counts = dict(problems=len(problems), cases=sum(len(p["cases"]) for p in problems.values()),
                  samples=len(samples), compileErrors=ce, eligible=len(samples)-ce)
    require(counts == manifest["counts"], "清单计数与实测不符")
    return dict(datasetSha256=digest(folder / "manifest.json"), manifest=manifest, problems=problems,
                samples=samples, facts=facts, standards=read(folder / "standards.json"))


def text(value):
    return isinstance(value, str) and bool(value.strip())


def validate_tag(tag, categories, line_count, failed, ce, primary):
    require(set(tag) == {"category", "subtype", "verificationStatus", "startLine", "endLine",
                         "caseIds", "reason", "evidence", "suggestion"}, "诊断字段不完整或含未知字段")
    category, subtype = tag["category"], tag["subtype"]
    require(category in categories and subtype in categories[category]["subtypes"], "错误类别与子类型不匹配")
    status = tag["verificationStatus"]
    require(status in ("CONFIRMED", "POTENTIAL") and (not primary or status == "CONFIRMED"),
            "潜在问题不能作为主错误")
    require(text(tag["reason"]) and text(tag["evidence"]), "须提供判断理由和证据")
    if category != "NO_ERROR":
        require(text(tag["suggestion"]), "缺少修改建议")
    start, end = tag["startLine"], tag["endLine"]
    optional = category in ("NO_ERROR", "UNKNOWN_ERROR", "COMPILE_ERROR")
    require((optional and start is None and end is None) or
            (type(start) is int and type(end) is int and 1 <= start <= end <= line_count), "源码行号越界")
    ids = tag["caseIds"]
    require(isinstance(ids, list) and all(type(i) is int and i in failed for i in ids)
            and len(set(ids)) == len(ids), "只能引用本次执行失败且不重复的用例")
    if status == "POTENTIAL" or category in ("COMPILE_ERROR", "NO_ERROR", "STYLE_ERROR"):
        require(not ids, "该诊断不应绑定失败用例")
    else:
        require(ids, "已确认的执行问题须关联失败用例")
        if category == "RUNTIME_ERROR":
            require(all(failed[i] == "RE" for i in ids), "运行错误须引用 RE 用例")
        if category == "PERFORMANCE_ERROR":
            limits = {"TIME_LIMIT_EXCEEDED": "TLE", "MEMORY_LIMIT_EXCEEDED": "MLE",
                      "OUTPUT_LIMIT_EXCEEDED": "OLE"}
            require(all(failed[i] == limits[subtype] for i in ids), "资源超限类型与用例结果不符")
    if category == "NO_ERROR":
        require(primary and not ce and not failed, "无错误只能作为全部通过时的主结论")
    if category == "COMPILE_ERROR":
        require(ce, "成功编译的样本不能标注编译错误")
    if primary:
        require(ce == (category == "COMPILE_ERROR"), "主错误必须与编译状态一致")
        require(not failed or category != "STYLE_ERROR", "存在执行失败时，风格问题不能作为主错误")


def validate_entry(data, entry):
    require(set(entry) == {"sampleId", "sourceSha256", "marks", "basis", "primaryError", "secondaryErrors"}
            and isinstance(entry["secondaryErrors"], list), "标注字段不完整或含未知字段")
    sid = entry["sampleId"]
    fact, sample = data["facts"][sid], data["samples"][sid]
    require(entry["sourceSha256"] == fact["sourceSha256"], "源码版本不匹配")
    ce = fact["compileFailed"]
    metrics = data["standards"]["metrics"]
    marks = entry["marks"]
    if ce:
        require(marks is None, "编译失败不能填写分数")
    else:
        require(isinstance(marks, dict) and marks.keys() == metrics.keys() and text(entry["basis"]),
                "需填写七项评分和评分依据")
        for name, score in marks.items():
            require(type(score) is int and 0 <= score <= metrics[name]["max"], f"{name} 分数越界")
    failed = {c["caseId"]: c["verdict"] for c in fact["cases"] if c["verdict"] not in ("AC", "NOT_RUN")}
    tags = [entry["primaryError"], *entry["secondaryErrors"]]
    seen = set()
    for i, tag in enumerate(tags):
        validate_tag(tag, data["standards"]["categories"], len(sample["sourceCode"].splitlines()), failed, ce, i == 0)
        key = (tag["category"], tag["subtype"], tag["startLine"], tag["endLine"])
        require(key not in seen, "重复诊断")
        seen.add(key)
    if tags[0]["category"] == "NO_ERROR":
        require(all(t["verificationStatus"] == "POTENTIAL" for t in tags[1:]), "无错误和已确认错误互斥")
    if failed:
        def impact(tag):
            order = [i for i, n in enumerate(failed) if n in tag["caseIds"]]
            return (not order, tag["category"] == "UNKNOWN_ERROR", -len(order), min(order, default=len(failed)))
        require(impact(tags[0]) == min(map(impact, tags)), "主错误须按失败用例数量和顺序确定")


def add_packet(data, packet, path, rows):
    """Validate an already parsed packet; duplicate checks also span prior packets."""
    require(isinstance(packet, dict) and set(packet) == {"datasetSha256", "independent", "reviewer", "entries"}
            and isinstance(packet["entries"], list), f"{path} 不是标注包")
    require(packet["datasetSha256"] == data["datasetSha256"], f"{path} 候选版本不匹配")
    require(packet["independent"] is True and text(packet["reviewer"]), f"{path} 缺少独立人工标注声明或标注人")
    for entry in packet["entries"]:
        require(isinstance(entry, dict) and "sampleId" in entry, f"{path} 标注记录缺少样本编号")
        sid = entry["sampleId"]
        require(type(sid) is int and sid in data["samples"] and sid not in rows, f"未知或重复的样本 {sid}")
        try:
            validate_entry(data, entry)
        except (ValueError, KeyError, TypeError) as err:
            raise ValueError(f"{path} 样本 {sid}：{err}") from err
        rows[sid] = {**entry, "reviewer": packet["reviewer"].strip()}


def annotations(data, paths):
    rows = {}
    for path in paths:
        add_packet(data, read(path), path, rows)
    return rows


def scores(data, sid, marks):
    result = dict.fromkeys(["correctness", "boundary", "logic", "quality", "totalScore"])
    fact = data["facts"][sid]
    if fact["compileFailed"]:
        return result
    problem = data["problems"][data["samples"][sid]["problemId"]]
    rules = data["standards"]
    for dimension, kind in [("correctness", "NORMAL"), ("boundary", "BOUNDARY")]:
        passed = [c["verdict"] == "AC" for t, c in zip(problem["cases"], fact["cases"], strict=True)
                  if t["kind"] == kind]
        points = Decimal(rules["weights"][dimension] * sum(passed)) / len(passed)
        result[dimension] = float(points.quantize(Decimal("0.01"), rounding=ROUND_HALF_UP))
    for d in ("logic", "quality"):
        result[d] = sum(marks[name] for name, metric in rules["metrics"].items() if metric["dimension"] == d)
    result["totalScore"] = round(sum(v for v in result.values() if v is not None), 2)
    return result


def freeze(data, rows, dest, source=DATA):
    require(rows.keys() == data["samples"].keys(), f"仍有 {len(data['samples'])-len(rows)} 份样本未标注")
    require(not dest.exists(), "输出目录已存在，不能覆盖历史版本")
    dest.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(dir=dest.parent) as temp:
        folder = Path(temp)
        for name in (*FILES, "manifest.json"):
            shutil.copyfile(source / name, folder / name)
        require(load(folder)["datasetSha256"] == data["datasetSha256"], "冻结过程中候选集发生变化")
        coverage = []
        with (folder / "labels.jsonl").open("w", encoding="utf-8", newline="\n") as out:
            for sid in sorted(rows):
                label = {**rows[sid], "scores": scores(data, sid, rows[sid]["marks"])}
                out.write(json.dumps(label, ensure_ascii=False, sort_keys=True) + "\n")
                coverage.append(dict(id=sid, compileFailed=data["facts"][sid]["compileFailed"], diagnosticLabel=True))
        (folder / "coverage.json").write_bytes(json.dumps(coverage, indent=2).encode())
        release = dict(state="FROZEN", datasetSha256=data["datasetSha256"], humanLabels=len(rows),
                       sha256={n: digest(folder / n) for n in ("labels.jsonl", "coverage.json")})
        (folder / "release.json").write_bytes(json.dumps(release, indent=2).encode())
        folder.rename(dest)


def review(data, path):
    html = (ROOT / "review.html").read_text(encoding="utf-8")
    payload = json.dumps(data, ensure_ascii=False).replace("<", "\\u003c")
    rendered = html.replace("/*DATA*/", payload)
    path.parent.mkdir(parents=True, exist_ok=True)
    if path.exists():
        require(path.read_text(encoding="utf-8") == rendered, "已有不同内容的标注页，请用 --output 指定新路径")
    else:
        with path.open("x", encoding="utf-8") as output:
            output.write(rendered)
    print(f"请在本机浏览器打开 {path.absolute()}（含隐藏用例与参考答案）")


def main():
    cli = argparse.ArgumentParser(description=__doc__)
    commands = cli.add_subparsers(dest="command", required=True)
    commands.add_parser("review").add_argument("--output", type=Path, default=ROOT / "work/review.html")
    commands.add_parser("check").add_argument("files", nargs="*", type=Path)
    publish = commands.add_parser("freeze")
    publish.add_argument("files", nargs="+", type=Path)
    publish.add_argument("--output", type=Path, required=True)
    args = cli.parse_args()
    try:
        data = load()
        if args.command == "review":
            review(data, args.output)
            return
        rows = annotations(data, args.files)
        print(data["manifest"]["version"], data["manifest"]["counts"], f"已标注 {len(rows)}/{len(data['samples'])}")
        if args.command == "freeze":
            freeze(data, rows, args.output)
            print(f"已冻结 {args.output}")
    except (ValueError, TypeError, KeyError, OSError, AttributeError) as err:
        cli.error(str(err))


if __name__ == "__main__":
    main()
