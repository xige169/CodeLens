# 核验一次实验报告，保留原件

[实验流程](experiment.md)中的 `report` 会重新生成文件。要检查收到的旧报告或准备答辩材料，请改用只读核验命令。只需 Python 3.10+，不启动后端、数据库或模型，也不重新编译源码。

## 演练：留存与复核

在仓库根目录，使用原始代码版本和已经跑过的实验目录：

```sh
python3 benchmark/verify_run.py --out benchmark/work/trial --require-complete
```

- 核验通过时输出 JSON。把 `bundleSha256` 存在独立位置，例如实验记录中。目录改名不影响指纹，文件换行或内容改动会改变指纹。
- `REPLAY_VERIFIED` 只说明本次复算和原件一致。演练输出 `mode=REHEARSAL`，三轮全量任务中有 3,000 项模拟模型结果，不能作为模型效果。
- 如需从中断任务中核对已有记录，去掉 `--require-complete`。查看 `missing`（未执行）、`partial`、`failed`（已含 `interrupted`）。每个任务只按末次尝试计算，所有历史尝试仍参与指纹。工具不重试、不清锁。

复核时加上 `--expect`（将下例占位内容替换为留存值）。若另有当时的 `backend/target/backend-1.0.0.jar`，可增加 `--check-worker`，按实验运行器的规则核对 JAR 内容，不执行它。默认不检查 JAR，`workerChecked=false`。

```sh
python3 benchmark/verify_run.py --out benchmark/work/trial \
  --require-complete --check-worker --expect "留存的64位小写散列"
```

## 检查三方案重复对比的任务覆盖

`--require-complete` 只检查原计划，单方案跑完也会通过。检查三方案重复对比时改用：

```sh
python3 benchmark/verify_run.py --out benchmark/work/trial --require-comparison
```

该选项要求同一批次包含 TRADITIONAL、LLM_ONLY、RULE_LLM，至少两轮，且每个任务最终成功。演练也能满足此条件。若研究设计要求三轮，仍需核对 `taskCoverage.rounds` 的具体值。

不加门槛也会输出 `taskCoverage`。按 `byStrategy` 查看各方案的完成、失败、部分完成和缺失任务数，以及全部轮次成功的样本数。`taskCoverage.samplesCompletedAcrossPlan` 是**当前计划内所有方案、所有轮次**均成功的样本交集。例如两种方案分别少跑不同的一份，第三种完整，则各自覆盖 499、499、500 份，交集只有 498 份。它统计任务状态，包括模拟任务和编译失败但完成诊断的任务，不是可评分样本数、真实调用数或准确率分母。

## 正式实验

```sh
python3 benchmark/verify_run.py --out benchmark/work/study \
  --release benchmark/work/release-v1 --require-frozen --require-comparison \
  --ratings benchmark/work/ratings.jsonl
```

未使用人工质量评价时，省略 `--ratings`。核验会重读冻结包、逐份校验标注和成绩；`--require-frozen` 不等于要求三种方案齐全，必须同时检查原批次策略、轮数和样本来源。冻结合成数据不代表真实学生数据。

## 发现差异时

检查程序会校验候选集、批次模式、运行器与校验脚本、指标与报告实现；然后在临时目录离线复算，并逐字节核对 `summary.json`、`report.md` 及正式实验的两份 CSV。成功后仅输出统计和指定文件的指纹，不输出原始反馈或源码。

- 非零退出时，先保存原件，再检查锁、代码版本、JAR、人工评价和输入文件。跨操作系统时，脚本检出方式或文本行尾差异也会导致字节不同。
- 不要在核验期间续跑或重新生成报告。工具检查锁和前后两次文件散列，不能代替文件系统快照。
- 本地复算沿用同一统计实现，无法证明算法本身正确、模型确实被调用或人工标注真实。批次指纹覆盖指定文件，不是签名，不包含目录中的其他文件；只有与另行保管的可信值比对，才能发现整套文件被一起替换。
