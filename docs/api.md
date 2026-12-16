# 后端接口与评分约定

服务默认监听 `127.0.0.1:8080`。业务接口统一加 `/api/v1`，请求与响应使用 UTF-8 JSON。启动后可浏览 [Swagger UI](http://127.0.0.1:8080/swagger-ui/index.html)，或下载 [OpenAPI JSON](http://127.0.0.1:8080/v3/api-docs)。

## 会话

1. 使用相同的 Cookie 会话请求 `GET /auth/csrf`，保存返回的 `token`。写请求带上 `X-CSRF-TOKEN` 请求头。在 Swagger UI 中可以点 Authorize，粘贴 token。
2. 学生使用 `POST /auth/register` 注册。学生和教师使用 `POST /auth/login` 登录。两者均提交 `{"username":"alice","password":"本地测试密码123"}`。密码至少 8 个字符且最多 72 个 UTF-8 字节。角色由服务器决定。
3. 登录后重新获取令牌再发起写请求。`GET /auth/me` 查看当前身份。`POST /auth/logout` 销毁会话，返回 204。下次登录重新获取令牌。

未登录返回 401，越权或 CSRF 失败返回 403。学生查询他人的具体记录返回 404。参数或发布约束错误返回 400，用户名重复返回 409。

## 题目与用例

| 操作 | 路径 | 权限与说明 |
| --- | --- | --- |
| GET、POST | `/problems` | 分页查询或教师建题，创建后返回 id |
| GET、PUT | `/problems/{id}` | 详情或教师修改题目 |
| GET、PUT | `/problems/{id}/reference` | 教师查看或设置 `referenceCode` |
| PATCH | `/problems/{id}/status` | 教师发布 PUBLISHED 或下架 OFFLINE |
| GET | `/problems/{id}/samples` | 公开样例 |
| GET | `/problems/{id}/submission-options` | 已发布题目的判题模式、模型模式和可载入的错误示例 |
| GET、POST、PUT | `/problems/{id}/test-cases` | 教师查询、新增单条或整组替换 |
| GET、PUT、DELETE | `/test-cases/{id}` | 教师查询、替换、删除单条 |

教师先创建题目，设置参考解，写入普通和边界用例，最后发布。学生只能浏览已发布题目。更改题面、参考解或用例会产生新版本。整组替换以数组提交，在同一事务内执行。已发布题目必须始终保留两类用例。每题最多 100 条。筛选参数 `kind=NORMAL|BOUNDARY` 与 `visible=true|false` 可以组合。

题库列表支持 `title`（最长 200 字符，按字面子串查找）和 `status=DRAFT|PUBLISHED|OFFLINE`，筛选后分页。学生的查询范围始终限定为已发布题目。

`submission-options` 返回 `judgeMode`、`llmMode` 和 `examples`。只有模拟判题且预置题版本匹配时才提供错误示例，每项仅含 `kind`（LOGIC、BOUNDARY，双 Mock 另提供 CE）和 `sourceCode`。该接口不返回参考解、用例、运行输出或诊断。未发布题目返回 404。真实判题和无匹配版本时示例数组为空。

题目输入示例

```json
{
  "title": "输出相反数",
  "description": "输出给定整数的相反数。",
  "difficulty": "EASY",
  "inputSpec": "一个绝对值不超过一万的整数",
  "outputSpec": "一个整数",
  "timeLimitMs": 2000,
  "memoryMb": 256
}
```

批量用例示例

```json
[
  {"inputData":"5\n","expectedOutput":"-5","kind":"NORMAL","visible":true},
  {"inputData":"0\n","expectedOutput":"0","kind":"BOUNDARY","visible":false,"feature":"零值"}
]
```

feature 是可以展示给学生的性质摘要，填写时避免包含隐藏输入输出。测试输入通过标准输入传入，比较时统一 CRLF 和 LF，忽略整个输出末尾的空白，保留内部空白差异。

## 提交、评测与历史

`POST /submissions` 限学生。输入 `{"problemId":1,"revision":2,"language":"CPP17","sourceCode":"int main(){}"}`，源码最长 65,536 个字符。该例用于说明请求格式。默认 Mock 运行完整示例请使用 [Smoke.ps1](../scripts/Smoke.ps1)。

使用题目详情返回的正整数 `revision`。旧客户端可省略，使用受理时的当前版本。版本不符返回 409，不创建提交或评测。保留源码，重新核对题面后再由学生提交。

返回 HTTP 202，包含 `submissionId`、`evaluationId`。使用后者轮询 `GET /evaluations/{id}/status`，进入终态后读取完整结果。单机后台任务按编号领取 MySQL 中排队的工作。按 PENDING、COMPILING、RUNNING、EVALUATING 推进，编译失败跳过运行，复评复用执行证据。服务重启后接续未领取的任务，将中断的活动任务标为 FAILED。部署时只运行一个应用实例。

数据库短暂不可用导致领取或完成结果不确定时，单个后台任务在下一次轮询先核对该编号：仍在排队的任务可正常领取，已完成的结果不变，仍处于执行中的任务记为 FAILED，不自动重发模型请求。手动复评前先核对模型调用情况，服务端未收到结果不代表供应商未计费。

新库已包含队列索引 `idx_evaluation_queue(status,id)`。旧库可在维护窗口选中 CodeLens 数据库，使用有 ALTER 权限的账户执行 `sql/upgrade-evaluation-queue.sql`，脚本可重复运行。该索引只优化轮询，不影响兼容性。

| 操作 | 路径 | 返回内容 |
| --- | --- | --- |
| GET | `/submissions`、`/problems/{id}/submissions` | 个人或教师可见的提交分页，附最新评测状态 |
| GET | `/submissions/{id}`、`/submissions/{id}/status` | 源码与快照、最新评测状态 |
| GET | `/submissions/{id}/judge-results` | 历次执行记录 |
| GET | `/judge-results/{id}`、`/judge-results/{id}/cases` | 编译与运行信息、逐例结果 |
| GET | `/evaluations`、`/problems/{id}/evaluations` | 全局或按题查询历史评测 |
| GET | `/submissions/{id}/evaluations` | 同一次提交的历史评测 |
| POST | `/submissions/{id}/evaluations` | 教师复用最近一次判题证据新建一轮评测，无需请求体，返回 202 |
| GET | `/evaluations/{id}`、`/evaluations/{id}/status` | 完整结果、任务元数据 |
| GET | `/evaluations/{id}/dimensions` | 分项得分与依据 |
| GET | `/evaluations/{id}/errors` | 主次错误、定位及诊断证据 |
| GET | `/evaluations/{id}/feedback` | 教学反馈，缺失时响应体为空 |
| GET | `/evaluation-standards`、`/error-categories` | 可选 `?version=1.0`，省略使用当前版本，未知版本返回 404 |

同一提交已有排队或执行中的评测时，复评返回 HTTP 409，不新增任务。待其进入终态后可主动复评。复评不覆盖原结果。会使用当前配置的模型，可能产生调用费用。判题环境故障没有可复用证据，恢复后应重新提交。

提交列表的 `id` 是提交编号，`evaluationId` 指向最新一轮评测。评测列表的 `id` 是当轮评测编号，`submissionId` 指向原提交。两类列表和评测状态均返回提交时的题名 `problemTitle` 与学生用户名 `studentName`。集成摘要仍不包含身份信息。两类列表都返回 `status`、`verdict`、`scoreValid`、`totalScore`、`judgeMode` 和 `llmMode`。尚未取得判题结果时 `verdict` 为空。

分页结果包含 `page`、`pageSize`、`total`、`items`。页码从 1 开始，默认每页 20 条，最多 100 条。提交和评测列表支持题名片段 `problemTitle`（最多 200 字符）、用户名片段 `studentName`（最多 64 字符）、`problemId`、`studentId`、`submissionId`、`status`、`verdict`、`strategy`、`scoreValid`、`errorCategory`、`startTime` 和 `endTime`。仅教师能按学生筛选。时间使用数据库本地时间，如 `2026-12-12T09:00:00`，起点包含、终点不含。提交列表筛选最新评测，评测列表逐条筛选。错误类型匹配已确认的主错误或附加标签。

## 结果解释

- COMPLETED 表示流程完成。CE 同样可以完成诊断，此时 `scoreValid=false`，总分和四个分项都为 null，逐例状态 NOT_RUN。
- PARTIAL 表示模型故障或输出校验失败。保留规则得分与已知诊断，缺少有效综合评分。FAILED 表示环境或处理故障，不能作为学生错误统计。
- `verdict` 表示执行事实。编译成功后以首个未通过的用例概括本次执行，仍运行所有用例。具体可见 AC、WA、RE、TLE、MLE、OLE。编译失败为 CE，环境故障为 SYSTEM_ERROR。
- 功能正确性取普通通过率乘 50，边界意识取边界通过率乘 20，独立四舍五入到两位小数。边界分反映指定输入上的表现，不能证明学生主观意识。模型按算法思路 8、控制流程 6、数据处理 6、命名 3、规范 2、结构 3、简洁性 2 给整数分。总分由服务器计算。
- `primaryError` 是主错误，`secondaryErrors` 保留附加标签。编译错误优先，随后按有证据的错误影响范围及用例顺序确定。仅有特殊输入失败不会直接推出边界遗漏。没有失败证据的源代码风险标为 POTENTIAL，已确认问题标为 CONFIRMED。模型自评置信度不代替执行事实。
- 学生仅看到自己的结果及公开样例明细。隐藏用例只显示类型、特征和状态。在线模型原文仅向教师提供，学生端按已校验的分类、行号、源码片段及得分生成针对性反馈，避免把自由文本中的参考答案带出。
- `judgeMode` 和 `llmMode` 分别标记执行证据与反馈来源。一个为 MOCK 即为模拟记录。实验计数参见[实验口径](experiment.md)。

## 按轮次集成

使用同一 Cookie 会话请求 `GET /integrations/evaluations/{evaluationId}`。学生本人和教师读取相同摘要，其他学生收到 404，未登录收到 401。示例编号仅用于说明结构。

```json
{
  "schemaVersion": "1.0", "evaluationId": 8, "submissionId": 7,
  "problemId": 1, "revision": 2, "status": "COMPLETED", "verdict": "WA",
  "scoreValid": true, "totalScore": 80,
  "scores": {"correctness": 50, "boundary": 10, "logic": 10, "quality": 10},
  "diagnosticValid": true,
  "primaryError": {"category": "BOUNDARY_ERROR", "subtype": "NUMERIC_OVERFLOW"},
  "judgeMode": "MOCK", "llmMode": "MOCK", "simulated": true,
  "ruleVersion": "1.0", "promptVersion": "1.0", "reportPath": "/#/evaluations/8"
}
```

仅对 PENDING、COMPILING、RUNNING、EVALUATING 继续轮询。COMPLETED、PARTIAL、FAILED 都是终态。收到未知状态、摘要版本或编号不符时停止并报错。等待超时后按原编号恢复，禁止自动重新提交。受理响应丢失时先查提交历史。复评创建新编号，旧摘要和链接仍指向原轮次。

成绩以 `scoreValid` 为准，零分有效。CE 的四项和总分均为 null。PARTIAL 可保留规则项。诊断有效性看 `diagnosticValid`。任一模式为 MOCK 时 `simulated=true`，不可计为正式成绩。摘要不传学生身份、源码、参考解、用例、模型原文和诊断自由文本。用前端站点地址拼接 `reportPath`，访问仍需授权。详见[客户端示例](integration.md)。

## 教师模型接入

仅教师可访问，写请求遵循会话和 CSRF 约定。全站共享一套配置，判题模式独立管理。

| 方法 | 路径 | 行为 |
| --- | --- | --- |
| GET | `/model-settings` | 返回 revision、mode、baseUrl、model 和 hasKey，不返回密钥 |
| POST | `/model-settings/reveal?revision=1` | 教师显式查看当前版本的密钥，响应仅含 apiKey，禁止缓存。过期返回 409，未配置返回 400 |
| POST | `/model-settings/test` | 使用待保存配置发送简短 JSON 请求，成功返回 204，连接或协议失败返回 502，不保存 |
| PUT | `/model-settings` | 保存并返回新版配置。仍有在途任务或 revision 过期返回 409 |

测试与保存请求使用相同结构，revision 取自 GET。首次接入或更换地址须提供 apiKey，同一地址留空沿用已存密钥。服务端追加 /chat/completions。远程只接受 HTTPS，本机可用 HTTP。测试和正式调用都可能产生费用。

```json
{"revision":0,"mode":"ONLINE","baseUrl":"https://api.example.org/v1","model":"model-id","apiKey":"由教师填写"}
```

保留原地址、模型和空密钥并将 mode 改为 MOCK 可暂停在线调用。仅提交 revision 和 mode=MOCK 会清除接入配置。教学系统旧版环境配置不自动迁移。

**在线提交兼容说明**：当 submission-options 返回 ONLINE 时，客户端展示源码发送提示后，需在 POST /submissions 请求中带上 `"allowOnline":true`。缺少授权标记返回 409，不创建任务。模拟模式可省略此字段。Python 客户端使用 `submit ... --online`。

## 学生个人题库

以下接口仅对登录学生开放。学生身份来自会话，不接收其他学生的编号。写请求需附带当前会话的 CSRF 令牌。

| 方法 | 路径 | 返回内容 |
| --- | --- | --- |
| GET | `/practice` | 已发布题目与本人进度的数组，按题号排序，描述最多 160 个字符。内置题的 `alias` 是题目代号（如 `SUM`），自建题为 `null`。只含列表展示数据，不含源码、用例和参考解 |
| PUT | `/practice/{id}/bookmark` | 收藏已发布的题目，成功返回 204，重复请求不增加记录 |
| DELETE | `/practice/{id}/bookmark` | 移除本人的收藏，成功返回 204 |

每项的 `attempts` 是当前题目版本的独立提交数，复评不会增加次数。`passed` 代表至少一次真实判题 AC，即使后来提交未通过也会保留。`simulatedPass` 单独记录模拟判题 AC。功能通过与数值评分相互独立。

`bestScore` 与 `bestEvaluationId` 来自同一轮有效综合成绩，真实成绩优先，同分时取较新一轮。只有模拟成绩时 `simulatedScore=true`。没有有效成绩时两个字段均为 null，有效 0 分照常返回。`lastSubmissionId`、`lastSubmittedAt` 指向最新提交，`lastEvaluationId`、`lastStatus`、`lastVerdict` 指向该提交最新一轮评测。`inProgress` 表示该题本版仍有未结束的评测。`bookmarked` 与题目绑定，题目更新后保留。
