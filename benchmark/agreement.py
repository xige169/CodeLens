"""Audit two independent offline reviews. Never writes labels or selects a winner."""
import argparse
from collections import Counter
from hashlib import sha256
import json
from pathlib import Path
import unicodedata

import tool
from tool import require


def packet(data, path):
    raw = path.read_bytes()
    rows = {}
    tool.add_packet(data, tool.parse(raw.decode("utf-8")), path, rows)
    require(rows, f"{path} 没有已确认的标注")
    reviewer = next(iter(rows.values()))["reviewer"]
    return unicodedata.normalize("NFKC", reviewer).strip().casefold(), rows, sha256(raw).hexdigest()


def agreement(pairs):
    """Unweighted Cohen's kappa; compute using integer counts until division."""
    n = len(pairs)
    left = Counter(a for a, _ in pairs)
    right = Counter(b for _, b in pairs)
    matched = sum(a == b for a, b in pairs)
    chance = sum(count * right[key] for key, count in left.items())
    return dict(n=n, matched=matched, rate=matched / n if n else None,
                kappa=(matched * n - chance) / (n * n - chance) if n * n != chance else None)


def diagnosis(tag):
    return (tag["category"], tag["subtype"], tag["verificationStatus"],
            tag["startLine"], tag["endLine"], frozenset(tag["caseIds"]))


def compare(data, left, right, third=None):
    a, first, a_hash = packet(data, left)
    b, second, b_hash = packet(data, right)
    require(a != b, "双评需不同标注人代号")
    paired = first.keys() & second.keys()
    require(paired, "没有共同标注的样本；请使用标注范围重叠的两份独立标注包")
    hashes = dict(left=a_hash, right=b_hash)
    pairs, compiled_pairs, differences = [], [], []
    gaps = {key: [] for key in data["standards"]["metrics"]}
    for sid in sorted(paired):
        x, y = first[sid], second[sid]
        p, q = x["primaryError"], y["primaryError"]
        pairs.append((p["category"], q["category"]))
        fields = []
        if diagnosis(p) != diagnosis(q):
            fields.append("primaryError")
        if set(map(diagnosis, x["secondaryErrors"])) != set(map(diagnosis, y["secondaryErrors"])):
            fields.append("secondaryErrors")
        if not data["facts"][sid]["compileFailed"]:
            compiled_pairs.append(pairs[-1])
            for key in gaps:
                delta = abs(x["marks"][key] - y["marks"][key])
                gaps[key].append(delta)
                if delta:
                    fields.append("marks." + key)
        if fields:
            differences.append(dict(sampleId=sid, problemId=data["samples"][sid]["problemId"], fields=fields))
    conflicts = {item["sampleId"] for item in differences}
    if third is not None:
        c, decisions, hashes["third"] = packet(data, third)
        require(c not in (a, b), "复核人必须与两位标注人不同")
        require(decisions.keys() == conflicts, "复核包必须恰好覆盖分歧样本，不应包含未双评或无分歧样本")
    return dict(
        state="REVIEW_AUDIT_ONLY", datasetSha256=data["datasetSha256"], packetSha256=hashes,
        candidateCount=len(data["samples"]), pairedCount=len(paired),
        leftOnly=sorted(first.keys() - second.keys()), rightOnly=sorted(second.keys() - first.keys()),
        neither=sorted(data["samples"].keys() - first.keys() - second.keys()),
        primaryCategory=agreement(pairs), compiledPrimaryCategory=agreement(compiled_pairs),
        marks={key: dict(n=len(vals), different=sum(v != 0 for v in vals),
                         meanAbsoluteDifference=sum(vals) / len(vals) if vals else None)
               for key, vals in gaps.items()},
        disagreements=differences, awaitingThirdReview=sorted(conflicts) if third is None else [],
    )


def main():
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("left", type=Path)
    cli.add_argument("right", type=Path)
    cli.add_argument("--third", type=Path, help="第三人独立复核包，仅限全部分歧样本")
    cli.add_argument("--output", type=Path, required=True, help="另存审计报告，不覆盖历史文件")
    args = cli.parse_args()
    try:
        report = compare(tool.load(), args.left, args.right, args.third)
        payload = json.dumps(report, ensure_ascii=False, indent=2, sort_keys=True, allow_nan=False)
        args.output.parent.mkdir(parents=True, exist_ok=True)
        with args.output.open("x", encoding="utf-8", newline="\n") as output:
            output.write(payload + "\n")
        print(f"双评 {report['pairedCount']}/{report['candidateCount']}，"
              f"结构化分歧 {len(report['disagreements'])}，待第三人复核 {len(report['awaitingThirdReview'])}。"
              "仅供核对，不是冻结标注。")
    except (ValueError, KeyError, TypeError, OSError, AttributeError) as err:
        cli.error(str(err))


if __name__ == "__main__":
    main()
