<h1 align="center">
  <img src="frontend/public/logo.svg" width="52" alt=""><br>
  CodeLens
</h1>

<p align="center"><strong>面向 C++17 教学的 AI 代码评测系统</strong></p>

<p align="center">
  <a href="#本地体验">本地体验</a> ·
  <a href="#课堂跟进">课堂跟进</a> ·
  <a href="#评测原理">评测原理</a> ·
  <a href="#评测实验">评测实验</a>
</p>

CodeLens 把测试结果、相关代码和修改建议放在同一份报告里。学生可以对照两次提交，查看改动和得分变化。教师可以从最近的提交中找出仍需辅导的学生，回看他们尝试过的解法。

## 答案错误也能得 80 分？

「整数求和」的两个输入都能存进 32 位的 `int`，它们的和却可能超出范围。这份模拟报告把一个失败的边界用例关联到了第 6 行的变量声明。

![整数求和模拟报告，普通用例通过 2/2，边界用例通过 1/2，诊断指向第 6 行的 int 声明](docs/images/sum-diagnosis.png)

这次提交有一条用例的输出与预期不符，因此判为**答案错误（WA）**。已经通过的用例仍然计分。普通用例得 50 分，边界用例得 10 分，模拟模型给逻辑结构和代码质量各 10 分，合计 **80 分**。

<details>
<summary><strong>把第 6 行的 int 改成 long long，哪两项分数变了？</strong></summary>

两个操作数都改用 `long long` 后，加法也按这个类型计算。第二次提交通过了全部边界用例，边界意识增加 10 分。模拟模型给出的逻辑结构分也增加了 10 分。下图同时打开了「对比历史成绩」和「对比历史源码」。

![同题两次模拟提交对比，雷达图显示边界意识和逻辑结构各增加 10 分，源码仅第 6 行发生变化](docs/images/sum-comparison.png)

</details>

两张截图均来自[独立演示](#本地体验)。演示回放预置的判题结果和模型反馈，不编译代码，也不调用在线模型。

## 本地体验

准备 **JDK 21**、**Node.js 22.12+** 和 **Docker Compose v2+**，启动 Docker 的 Linux 容器引擎。在仓库根目录运行以下命令，无需模型密钥。

```sh
npm --prefix frontend ci
npm --prefix frontend run demo:isolated
```

1. 打开 [学生端](http://127.0.0.1:5179/)，点击「学生注册」，进入「整数求和」。
2. 点击「载入边界错误示例」，原样提交，查看得分为 **80 分**的报告。点击「查看关联用例」，再回到「诊断与反馈」定位第 6 行。
3. 点击「继续修改」，仅将 `int a, b;` 改为 `long long a, b;`，保留缩进和换行。再次提交后得分为 **100 分**。点击「对比历史成绩」查看变化。

独立演示只回放与预置源码完全匹配的结果。要体验教师视角，可在隐私窗口用 `teacher` 和终端提示的系统用户临时目录下的文件中的密码登录。按 `Ctrl+C` 停止演示，临时数据库随之清理。

### 运行自己的 C++ 程序

安装好上述依赖后，运行 `npm --prefix frontend run demo`，打开 [本地站点](http://127.0.0.1:5173/)。此模式默认启用 Docker 真实判题，首次启动会按需构建 GCC 镜像。MySQL 会保留题目、账号和历史报告，教师 `teacher` 的初始密码见 `.local/teacher-password`。

**真实判题和在线模型可以分别启用。** 新库默认使用模拟模型，自编代码仍会编译和测试。未匹配预置反馈时，报告保留测试得分，总分留空。教师可以在[模型接入](docs/frontend.md#教师模型接入)中配置兼容 OpenAI Chat Completions 的在线服务。

> [!IMPORTANT]
> 在线评测会向所选服务商发送学生源码、题面、参考解和判题证据，可能产生费用。启用前请确认数据授权，了解[模型调用与数据边界](docs/model-audit.md)。

## 课堂跟进

**学生改了哪些代码，成绩有什么变化？** 即使上次编译失败，学生也能在同一题面版本下逐行对比源码。[对比成绩](docs/frontend.md#个人练习与成绩对比)时，系统只列出题目版本、评分规则、判题模式和模型模式一致的有效记录。课后可以下载[复习卡](docs/study-card.md)，写下复现输入、修改思路和复测结果。

**一名学生连交五次，教师该看哪一次？** 「提交记录 → 教学跟进」按学生、题目和题目版本，只看所选时段内的最后一次提交。学生已经改对的旧错误不会再出现在「需要辅导」中。评分不完整或评测失败的记录单列为「评测异常」。

<details>
<summary>查看教师端的教学跟进列表</summary>

![教学跟进模拟数据，四条末次提交分为两条需要辅导、一条评测异常和一条执行通过](docs/images/teacher-triage.webp)

每行都能打开报告或查看同题历次提交。列表统计的是末次提交条数，同一名学生可能出现在多道题下。

</details>

教师可以[预览题面](docs/statement-preview.md)、[批量导入测试用例](docs/frontend.md#教师)并设置公开范围。学生能看到隐藏用例的类别、特征和执行结果，具体输入输出仅供教师核对。教师发起复评时，系统复用原判题结果并生成新报告，保留每一轮记录。

## 评测原理

**测试决定 70 分，模型评价其余 30 分。** 后端分别计算普通用例和边界用例的通过率。即使教师增加大量普通用例，边界用例仍占 20 分。

| 评分维度 | 满分 | 评分依据 |
| --- | ---: | --- |
| 功能正确性 | 50 | 普通用例通过率 × 50 |
| 边界意识 | 20 | 边界用例通过率 × 20，反映现有用例覆盖的边界情况 |
| 逻辑结构 | 20 | 模型按算法思路、控制流程和数据处理分项评价 |
| 代码质量 | 10 | 模型评价命名与可读性、编码规范、结构与可维护性、简洁性 |

学生在 Vue 3 和 TypeScript 构建的练习页中用 CodeMirror 编写代码。提交后，Spring Boot [调度评测任务](backend/src/main/java/com/aijudge/evaluation/EvaluationWorker.java)，将题目快照、源码和历次报告保存在 MySQL 8.0 中。

- **判题** · 真实判题时，[执行器](backend/src/main/java/com/aijudge/judge/DockerJudgeExecutor.java)先启动一个临时容器编译源码，再为每个用例单独启动容器。容器禁用网络并限制资源，[运行脚本](docker/runner.py)返回输出和执行状态，后端比对标准答案。
- **诊断** · [评测器](backend/src/main/java/com/aijudge/evaluation/HybridEvaluator.java)校验模型分项的范围和依据，并[核对诊断](backend/src/main/java/com/aijudge/evaluation/Diagnosis.java)引用的行号、源码片段与失败用例。模型无法改写测试得分。
- **计分** · [计分规则](backend/src/main/java/com/aijudge/evaluation/Scoring.java)区分零分与未评分。编译失败只给诊断，模型调用失败或回复未通过校验时保留已有测试得分，两种情况都不生成总分。

## 评测实验

**如果只测普通用例，会漏掉多少问题？** 在仓库的[测试结果统计](docs/experiment-preview.md#普通与边界用例)中，193 份程序通过了全部普通用例，其中 **43 份**在至少一个边界用例上失败。

[候选数据集](benchmark/v1/manifest.json)包含 50 道题、500 份合成 C++17 程序和 342 条测试用例。实验工具可在同一批程序上比较仅用规则、仅用模型、规则与模型结合三种方案。样本仍待独立人工审核，以上统计只描述这批程序的测试表现，不能据此推断真实学生的错误分布或模型准确率。

[人工标注](docs/benchmark.md) · [批量对比实验](docs/experiment.md) · [实验结果校验](docs/verify-run.md)

## 开发与接入

| 你想做的事 | 从这里开始 |
| --- | --- |
| 了解界面与教学流程 | [学生与教师操作](docs/frontend.md) · [教学跟进规则](docs/teacher-triage.md) |
| 接入课程平台 | [REST API 与评测摘要](docs/api.md) · [Python 客户端](docs/integration.md) |
| 修改代码或提交贡献 | [自动化检查](.github/workflows/verify.yml) · [浏览器测试](docs/frontend.md#浏览器测试) · [真实判题回归](docs/docker-verification.md) |
| 在校内环境部署 | [部署要求](docs/deployment.md) · [判题进程隔离](docs/isolated-judge.md) · [数据库备份与恢复](docs/database-backup.md) |

<details>
<summary>分开启动前后端与管理本地数据</summary>

先停止常规演示的前后端进程。运行 `npm --prefix frontend run db` 启动 MySQL，按[后端配置](backend/src/main/resources/application.yml)设置 `DB_URL`（`jdbc:mysql://127.0.0.1:3307/ai_judge`）、`DB_USER`（`ai_judge`）、`DB_PASSWORD`（见 `.local/mysql.env`）和首次建号所需的 `TEACHER_PASSWORD`。单独启动后端默认模拟判题，使用真实判题需构建镜像并设置 `JUDGE_MODE=DOCKER`，详见[判题回归](docs/docker-verification.md)。

在两个终端分别运行 `./backend/mvnw -f backend/pom.xml spring-boot:run` 和 `npm --prefix frontend run dev`。用 `docker compose stop mysql` 停止数据库并保留数据卷。保管好 `.local/` 下的凭据，启用在线模型后请将加密密钥（默认 `~/.codelens/model.key`）与数据库分开备份。

</details>

当前部署面向可信内部环境，后端按单实例处理评测任务。请勿将本地演示服务直接开放到公网。
