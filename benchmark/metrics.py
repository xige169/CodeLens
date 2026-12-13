"""Metrics for one immutable experiment plan, after choosing the last attempt per slot."""
from collections import Counter, defaultdict
from itertools import combinations
import math
import statistics

from tool import require

FIELDS = ("correctness", "boundary", "logic", "quality")
SCOPES = {**{f: (f,) for f in FIELDS}, "rule70": FIELDS[:2], "totalScore": FIELDS}
RATINGS = ("reasonCorrectness", "evidenceMatch", "accuracy", "specificity", "actionability", "clarity")


def divide(a, b):
    return round(a / b, 6) if b else None


def avg(numbers):
    return divide(sum(numbers), len(numbers))


def points(scores, scope):
    values = [scores.get(field) for field in SCOPES[scope]]
    if any(value is None for value in values):
        return None
    return round(sum(values), 2)


def numeric(rows, eligible, scope, weights):
    result = {}
    for sid in sorted(eligible & rows.keys()):
        row = rows[sid]
        if row["simulated"] or row["status"] not in ("COMPLETED", "PARTIAL"):
            continue
        if row["status"] == "PARTIAL" and scope not in ("correctness", "boundary", "rule70"):
            continue
        for key, value in row["scores"].items():
            require(key in weights and (value is None or (type(value) in (float, int) and 0 <= value <= weights[key])),
                    f"{sid} 评测结果分数无效")
        value = points(row["scores"], scope)
        if value is not None:
            result[sid] = value
    return result


def score_error(predicted, expected, common, tolerance):
    diffs = [abs(predicted[i] - expected[i]) for i in sorted(common)]
    return dict(n=len(diffs), mae=avg(diffs), rmse=round(math.sqrt(statistics.mean(x*x for x in diffs)), 6)
                if diffs else None, withinTolerance=divide(sum(d <= tolerance + 1e-9 for d in diffs), len(diffs)))


def stability(rounds, cohort=None):
    if len(rounds) < 2:
        return None
    ids = set.intersection(*(set(values) for values in rounds))
    if cohort is not None:
        ids &= cohort
    sd, delta = [], []
    for sid in sorted(ids):
        values = [scores[sid] for scores in rounds]
        sd.append(statistics.pstdev(values))
        delta.append(statistics.mean(abs(a-b) for a, b in combinations(values, 2)))
    return dict(n=len(ids), meanStdDev=avg(sd), meanPairwiseAbsoluteDifference=avg(delta))


def secondary(tags):
    return {t["subtype"] for t in tags if t["verificationStatus"] != "POTENTIAL"}


def binary(tp, fp, fn, tn):
    return dict(tp=tp, fp=fp, fn=fn, tn=tn, precision=divide(tp, tp+fp), recall=divide(tp, tp+fn),
                f1=divide(2*tp, 2*tp+fp+fn), fpr=divide(fp, fp+tn), fnr=divide(fn, tp+fn))


def classification(predictions, labels, ids, categories):
    matrix = defaultdict(Counter)
    totals = Counter()
    actual, predicted, hits = Counter(), Counter(), Counter()
    for sid in sorted(ids):
        primary, *extra = predictions[sid]
        gold = labels[sid]
        truth = gold["primaryError"]["category"]
        guess = primary["category"]
        require(truth in categories and guess in categories, f"{sid} 未知主错误类型")
        # Detecting an error and correctly naming its cause are separate questions.
        totals[truth != "NO_ERROR", guess != "NO_ERROR"] += 1
        matrix[truth][guess] += 1
        totals["hits"] += int(truth == guess)
        a, b = secondary(gold["secondaryErrors"]), secondary(extra)
        actual.update(a)
        predicted.update(b)
        hits.update(a & b)
    scores = {}
    for key in sorted(k for group in categories.values() for k in group["subtypes"] if k != "NONE"):
        tp = hits[key]
        fp, fn = predicted[key]-tp, actual[key]-tp
        tn = len(ids)-tp-fp-fn
        scores[key] = binary(tp, fp, fn, tn)
    return dict(n=len(ids), primaryAccuracy=divide(totals["hits"], len(ids)),
                errorDetection=binary(totals[True, True], totals[False, True],
                                      totals[True, False], totals[False, False]),
                confusion={k: dict(v) for k, v in matrix.items()}, secondary=scores)


def coverage(n, eligible, total):
    return dict(valid=n, eligiblePercent=divide(n*100, eligible), allPercent=divide(n*100, total))


def evidence_counts(data):
    """Count each measured program once, independent of strategy and repeat count."""
    counts = Counter()
    for sid, sample in data["samples"].items():
        fact = data["facts"][sid]
        if fact["compileFailed"]:
            continue
        cases = data["problems"][sample["problemId"]]["cases"]
        failed = {t["kind"] for t, trial in zip(cases, fact["cases"], strict=True) if trial["verdict"] != "AC"}
        if not failed:
            counts["allPassed"] += 1
        elif len(failed) == 2:
            counts["bothFailed"] += 1
        else:
            counts["normalOnlyFailed" if "NORMAL" in failed else "boundaryOnlyFailed"] += 1
        if all(t["verdict"] != "AC" for t in fact["cases"]):
            counts["validZero"] += 1
    return counts


def summarize(config, latest, data, labels, ratings=None):
    samples = set(data["samples"])
    eligible = {i for i in samples if not data["facts"][i]["compileFailed"]}
    standards = data["standards"]
    strategies = config["strategies"]
    result = dict(N=len(samples), N_CE=len(samples)-len(eligible), N_eligible=len(eligible), N_diag=len(labels),
                  rounds=[], stability={}, pairedStability={}, evidence=evidence_counts(data), verdicts=dict(Counter(
                      "CE" if f["compileFailed"] else next((c["verdict"] for c in f["cases"]
                                                            if c["verdict"] != "AC"), "AC")
                      for f in data["facts"].values())))
    history = {s: defaultdict(list) for s in strategies}
    for number in range(1, config["rounds"]+1):
        groups, measures, diagnoses = {}, {}, {}
        for strategy in strategies:
            rows = {sid: latest[strategy, number, sid] for sid in samples if (strategy, number, sid) in latest}
            simulated = strategy != "TRADITIONAL" and config["worker"]["mode"] == "REHEARSAL"
            prior = Counter()
            for row in rows.values():
                prior.update(row.get("priorFailures", {}))
            group = groups[strategy] = dict(
                missing=len(samples)-len(rows), statuses=dict(Counter(r["status"] for r in rows.values())),
                calls=dict(Counter(r["callStatus"] for r in rows.values())),
                retries=sum(r["attempt"]-1 for r in rows.values()), priorFailures=dict(prior), simulated=simulated,
                excludedSimulated=sum(r["simulated"] for r in rows.values()))
            if simulated:
                continue
            # A rule-only result has no 100-point score. Never pad missing dimensions with zero.
            scopes = ("correctness", "boundary", "rule70") if strategy == "TRADITIONAL" else SCOPES
            values = measures[strategy] = {}
            for scope in scopes:
                values[scope] = numeric(rows, eligible, scope, standards["weights"])
                history[strategy][scope].append(values[scope])
            group["ruleCoverage"] = coverage(len(values["rule70"]), len(eligible), len(samples))
            group["meanScores"] = {scope: avg(list(points_by_id.values())) for scope, points_by_id in values.items()}
            group["coverage"] = (coverage(len(values["totalScore"]), len(eligible), len(samples))
                                 if "totalScore" in values else None)
            tags = diagnoses[strategy] = {i: r["tags"] for i, r in rows.items() if i in labels and not r["simulated"]
                                          and r["status"] == "COMPLETED" and r["tags"]}
            group["N_diagValid"] = len(tags)
            if labels:
                group["diagnosis"] = classification(tags, labels, set(tags), standards["categories"])
                scores = (ratings or {}).get((strategy, number), [])
                group["qualityRatings"] = {key: dict(n=len(observed), mean=avg(observed)) for key in RATINGS
                                           if (observed := [r[key] for r in scores if r.get(key) is not None])}
        common_scores, common_diag = {}, {}
        if labels:
            for scope in SCOPES:
                capable = {s: m[scope] for s, m in measures.items() if scope in m}
                if not capable:
                    continue
                common = set.intersection(*(set(s) for s in capable.values()))
                expected = {sid: points(labels[sid]["scores"], scope) for sid in common}
                common_scores[scope] = {s: score_error(values, expected, common, config["tolerance"])
                                        for s, values in capable.items()}
            common = set.intersection(*(set(tags) for tags in diagnoses.values()))
            common_diag = {s: classification(tags, labels, common, standards["categories"])
                           for s, tags in diagnoses.items()}
        result["rounds"].append(dict(round=number, groups=groups, pairedScores=common_scores,
                                     pairedDiagnosis=common_diag))
    for s, scopes in history.items():
        if scopes:
            result["stability"][s] = {key: stability(values) for key, values in scopes.items()}
    if config["rounds"] > 1:
        for scope in SCOPES:
            capable = {s: series[scope] for s, series in history.items() if scope in series}
            if len(capable) < 2:
                continue
            # Fix one cohort across all capable methods AND rounds, not a new one each round.
            common = set.intersection(*(set(rows) for rounds in capable.values() for rows in rounds))
            result["pairedStability"][scope] = {s: stability(series, common) for s, series in capable.items()}
    return result
