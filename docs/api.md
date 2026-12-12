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

`submission-options` 返回 `judgeMode`、`llmMode` 和 `examples`。只有模拟判题且预置题版本匹配时才提供错误示例，每项仅含 `kind`（LOGIC 或 BOUNDARY）和 `sourceCode`。该接口不返回参考解、用例、运行输出或诊断。未发布题目返回 404。真实判题和无匹配版本时示例数组为空。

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

`POST /submissions` 限学生。输入 `{"problemId":1,"language":"CPP17","sourceCode":"int main(){}"}`，源码最长 65,536 个字符。该例用于说明请求格式。默认 Mock 运行完整示例请使用 [Smoke.ps1](../scripts/Smoke.ps1)。

返回 HTTP 202，包含 `submissionId`、`evaluationId`。使用后者轮询 `GET /evaluations/{id}/status`，进入终态后读取完整结果。单机后台任务按编号领取 MySQL 中排队的工作。按 PENDING、COMPILING、RUNNING、EVALUATING 推进，编译失败跳过运行，复评复用执行证据。服务重启后接续未领取的任务，将中断的活动任务标为 FAILED。部署时只运行一个应用实例。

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
| GET | `/evaluation-standards`、`/error-categories` | 当前规则、二级指标和分类字典 |

复评不覆盖原结果。会使用当前配置的模型，可能产生调用费用。判题环境故障没有可复用证据，恢复后应重新提交。

提交列表的 `id` 是提交编号，`evaluationId` 指向最新一轮评测。评测列表的 `id` 是当轮评测编号，`submissionId` 指向原提交。两类列表都返回 `status`、`verdict`、`scoreValid`、`totalScore`、`judgeMode` 和 `llmMode`。尚未取得判题结果时 `verdict` 为空。

分页结果包含 `page`、`pageSize`、`total`、`items`。页码从 1 开始，默认每页 20 条，最多 100 条。提交和评测列表支持 `problemId`、`studentId`、`submissionId`、`status`、`verdict`、`strategy`、`scoreValid`、`errorCategory`、`startTime` 和 `endTime`。仅教师能按学生筛选。时间使用数据库本地时间，如 `2026-12-12T09:00:00`，起点包含、终点不含。提交列表筛选最新评测，评测列表逐条筛选。错误类型匹配已确认的主错误或附加标签。

## 结果解释

- COMPLETED 表示流程完成。CE 同样可以完成诊断，此时 `scoreValid=false`，总分和四个分项都为 null，逐例状态 NOT_RUN。
- PARTIAL 表示模型故障或输出校验失败。保留规则得分与已知诊断，缺少有效综合评分。FAILED 表示环境或处理故障，不能作为学生错误统计。
- `verdict` 表示执行事实。编译成功后以首个未通过的用例概括本次执行，仍运行所有用例。具体可见 AC、WA、RE、TLE、MLE、OLE。编译失败为 CE，环境故障为 SYSTEM_ERROR。
- 功能正确性取普通通过率乘 50，边界意识取边界通过率乘 20，独立四舍五入到两位小数。边界分反映指定输入上的表现，不能证明学生主观意识。模型按算法思路 8、控制流程 6、数据处理 6、命名 3、规范 2、结构 3、简洁性 2 给整数分。总分由服务器计算。
- `primaryError` 是主错误，`secondaryErrors` 保留附加标签。编译错误优先，随后按有证据的错误影响范围及用例顺序确定。仅有特殊输入失败不会直接推出边界遗漏。没有失败证据的源代码风险标为 POTENTIAL，已确认问题标为 CONFIRMED。模型自评置信度不代替执行事实。
- 学生仅看到自己的结果及公开样例明细。隐藏用例只显示类型、特征和状态。在线模型原文仅向教师提供，学生端按已校验的分类、行号、源码片段及得分生成针对性反馈，避免把自由文本中的参考答案带出。
- `judgeMode` 和 `llmMode` 分别标记执行证据与反馈来源。一个为 MOCK 即为模拟记录。实验计数参见[实验口径](experiment.md)。
