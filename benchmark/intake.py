"""Offline metadata preflight for a possible new benchmark, not an importer."""
import argparse
from collections import Counter
from hashlib import sha256
import json
from pathlib import Path
import re

from tool import DATA, parse, require


KIND = ("STUDENT", "COMPETITION", "SYNTHETIC")
USES = ("localStudy", "providerTransfer", "redistribution")
DECISIONS = ("PENDING", "DENIED", "GRANTED")


def fields(record, expected):
    require(type(record) is dict and set(record) == set(expected.split()), "记录字段不匹配；禁止加入源码、身份或标注")


def token(value):
    # These are opaque registry keys, not URLs, file paths or human identities.
    return type(value) is str and re.fullmatch(r"[A-Z][A-Z0-9_-]{0,47}", value)


def digest(value):
    return type(value) is str and re.fullmatch(r"[a-f0-9]{64}", value) and len(set(value)) > 1


def rights(record):
    fields(record, "id kind version basis proofSha256 attributionRef localStudy providerTransfer redistribution")
    require(token(record["id"]) and token(record["version"]), "来源或版本代号无效")
    require(record["kind"] in KIND, "来源类型错误")
    require(all(record[key] in DECISIONS for key in USES), "用途须逐项声明")
    require(record["basis"] in ("LICENSE", "PERMISSION", "PENDING"), "依据无效")
    proof = record["proofSha256"]
    require(proof is None or digest(proof), "凭据包指纹无效")
    credit = record["attributionRef"]
    require(credit is None or token(credit), "归属记录代号无效")
    if any(record[key] == "GRANTED" for key in USES):
        require(proof and credit and record["basis"] != "PENDING", "已批准的用途缺少凭据、归属或授权依据")
        if record["kind"] == "STUDENT":
            require(record["basis"] == "PERMISSION", "学生样本须有单独的授权依据")
    if any(record[key] == "GRANTED" for key in USES[1:]):
        require(record["localStudy"] == "GRANTED", "本地研究尚未获准，不能列为可外发或发布")


def summary(raw):
    registry = parse(raw.decode("utf-8"))
    fields(registry, "format sources candidates")
    require(registry["format"] == "codelens-intake-v1", "登记表格式错误")
    require(type(registry["sources"]) is list and registry["sources"], "缺少来源")
    require(type(registry["candidates"]) is list and registry["candidates"], "缺少候选元数据")
    sources = {}
    for source in registry["sources"]:
        rights(source)
        require(source["id"] not in sources, "重复来源")
        sources[source["id"]] = source

    # Only consult existing evidence hashes; never parse private submissions.
    synthetic = {parse(line)["sourceSha256"] for line in
                 (DATA / "evidence.jsonl").read_text(encoding="utf-8").splitlines()}
    counts = Counter()
    identities, hashes = set(), set()
    coverage = {use: Counter() for use in USES}
    for row in registry["candidates"]:
        fields(row, "problemKey statementSource submissionSource recordKey sourceSha256 deidentified")
        require(token(row["problemKey"]) and token(row["recordKey"]), "匿名题目或样本代号错误")
        keys = (row["statementSource"], row["submissionSource"])
        require(all(token(s) and s in sources for s in keys), "题目或提交引用了未知来源")
        identity = (row["submissionSource"], row["recordKey"])
        require(identity not in identities, "来源记录重复")
        identities.add(identity)
        fingerprint = row["sourceSha256"]
        require(digest(fingerprint) and fingerprint not in hashes, "源码指纹无效或重复")
        hashes.add(fingerprint)
        require(type(row["deidentified"]) is bool, "须明确声明去标识状态")
        kind = sources[row["submissionSource"]]["kind"]
        require(fingerprint not in synthetic or kind == "SYNTHETIC", "现有合成样本不能声明为真实来源")
        counts[kind] += 1
        if kind != "STUDENT" or not row["deidentified"]:
            continue
        for use in USES:
            if all(sources[s][use] == "GRANTED" for s in keys):
                coverage[use][row["problemKey"]] += 1
    return dict(state="METADATA_ONLY", registrySha256=sha256(raw).hexdigest(),
                declaredOrigins={kind: counts[kind] for kind in KIND},
                studentReviewPool={use: dict(records=sum(per_problem.values()),
                                             problems=len(per_problem),
                                             problemsWithAtLeastTen=sum(n >= 10 for n in per_problem.values()))
                                   for use, per_problem in coverage.items()})


def main():
    command = argparse.ArgumentParser(description=__doc__)
    command.add_argument("registry", type=Path, help="仅含匿名元数据的本地 JSON 登记表")
    command.add_argument("--expect", help="另行留存的登记表 SHA-256")
    args = command.parse_args()
    try:
        result = summary(args.registry.read_bytes())
        require(args.expect is None or args.expect == result["registrySha256"], "登记表指纹与留存值不匹配")
        print(json.dumps(result, indent=2, sort_keys=True))
    except (OSError, UnicodeError, json.JSONDecodeError, RecursionError):
        command.exit(1, "无法读取登记表或 JSON 格式无效。\n")
    except ValueError as error:
        command.exit(1, f"登记表未通过：{error}\n")


if __name__ == "__main__":
    main()
