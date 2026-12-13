"""Write aggregate reports and private, de-identified human review packets."""
from collections import defaultdict
import csv
from hashlib import sha256
import json

import tool
from metrics import RATINGS, summarize

NAMES = {"TRADITIONAL": "传统判题", "LLM_ONLY": "纯模型", "RULE_LLM": "规则与模型"}
SCOPES = {"correctness": "功能正确性", "boundary": "边界意识", "logic": "逻辑结构",
          "quality": "代码质量", "rule70": "测试项（70 分）", "totalScore": "总分（100 分）"}
RATING_NAMES = dict(zip(RATINGS, ("原因正确性", "证据匹配度", "准确性", "针对性", "可操作性", "可理解性")))


def rating_targets(config, latest):
    targets = {}
    for (strategy, number, sid), row in latest.items():
        if row["simulated"] or row["status"] != "COMPLETED" or not row["tags"]:
            continue
        key = f"{config['runId']}:{strategy}:{number}:{sid}:{row['attempt']}"
        targets[sha256(key.encode()).hexdigest()[:24]] = (strategy, number, sid)
    return targets


def export_reviews(folder, config, latest, data):
    tool.require(config["releaseSha256"], "只能为冻结实验导出人工评价材料")
    targets = rating_targets(config, latest)
    # No human gold labels, model names, strategy names or previous ratings in the packet.
    with folder.open("x", encoding="utf-8", newline="\n") as out:
        for token, key in sorted(targets.items()):
            row, sid = latest[key], key[2]
            sample = data["samples"][sid]
            tags = [{k: v for k, v in tag.items() if k not in ("source", "confidence", "verificationStatus")}
                    for tag in row["tags"] if tag["verificationStatus"] != "POTENTIAL"]
            fields = RATINGS if row["feedback"] is not None else RATINGS[:2]
            item = dict(reviewId=token, problem=data["problems"][sample["problemId"]], source=sample["sourceCode"],
                        evidence=data["facts"][sid], diagnoses=tags, feedback=row["feedback"],
                        reviewer="", ratings=dict.fromkeys(fields))
            out.write(json.dumps(item, ensure_ascii=False)+"\n")
    print(f"已导出 {len(targets)} 条待评价记录，包含参考答案和隐藏用例，请限制访问")


def read_ratings(path, config, latest):
    targets = rating_targets(config, latest)
    ratings = defaultdict(list)
    for line in path.read_text(encoding="utf-8").splitlines():
        item = tool.parse(line)
        token, scores = item["reviewId"], item["ratings"]
        tool.require(token in targets and tool.text(item["reviewer"]), "未知、过期、重复的评价或缺少评价人")
        key = targets.pop(token)
        fields = RATINGS if latest[key]["feedback"] is not None else RATINGS[:2]
        tool.require(set(scores) == set(fields) and all(type(x) is int and 1 <= x <= 5 for x in scores.values()),
                     f"{token} 评分需为 1 至 5 的整数")
        ratings[key[:2]].append(scores)
    return ratings


def show(value):
    return "—" if value is None else f"{value:.2f}"


def percent(value):
    return "—" if value is None else f"{value*100:.2f}%"


def coverage_text(c):
    if not c:
        return "—"
    percentages = ["—" if c[k] is None else f"{c[k]:.2f}%" for k in ("eligiblePercent","allPercent")]
    return f"{c['valid']} · " + " / ".join(percentages)


def markdown(config, result):
    formal = bool(config["releaseSha256"])
    report_type = "冻结数据实验" if formal else "候选集流程验证"
    evidence = result["evidence"]
    header = [
        f"# CodeLens · {report_type}", "",
        f"数据集 `{config['datasetVersion']}` · {config['rounds']} 轮 · 规则 v{config['ruleVersion']} · "
        f"提示词 v{config['worker']['promptVersion']} · 模式 `{config['worker']['mode']}`",
        "",
        f"共 {result['N']} 份合成源码（非真实学生提交），编译失败 {result['N_CE']} 份，可评分 {result['N_eligible']} 份，"
        f"有人工诊断标注 {result['N_diag']} 份。",
        "",
        "实测执行结果为 " + "、".join(f"{k} {n}" for k, n in sorted(result["verdicts"].items())) + "。",
        "",
    ]
    if not formal:
        header += ["> 候选集尚无独立人工标签。本报告只核对执行流程、覆盖率与规则计算的一致性。"
                   "模拟模型仅测试接口，全部排除在效果统计之外。", ""]
    else:
        header += [f"模型 `{config['worker']['model']}`，绝对误差容差为 {config['tolerance']:g} 分。"
                   "共同有效样本按维度、方案能力和轮次分别取交集。", ""]
    if any(g["missing"] for r in result["rounds"] for g in r["groups"].values()):
        header += ["> 当前批次尚未跑完。缺失记录已保留在覆盖率分母中。", ""]
    header += [
        "## 普通与边界用例", "",
        "下表按编译成功的源码逐份统计，每份只计一次。", "",
        "| 普通用例 | 边界全部通过 | 边界至少一例失败 |",
        "| --- | ---: | ---: |",
        f"| 全部通过 | {evidence['allPassed']} | {evidence['boundaryOnlyFailed']} |",
        f"| 至少一例失败 | {evidence['normalOnlyFailed']} | {evidence['bothFailed']} |", "",
        f"只检查普通用例会漏掉 {evidence['boundaryOnlyFailed']} 份在边界用例上失败的程序。"
        "错误原因仍需结合源码判断。"
        f"有 {evidence['validZero']} 份程序的测试项得零分，仍具备评分资格。", "",
    ]
    lines = header + ["## 任务执行", "",
        "| 轮次 | 方案 | 完成 | 部分 | 失败 | 缺失 | 额外尝试 | 模拟排除 |",
        "| ---: | --- | ---: | ---: | ---: | ---: | ---: | ---: |"]
    coverage, failures, prior, comparisons, diagnoses, ratings, detection = [], [], [], [], [], [], []
    for r in result["rounds"]:
        for strategy, group in r["groups"].items():
            name = f"| {r['round']} | {NAMES[strategy]} |"
            counts = group["statuses"]
            lines.append(f"{name} {counts.get('COMPLETED',0)} | {counts.get('PARTIAL',0)} | "
                         f"{counts.get('FAILED',0)} | {group['missing']} | {group['retries']} | {group['excludedSimulated']} |")
            for status, count in sorted(group["calls"].items()):
                if status not in ("OK", "NOT_USED"):
                    failures.append(f"- 第 {r['round']} 轮 {NAMES[strategy]} · {status} 共 {count} 次")
            for status, count in sorted(group["priorFailures"].items()):
                prior.append(f"- 第 {r['round']} 轮 {NAMES[strategy]} · {status} 共 {count} 次")
            if group["simulated"]:
                continue
            coverage.append(f"{name} {coverage_text(group['ruleCoverage'])} | {coverage_text(group['coverage'])} | "
                            f"{show(group['meanScores']['rule70'])} |")
            if formal:
                paired = r["pairedDiagnosis"][strategy]
                for population, entry in (("方案有效", group["diagnosis"]), ("共同有效", paired)):
                    d = entry["errorDetection"]
                    detection.append(f"{name} {population} | {d['fp']} / {d['fp']+d['tn']} | {percent(d['fpr'])} | "
                                     f"{d['fn']} / {d['fn']+d['tp']} | {percent(d['fnr'])} |")
                diagnoses.append(f"{name} {group['N_diagValid']} | {percent(group['diagnosis']['primaryAccuracy'])} | "
                                 f"{paired['n']} | {percent(paired['primaryAccuracy'])} |")
                for key, entry in group["qualityRatings"].items():
                    ratings.append(f"{name} {RATING_NAMES[key]} | {entry['n']} | {show(entry['mean'])} |")
        for scope, rows in r["pairedScores"].items():
            for strategy, m in rows.items():
                comparisons.append(f"| {r['round']} | {SCOPES[scope]} | {NAMES[strategy]} | {m['n']} | "
                                   f"{show(m['mae'])} | {show(m['rmse'])} | {percent(m['withinTolerance'])} |")
    if failures:
        lines += ["", "### 末次尝试异常", "", *failures]
    if prior:
        lines += ["", "### 重试前发生的异常", "", *prior]
    if coverage:
        lines += ["", "## 评分覆盖率", "",
                  "每格依次显示有效份数、可评分样本覆盖率和全样本覆盖率。传统判题只提供测试项，无法给出百分制总分。",
                  "", "| 轮次 | 方案 | 测试项 | 总分 | 测试项均分 / 70 |", "| ---: | --- | --- | --- | ---: |", *coverage]
    if formal:
        lines += ["", "## 分数与人工标注的差异", "",
                  "| 轮次 | 范围 | 方案 | 共同有效 | MAE | RMSE | 容差内比例 |",
                  "| ---: | --- | --- | ---: | ---: | ---: | ---: |", *comparisons,
                  "", "## 主错误与附加标签", "",
                  "| 轮次 | 方案 | 诊断有效 | 主错误准确率 | 共同有效 | 共同样本准确率 |",
                  "| ---: | --- | ---: | ---: | ---: | ---: |", *diagnoses, "",
                  "编译失败参与诊断。一级主错误混淆矩阵见 `confusion.csv`，附加错误分类型指标见 `secondary.csv`。",
                  "", "### 是否存在错误", "",
                  "只看主错误是否为 NO_ERROR。指出有错但分类错误会降低主错误准确率，不算漏报。"
                  "未返回有效诊断的任务不作阴性处理；分母为零时显示「—」。", "",
                  "| 轮次 | 方案 | 样本集 | 误报 / 实际无错 | 误报率 | 漏报 / 实际有错 | 漏报率 |",
                  "| ---: | --- | --- | ---: | ---: | ---: | ---: |", *detection]
    if config["rounds"] > 1 and result["stability"]:
        lines += ["", "## 重复评分一致性", "", "只计入该方案全部轮次都有有效分数的样本。", "",
                  "| 方案 | 范围 | 样本 | 平均标准差 | 平均两两绝对差 |", "| --- | --- | ---: | ---: | ---: |"]
        for strategy, scopes in result["stability"].items():
            for name, v in scopes.items():
                lines.append(f"| {NAMES[strategy]} | {SCOPES[name]} | {v['n']} | {show(v['meanStdDev'])} | "
                             f"{show(v['meanPairwiseAbsoluteDifference'])} |")
    if result["pairedStability"]:
        lines += ["", "### 同一批样本上的重复评分对比", "",
                  "各项只保留所有可评分方案在全部轮次均有有效分数的样本。共同样本少时，不宜外推到整个数据集。", "",
                  "| 范围 | 方案 | 共同样本 | 平均标准差 | 平均两两绝对差 |",
                  "| --- | --- | ---: | ---: | ---: |"]
        for scope, groups in result["pairedStability"].items():
            for strategy, v in groups.items():
                lines.append(f"| {SCOPES[scope]} | {NAMES[strategy]} | {v['n']} | {show(v['meanStdDev'])} | "
                             f"{show(v['meanPairwiseAbsoluteDifference'])} |")
    if formal:
        lines += ["", "## 人工质量评价", ""]
        if ratings:
            lines += ["| 轮次 | 方案 | 指标 | 已评价 | 均分 / 5 |", "| ---: | --- | --- | ---: | ---: |", *ratings]
        else:
            lines.append("尚未导入人工评价，不报告诊断原因、证据和教学反馈质量。")
    lines += ["", "## 复现信息", "", f"- 批次编号 `{config['runId']}`",
              f"- 样本清单 SHA-256 `{config['datasetSha256']}`",
              f"- 尝试日志 SHA-256 `{config['attemptsSha256']}`",
              f"- 执行程序 SHA-256 `{config['workerSha256']}`",
              "- 各轮复用相同的实测证据。规则分的重复差异仅反映计分过程的稳定性。"]
    return "\n".join(lines)+"\n"


def tables(folder, result):
    with (folder/"confusion.csv").open("w", encoding="utf-8-sig", newline="") as m, \
         (folder/"secondary.csv").open("w", encoding="utf-8-sig", newline="") as t:
        matrix, labels = csv.writer(m), csv.writer(t)
        base = ["round", "strategy", "population"]
        matrix.writerow(base+["actual", "predicted", "count"])
        keys = ["tp", "fp", "fn", "tn", "precision", "recall", "f1", "fpr", "fnr"]
        labels.writerow(base+["subtype"]+keys)
        for r in result["rounds"]:
            for strategy, paired in r["pairedDiagnosis"].items():
                for group, metrics in [("paired", paired), ("valid", r["groups"][strategy]["diagnosis"])]:
                    prefix = [r["round"], strategy, group]
                    for gold, predictions in sorted(metrics["confusion"].items()):
                        for guess, count in sorted(predictions.items()):
                            matrix.writerow(prefix+[gold, guess, count])
                    for tag, values in metrics["secondary"].items():
                        labels.writerow(prefix+[tag]+[values[k] for k in keys])


def generate(folder, config, latest, data, labels, rating_path=None):
    tool.require(not rating_path or labels, "只有正式实验可导入人工评价")
    ratings = read_ratings(rating_path, config, latest) if rating_path else None
    result = summarize(config, latest, data, labels, ratings)
    document = dict(config=config, metricsSha256=tool.digest(tool.ROOT/"metrics.py"),
                    reportingSha256=tool.digest(tool.ROOT/"reporting.py"),
                    ratingsSha256=tool.digest(rating_path) if rating_path else None, **result)
    (folder/"summary.json").write_text(json.dumps(document, ensure_ascii=False, indent=2, allow_nan=False)+"\n",
                                       encoding="utf-8")
    (folder/"report.md").write_text(markdown(config, result), encoding="utf-8")
    if labels:
        tables(folder, result)
    print("报告", folder/"report.md")
