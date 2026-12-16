# 第四阶段 · 批量对比实验

[候选集演练报告](experiment-preview.md) · [样本和人工标注](benchmark.md) · [运行入口](../benchmark/experiment.py) · [统计实现](../benchmark/metrics.py)

实验使用第三阶段固定的 50 道题、500 份合成源码和逐例实测证据。仓库中的候选集并非真实学生提交，尚待独立人工审核；即使审核冻结，数据来源依然是合成程序。命令行工具调用后端 JAR 中的 Java 评测器，不启动 Web 服务、教学任务队列或演示库。学生提交和教师复评接口仍使用 `RULE_LLM`。

| 方案 | 允许的输入 | 评分和诊断 |
| --- | --- | --- |
| `TRADITIONAL` | 固定的编译与测试结果 | 规则计算功能和边界分，合计 70 分。按执行证据分类，无法确定根因时保留未知错误 |
| `LLM_ONLY` | 题面、参考解、源码、评分标准及错误字典 | 由模型独立预测错误与四项得分。请求排除用例、真实编译资格、日志、判题结果和人工标签 |
| `RULE_LLM` | 题面、参考解、源码、评分标准及允许公开的执行证据 | 复用教学系统的混合评测器。规则决定前 70 分，模型给出其余 30 分、诊断与反馈。隐藏用例只传摘要 |

## 1. 离线演练

准备 JDK 21 和 Python 3.10+。以下命令从仓库根目录运行。演练使用既有实测记录和本地模型接口替身，不需要密钥、MySQL 或 Docker。

```sh
./backend/mvnw -f backend/pom.xml -DskipTests package
python3 benchmark/experiment.py run --out benchmark/work/trial --rounds 3
python3 benchmark/experiment.py report --out benchmark/work/trial
```

默认三轮，每个样本依次运行三种方案。模型替身仅用于验证格式和调度，记录标记为 `simulated=true`，不计入评分和诊断效果。可用 `--strategies TRADITIONAL` 单独核对规则分。未冻结的候选集只报告工作量、执行事实和可核验的规则统计。

| 输出文件 | 内容 |
| --- | --- |
| `run.json` | 批次编号、数据和程序哈希、模型与提示词版本、轮次、方案和容差 |
| `attempts.jsonl` | 各次尝试、模型调用状态、请求哈希、分项、诊断和反馈。在线请求发出前先写入中断占位记录 |
| `report.md` · `summary.json` | 人可读报告及机器可读统计。单独运行 `report` 仅重算统计，不触发模型调用 |
| `confusion.csv` · `secondary.csv` | 冻结实验的主错误混淆矩阵和附加标签统计，区分方案有效样本与共同有效样本 |

新批次使用新目录。用 `--max-jobs 30` 可将本次新增任务限制为 30 个，未运行项仍保留在分母。续跑时保持原命令的方案、轮次、版本、模型配置和容差，追加 `--resume` 跳过已有尝试。追加 `--resume --retry-failed` 会同时重试失败、部分完成和中断的任务。普通续跑不会自动重发这些请求。

续跑前先备份批次，**不要先运行 `report` 覆盖上一次的日志指纹**。缺失、空白或末行没有换行的 `attempts.jsonl` 会阻止续跑。如果存在 `summary.json`，还会核对同批次上次报告的日志是否仍为当前日志的完整前缀；允许报告之后因中断而留下的完整新行。检查失败时请从备份恢复原件并核对调用记录，不要删除报告绕过检查。这不是完整性证明：报告缺失或已被覆盖时无法核对旧指纹，也无法发现上次报告之后整行丢失的记录。只读复核用 [verify_run](verify-run.md)，不追加任务；`report` 只复算已有日志、改写报告，不执行续跑保护。

轮次与 `--max-jobs` 必须为正数。如果创建日志之前或首条记录写入之前中断，无法仅凭缺失或空日志确定是否发送过请求。保留现场，确认未执行后用**新目录**重新开始。

如果进程被强制终止，先核对 `running.lock` 中的进程号，确认没有活跃进程后再清理遗留锁。对 `INTERRUPTED` 请求先查看实验库和提供方记录，避免重复计费。

复算时先比较两份 `summary.json` 的 `config.attemptsSha256`（含失败重试和中断占位的原始日志字节）、`config.releaseSha256` 和 `ratingsSha256`，再核对 `metricsSha256`、`reportingSha256`。这些指纹用于识别输入或统计实现变化，不是防篡改签名。续跑还会核对候选集校验脚本版本；旧版批次可用 `report` 重新统计，但不要跨版本续跑。

## 2. 正式实验

正式对比需要[人工审核和冻结](benchmark.md)产生的完整发布包。工具核对候选清单、标注与覆盖率清单的 SHA-256，重新校验 500 份样本的编号、评分资格、标签和标准分。人工标签只参与统计。

真实模型运行需在后端进程环境中设置以下变量。

| 环境变量 | 说明 |
| --- | --- |
| `LLM_MODE` | 设为 `ONLINE`，同时在命令中显式传入 `--online` |
| `LLM_BASE_URL`、`LLM_MODEL`、`LLM_API_KEY` | 兼容 Chat Completions 的服务根地址、模型名和密钥。需要 JSON 对象响应和 temperature=0 |
| `EXPERIMENT_DB_URL`、`EXPERIMENT_DB_USER`、`EXPERIMENT_DB_PASSWORD` | 独立、受限的 MySQL 实验库 JDBC 地址、账号和密码。需有建表和写入权限 |

实验库的 [experiment_call](../backend/src/main/resources/experiment.sql) 表按批次、样本、方案、轮次及尝试编号追溯。新记录只保存请求与响应的 [SHA-256 指纹](model-audit.md)，不保存原始报文；旧记录不会自动清理。输出目录仍可能包含源码片段和模型反馈，应限制访问。请先确认发送题面、参考解、源码及判题摘要的授权与预算。三种方案全量运行三轮共 4,500 个任务，其中 **3,000 次模型请求**，重试另计。

```sh
python3 benchmark/experiment.py run --release benchmark/work/release-v1 \
  --out benchmark/work/study --online --rounds 3 --tolerance 5 --max-jobs 30
python3 benchmark/experiment.py run --release benchmark/work/release-v1 \
  --out benchmark/work/study --online --rounds 3 --tolerance 5 --resume
```

只做传统判题时可指定 `--strategies TRADITIONAL --release benchmark/work/release-v1`，无需在线配置。切换模型或提示词版本应新建批次。

## 3. 如何解读指标

- **固定分母**。每个方案、配置、轮次和样本只取最后一次尝试。缺失、失败及被拒绝的输出均保留在分母中。有效零分参与统计，分母为零时显示「—」。
- **评分覆盖率**。500 份样本中有 50 份真实编译失败，可评分样本共 450 份。两个覆盖率分别为有效份数除以 450 和 500。编译失败时，即使纯模型返回数值，也会在模型预测结束后排除分数。混合方案的部分结果可保留规则分。未产生完整百分制成绩的样本不计入总分覆盖率。
- **评分误差**。按轮次、维度对具备相应能力的方案取共同有效样本，计算 MAE、RMSE 和绝对误差不超过容差的比例。默认容差为 5 分。三方案共同比较测试项，逻辑、质量和总分只比较两个模型方案。人工标准分与规则分共享同一套测试证据，规则项一致是设计结果。
- **一致性**。仅取该方案所有轮次都有分数的样本。分别计算每份源码各轮的总体标准差与两两绝对差均值，再对样本等权平均。只有一轮时不计算。
- **错误识别**。诊断分母含 CE 及人工标为无错误的负例。仅完整返回有效诊断的记录进入分类统计，同时报告有效数量。主错误按一级类型计算准确率和混淆矩阵，附加错误按二级类型计算 Precision、Recall、F1、FPR 和 FNR。潜在问题只留档。分别报告各方案有效集和共同有效集。
- **失败类型**。HTTP 错误、调用异常、格式校验失败、部分结果、中断以及未执行任务分开记录。模拟结果不会代替在线失败。三轮重复使用固定的编译和测试证据，不测量重复编译的一致性。

**跨方案比较**优先看 `summary.json` 的 `pairedStability`。每个维度取具备该能力的全部非模拟方案、全部轮次的共同有效样本；单方案或仅一轮时不生成对比。若纯模型某轮少一份成绩，其他方案在此项对比中也排除该份，原有单方案一致性仍单列。

**是否检出错误**与**原因是否分对**分开报告。各方案有效集与共同有效集的 `errorDetection` 将主错误为 `NO_ERROR` 视为阴性，其余类型（含未知错误）视为阳性。误报率为 FP / (FP + TN)，漏报率为 FN / (TP + FN)，分母为空时记为 null。把边界错误判作逻辑错误仍算检出，但主错误类型不准确。无有效诊断不计为阴性，须同时查看诊断覆盖数。

## 4. 人工评价诊断和教学反馈

```sh
python3 benchmark/experiment.py reviews --release benchmark/work/release-v1 \
  --out benchmark/work/study --output benchmark/work/reviews.jsonl
python3 benchmark/experiment.py report --release benchmark/work/release-v1 \
  --out benchmark/work/study --ratings benchmark/work/ratings.jsonl
```

第一条命令导出按匿名编号排序的材料，不提供方案名、人工标准标签或模型名。材料包含参考解和隐藏用例，只交给授权评审。评审将已评记录另存为 `ratings.jsonl`，每行保留 `reviewId`，填写 `reviewer` 和 `ratings` 的所有字段。每项填 1 至 5 的整数，1 表示完全不符合，3 表示部分符合，5 表示完全符合。

所有记录评价原因正确性和证据匹配度。有教学反馈的记录还评价准确性、针对性、可操作性和可理解性。报告按指标列出实际评价数量和均分，未评价项留空。重试会改变相应记录的匿名编号，重复或过期编号会被拒绝。

## 测试

```sh
./backend/mvnw -f backend/pom.xml package
python3 -m unittest discover -s benchmark -v
TEST_EXPERIMENT=true python3 -m unittest discover -s benchmark -v
```

后端接口测试和最后一条联调命令需要 Docker。联调只在临时目录生成测试标签，使用本机 HTTP 替身和临时 MySQL 容器，覆盖失败、重试、日志及报告生成。
