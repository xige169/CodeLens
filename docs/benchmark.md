# 第三阶段 · C++17 Benchmark

**当前状态为待人工标注**。[cpp17-v1](../benchmark/v1/manifest.json) 已固定题目、源码、实测证据和评分标准。正式发布前需要逐份独立审核。所有命令从仓库根目录执行，使用 Python 3.10+ 标准库。

## 样本与证据

| 项目 | v1 候选集 |
| --- | --- |
| 题目 | 50 道，含基础运算、数组、字符串、查找、动态规划、矩阵与图遍历 |
| 难度 | 简单 22 道、中等 19 道、困难 9 道 |
| 测试 | 342 条普通与边界用例，50 份参考解全部通过 |
| 源码 | 每题 10 份，共 500 份，样本编号 1001 至 1500 |
| 编译资格 | 450 份成功，50 份 CE。CE 只参加诊断及反馈评价 |
| 执行结果 | AC 150、WA 292、RE 7、TLE 1、CE 50，编译成功时按首个失败用例汇总 |

这批源码是为教学实验构造的合成样本，与应用演示题独立，不包含实际学生提交。每题有多种解法，以及针对算法、条件、循环、边界、输入输出和可读性等方面的受控修改。同题变体可能非常相似，若划分开发集和测试集，应按题目分组。结果不能直接代表真实学生的错误分布，尤其应单列样本很少的错误类型。

[题目文件](../benchmark/v1/problems.json) 保存题面、参考解、版本、限制和测试用例。[源码](../benchmark/v1/samples.jsonl) 与 [执行证据](../benchmark/v1/evidence.jsonl) 通过 `sampleId` 和源码 SHA-256 关联。题号和用例号属于该版本，不能当作 MySQL 主键。源码按 UTF-8 原文计算哈希。清单记录每个文件的 SHA-256，标注包再次绑定清单本身的 SHA-256。

## 独立人工标注

```sh
python3 benchmark/tool.py check
python3 benchmark/tool.py review
```

第二条命令生成 `benchmark/work/review.html`。用浏览器在本机打开。页面自带数据，可以离线使用，含隐藏用例与参考解，请勿部署到学生端。重复生成时可用 `--output` 指定新文件名。工作目录已由 Git 忽略。

1. 填写标注人代号。多人协作时按题号分工，每份样本提交一份确定的结论。先用少量样本校对[评分标准及字典](../benchmark/v1/standards.json)，标注期间不要查看模型评分或诊断。
2. 核对题目、源码、编译日志及逐例证据。输入输出按 JSON 字符串展示，便于区分空串、前导空格与换行。若参考答案、用例或环境有误，暂停该样本并记录编号，修订后另建数据版本。
3. 编译成功时独立评定逻辑和质量的七个子项并说明依据。冻结时按实际普通、边界通过率计算另外两项。编译失败时不填分数，主错误选编译错误。
4. 标注一个主结论、可选的附加错误及潜在问题。已确认的执行错误应引用失败用例。优先已确认的具体执行根因，再考虑 UNKNOWN_ERROR。按关联的不同失败用例数降序、最早失败的执行位置升序选择，同序保留诊断顺序。用例编号不代表执行顺序。潜在问题只能作为附加标签。全部通过仍可标注风格问题，无明确问题时选 `NO_ERROR / NONE`。
5. 点击「确认标注并继续」。草稿暂存在浏览器中，导出只包含已确认的样本。勾选独立审核声明后导出 JSON，定期备份。导入进度会替换本机的草稿与已完成记录。

## 按分工导出离线标注页

不必把全部 500 份发给每个人。协调人从仓库根目录任选以下方式，新目录中会生成 `review.html` 和 `assignment.json`。只把页面交给获授权的标注人，自己保留原清单。

```sh
python3 benchmark/review_pack.py create --pilot 42 --out benchmark/work/pilot42
python3 benchmark/review_pack.py create --problems 2 3 --out benchmark/work/team-b
python3 benchmark/review_pack.py create --samples 1001 1002 --out benchmark/work/adjudication
python3 benchmark/review_pack.py check benchmark/work/pilot42/assignment.json benchmark/work/returned.json
```

- `--pilot` 用非负整数作种子。在每档难度中，取 `SHA-256(候选清单散列:种子:题号)` 最小的一整题。v1 种子 42 选中 1、40、43 题，共 30 份。先定种子再标注；这是校准工作量的合成试标，不是学生数据、训练测试划分或正式实验结果。
- `--problems` 按完整题目分工，`--samples` 可只发第三人需要复核的样本。页面只嵌入所选源码与执行证据、相关题目（含参考解与隐藏用例）、标准和清单元数据，不含模型结论、人工答案或其他样本代码。这里是人工证据审核，**不是**纯模型盲测。不同样本范围分开暂存；同一范围双评仍须使用不同设备或浏览器配置文件。
- 导出格式与全量标注页一致。末条命令中的 `returned.json` 换成一人实际导出的包；逐份复用标注校验，再核对是否恰好交齐，缺漏和范围外编号会报错。清单不含源码，不是签名，不能证明身份或防止整包替换。未完成时仍可用 `tool.py check` 校验部分进度。两位标注人回收包分开核对后再运行双评；试标如用于调整标准，不能直接当作最终独立标注。

## 可选：独立双评与第三人复核

单人分工时按下文直接校验。要评估人工标准的一致性时，先确定双评范围（例如按难度抽取若干完整题目），再由两人分别使用**不同浏览器配置文件或设备**，独立标注相同的样本。不要共享本地草稿或导入对方的进度。各自保留原始导出包，双方交卷后由协调人运行：

```sh
python3 benchmark/agreement.py benchmark/work/left.json benchmark/work/right.json --output benchmark/work/audit.json
```

- 每侧传入一个有独立声明的非空标注包。复用 `check` 对数据版本、源码、证据、分类和分数的检查，拒绝重复编号、相同标注人代号（忽略首尾空格、全半角与大小写）和空交集。身份与独立性仍需人工核实。
- `pairedCount` 是共同标注数。`leftOnly`、`rightOnly` 和 `neither` 分别列出仅一方标注、双方均未标注的编号；**未双评不算一致**。抽样双评不能当作 500 份全量结论。
- `primaryCategory` 统计主错误大类（含无错误）的完全一致数、比例和未加权 Cohen’s κ；`compiledPrimaryCategory` 单列排除强制编译错误标签后的结果。κ = (观察一致率 − 随机一致率) / (1 − 随机一致率)，随机一致率由两侧各类别边际比例乘积求和。分母为零时返回 `null`。七项 `marks` 各列出可打分的共同样本数、分歧数和原始分值平均绝对差，CE 不补零。
- `disagreements` 是待复核清单，列题号、样本号、分歧字段。即使总分或主类别相同，只要分项、子类型、行号、验证状态、关联失败用例集合或附加诊断集合有差异，仍列入清单。只改措辞不触发结构化分歧；理由、证据文本和建议另行人工抽查。报告不复制代码、标注人代号或自由文本，记录候选清单与各原始包的 SHA-256，不覆盖旧报告。

如有分歧，只将 `awaitingThirdReview` 的编号给第三人。第三人用独立浏览器配置打开原标注页，按编号跳转、独立确认并导出。协调人核对：

```sh
python3 benchmark/agreement.py benchmark/work/left.json benchmark/work/right.json --third benchmark/work/third.json --output benchmark/work/rechecked.json
```

第三人必须使用不同代号，且恰好覆盖全部分歧。核对通过仅代表已收齐第三份意见，**不是达成共识**。原始双评统计和分歧清单不变。工具不投票、不合成分数、不生成金标。协调人应保留审计报告和各原包，组织复核证据，另行准备每份样本只出现一次的最终人工标注包；切勿将重叠原包一起交给 `freeze`。双评审计既非模型准确率，也非冻结的必需条件。

## 校验与冻结

将各标注人的最终 JSON 放入 `benchmark/work/`。以下示例假设有两个互不重叠的标注包。

```sh
python3 benchmark/tool.py check benchmark/work/a.json benchmark/work/b.json
python3 benchmark/tool.py freeze benchmark/work/a.json benchmark/work/b.json --output benchmark/work/release-v1
```

`check` 可检查部分进度。重复或未知编号、旧版标注、越界分数、错误分类不匹配和无效证据均会被拒绝。工具只能核验结构和声明，人工判断的独立性与准确性需要由审核人负责。

`freeze` 要求 500 份有效标注，拒绝覆盖已有目录。发布包包含原始候选集和以下文件。

- `labels.jsonl` 保存逐样本标注、评分依据、分项与总分。编译失败的成绩全部为空。
- `coverage.json` 可反序列化为 [Coverage.Sample](../backend/src/main/java/com/aijudge/evaluation/Coverage.java) 列表。标注无错误的负例和 CE 同样计入诊断分母。
- `release.json` 标记正式冻结状态，保存候选清单、标注和覆盖率清单的散列。原始 `manifest.json` 保持不变。

运行后续各方案时只提取方案所允许的字段。原始标签仅用于计算指标，纯模型基线不能读取编译日志、用例、执行结果或编译资格。统计规则见[实验统计口径](experiment.md)。

## 复现实测

```sh
python3 -m unittest discover -s benchmark -v
python3 benchmark/measure.py --jobs 4
```

重新编译限 Linux x86_64，v1 使用 Ubuntu GCC 11.4、C++17、`-O2` 和 Bubblewrap 0.6.1，需支持用户命名空间。每份程序独立编译，每条用例在禁网环境中运行。仅用于复核本仓库的合成样本。该环境与应用的 GCC 14 Docker 判题镜像不同。超时结果可能受机器负载影响。

复现命令核对环境、全部参考解和 500 份源码的逐例结果，默认不改写已存证据。其他编译器版本可用 `--output` 将测量结果写到新文件，避免混入现有清单。Maven 测试另行核对后端评分字典、输出比较和计数是否一致。
