# 在收集或使用样本前核对来源

这份登记表只管理**匿名元数据**，不导入源码、不下载数据、不调用模型，也不改变 [v1 合成候选集](benchmark.md)。结果中的数字是待审核的声明，不能据此声称获得真实学生样本、授权或人工金标。

## 操作顺序

1. 与指导教师确认研究范围和可接受来源。为题面及相关参考解、用例建立一份来源记录；为提交另建记录。不同版本或授权范围分开登记。题面相关材料来自多个来源时，先逐项审核，只有全部依据都支持某用途时，才能给整套题材填写该用途的 `GRANTED`。
2. 在独立的受控位置保管授权凭据及归属说明，例如数据集名、原始地址、版本、条款、署名与修改声明。登记表只填凭据包 SHA-256 和归属说明代号。未确认的用途填 `PENDING`，明确不允许的填 `DENIED`。不要为了计算散列收集尚无权处理的数据。登记表可由持有方在本机准备，不含姓名、学号、账号、链接或自由文本。
3. 使用受限目录，例如项目已忽略的 `benchmark/work/`，保存本地 JSON。下例只演示格式，所有来源均虚构、未授权；散列是占位演示，不代表已有样本：

   ```json
   {
     "format": "codelens-intake-v1",
     "sources": [
       {"id":"TASK","kind":"SYNTHETIC","version":"V1","basis":"PENDING","proofSha256":null,"attributionRef":null,"localStudy":"PENDING","providerTransfer":"PENDING","redistribution":"PENDING"},
       {"id":"WORK","kind":"SYNTHETIC","version":"V1","basis":"PENDING","proofSha256":null,"attributionRef":null,"localStudy":"PENDING","providerTransfer":"DENIED","redistribution":"DENIED"}
     ],
     "candidates": [
       {"problemKey":"P1","statementSource":"TASK","submissionSource":"WORK","recordKey":"R1","sourceSha256":"0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef","deidentified":false}
     ]
   }
   ```

   ```sh
   python3 benchmark/intake.py benchmark/work/intake.json
   ```

4. 单独保存 `registrySha256`，下次在命令末尾加 `--expect` 和该值，可检查登记表原始字节是否变动。输出不列明每份来源、代码指纹或凭据。不要把登记表或凭据推到公共仓库。

## 口径与限制

- 代号均以大写英文字母开头，最多 48 位，仅用大写英文、数字、下划线和连字符。`problemKey` 是全局去重题号；同题跨来源先人工归一。`recordKey` 在提交来源内唯一。指纹使用小写 SHA-256；`sourceSha256` 对去标识后的候选 UTF-8 源码原文计算，不改换行。重复指纹、重复 JSON 键、未知字段和未知来源被拒绝。
- `kind` 为 `STUDENT`、`COMPETITION` 或 `SYNTHETIC`。有批准用途时，`basis` 必须为 `PERMISSION` 或 `LICENSE`，另需凭据指纹和归属代号；学生来源要求 `PERMISSION`。本地研究未批准时不得把外发或再分发记为已批准。竞赛提交即使有开放许可，也不会自动计为学生提交。
- `declaredOrigins` 是声明数量。`studentReviewPool` 只列已声明去标识的学生记录，分别要求题面与提交两侧的本地研究、外发至指定模型服务或再分发用途同时获批。每项显示记录数、去重题数和至少十份的题数。示例三个用途结果均为零。
- 现有 v1 合成源码的相同指纹不能改记为真实来源。指纹不能证明身份、排除改写或相似代码、核验许可范围或替代人工审核。必须独立检查撤回、有效期、具体模型服务及再分发条件；范围变化时应重新审核。正式入库、编译复核、标注和冻结为后续独立步骤。
