# CodeLens · AI 代码智能评测系统

## 项目概述

CodeLens 面向 C++17 程序设计教学。学生可以在线编写代码、提交评测、查看分项得分和错误诊断。教师可以管理题目、参考答案和测试用例，复用判题结果发起复评。每轮报告独立保留。

- **前端**使用 Vue 3、TypeScript、Vite 和 CodeMirror。
- **后端**使用 Java 21、Spring Boot 4、Spring Security 和 MyBatis，数据存储在 MySQL 8.0。
- **评分**共 100 分。测试用例决定功能正确性（50 分）和边界意识（20 分），模型评价逻辑结构（20 分）和代码质量（10 分）。编译失败时保留诊断，不计分。

在学生题库查看本人通过状态、最高分和提交次数，收藏题目或继续上次代码。点击分数查看最高分报告，点击次数回看历史趋势。在报告内可叠加对比相同条件下的历史成绩。快捷键与统计规则见[个人练习与成绩对比](docs/frontend.md#个人练习与成绩对比)。

## 目录结构

```text
CodeLens/
├── backend/       Spring Boot 后端、评测逻辑与测试
├── benchmark/     C++17 样本、人工标注和批量对比实验
├── frontend/      学生端、教师端与浏览器测试
├── docker/        C++17 判题镜像与执行脚本
├── sql/           MySQL 建表脚本
├── scripts/       接口冒烟测试
├── docs/          前端、接口与实验说明
├── compose.yaml   MySQL 容器与持久化数据卷
└── PLAN.md        开发计划
```

[系统交付与测试记录](docs/delivery.md) · [外部接入与独立演示](docs/integration.md)
· [内部部署与上线前检查](docs/deployment.md)

## 快速启动

准备 **JDK 21、Node.js 22.12+ 和 Docker Compose v2+**，启动 Docker 的 Linux 容器引擎。以下命令均从仓库根目录执行。

```sh
npm --prefix frontend ci
npm --prefix frontend run demo
```

常规启动默认用 Docker 编译并运行学生源码。若缺少默认判题镜像，首次启动会自动构建，需要下载 GCC 基础镜像。教师可在「模型接入」启用在线评分。

如需双 Mock 和临时数据库，第二条命令改为 `npm --prefix frontend run demo:isolated`。访问 http://127.0.0.1:5179/ ，教师密码见终端，退出后清除临时数据。

常规演示脚本会启动 MySQL、后端和前端。打开 [CodeLens](http://127.0.0.1:5173/)，若端口被占用，可设置 `WEB_PORT` 后重启，以终端显示的地址为准。

| 入口 | 使用说明 |
| --- | --- |
| 学生端 | 点击「学生注册」，打开「整数求和」，填写 C++17 源码，确认显示「Docker 真实判题」后提交 |
| 教师端 | 用户名 `teacher`，初始密码见 `.local/teacher-password` |
| 后端接口 | `http://127.0.0.1:8080/api/v1` · [Swagger UI](http://127.0.0.1:8080/swagger-ui/index.html) |
| MySQL | `127.0.0.1:3307`，库名和用户名均为 `ai_judge`，应用密码见 `.local/mysql.env` 中的 `MYSQL_PASSWORD` |

**独立模拟演示**无需模型密钥。载入「整数求和」边界错误示例并原样提交，预期得分 80 分。修改源码或换行符可能导致模拟匹配失败。按 Ctrl+C 停止前后端，执行 `docker compose stop mysql` 停止数据库。数据保存在 `codelens_mysql-data` 卷中，请保留 `.local/` 下的凭据。

## 开发与配置

分开启动各服务时，先停止演示进程。运行 `npm --prefix frontend run db` 启动 MySQL，按 [后端配置](backend/src/main/resources/application.yml) 设置 `DB_URL`、`DB_USER`、`DB_PASSWORD` 和首次建号所需的 `TEACHER_PASSWORD`。连接项目容器时使用 `jdbc:mysql://127.0.0.1:3307/ai_judge`。

| 目标 | 命令或配置 |
| --- | --- |
| 启动后端 | `./backend/mvnw -f backend/pom.xml spring-boot:run` |
| 启动前端 | 另开终端执行 `npm --prefix frontend run dev` |
| 真实判题 | 执行 `docker build -t ai-judge-cpp:1 ./docker`，设置 `JUDGE_MODE=DOCKER` |
| 在线模型 | 教师登录后打开「模型接入」，填写服务地址、模型名称和 API Key，测试连接后选择在线模型并保存 |

判题模式变更后重启后端。模型配置保存后直接生效。在线评测会向模型服务发送题目、参考答案、学生源码和判题摘要，启用前请确认数据授权和费用。

## 构建与测试

| 任务 | 命令 |
| --- | --- |
| 前端类型检查与构建 | `npm --prefix frontend run build` |
| 后端打包 | `./backend/mvnw -f backend/pom.xml clean package` |
| 后端测试 | `./backend/mvnw -f backend/pom.xml test` |
| 浏览器测试 | `npm --prefix frontend run test:e2e`，首次运行前在 `frontend/` 下执行 `npx playwright install chromium` |

后端接口测试和浏览器测试默认使用独立的临时 MySQL 容器，请保持 Docker 运行。真实判题测试需先构建判题镜像并设置 `TEST_DOCKER=true`。Windows 下将 `./backend/mvnw` 换为 `.\backend\mvnw.cmd`。

后端打包后，运行 `python3 benchmark/experiment.py run --out benchmark/work/trial` 可离线演练三种方案并生成报告。正式对比需要冻结的人工标注包及在线模型。

[前端说明](docs/frontend.md) · [接口约定](docs/api.md) · [人工标注](docs/benchmark.md) · [批量实验](docs/experiment.md) · [演练报告](docs/experiment-preview.md) · [开发计划](PLAN.md) · [剩余开发与验收规格](docs/remaining-spec.md)

## 评分
| 评分维度 | 满分 | 评分依据 | 求和示例 |
| --- | ---: | --- | ---: |
| 功能正确性 | 50 | 普通用例通过率 × 50 | 2/2 通过，50 分 |
| 边界意识 | 20 | 边界用例通过率 × 20 | 1/2 通过，10 分 |
| 逻辑结构 | 20 | 模型评价算法思路、控制流程、数据处理 | 10 分 |
| 代码质量 | 10 | 模型评价命名、规范、结构、简洁性 | 10 分 |

后端分别计算两项测试得分，校验模型分项后汇总。边界分只反映指定用例上的表现。源码中的潜在问题单独标注，不改变测试得分。报告会区分执行结果、主错误和附加错误。

| 报告字段 | 如何解读 |
| --- | --- |
| `verdict` | 程序执行结果。例如 `AC` 为通过，`WA` 为答案错误，`CE` 为编译错误 |
| `status=COMPLETED` | 评测流程已结束。编译失败也能完成诊断，此时没有数值成绩 |
| `status=PARTIAL` | 模型不可用或输出校验失败，保留已有的规则分项和诊断 |
| `status=FAILED` | 任务处理失败，例如找不到模拟数据或判题环境异常。系统故障不计入学生错误 |
| `scoreValid` | 为 `true` 时总分有效，包含零分。为 `false` 时界面用「—」表示无有效总分 |

「提交记录」显示每次提交的最新评测，「评测历史」逐轮保留报告。题目修改后，旧报告仍使用提交时的快照。学生只能查看自己的记录和公开样例明细，教师可以按学生筛选并查看完整测试数据。

## 真实判题与在线模型

判题和模型可独立配置。`npm run demo` 默认启用真实判题，设置 `JUDGE_MODE=MOCK` 可显式回放模拟结果。首次启动默认模拟模型，后续沿用教师保存的全站配置。只要任一模式为 `MOCK`，报告就会标记为模拟评测。

| `JUDGE_MODE` | 教师选择的模型模式 | 适用场景 |
| --- | --- | --- |
| `MOCK` | `MOCK` | 独立演示配置，回放预置程序的执行结果和反馈 |
| `DOCKER` | `MOCK` | 真实编译和测试。模型未匹配到示例时只保留规则结果 |
| `MOCK` | `ONLINE` | 使用预置执行证据调试在线模型 |
| `DOCKER` | `ONLINE` | 执行自编代码，并使用在线模型生成分项评分和反馈 |

### 教师配置模型

打开「模型接入」或访问 [教师配置页](http://127.0.0.1:5173/#/model-settings)。填写兼容 OpenAI Chat Completions 的服务根地址（例如 `https://api.openai.com/v1`）、服务商提供的模型 ID 和密钥。服务应支持 JSON 对象输出和 temperature=0。点击「测试连接」会发送一条简短请求。选择「在线模型」并保存后，新提交和复评使用该配置。密钥默认以圆点遮挡，教师点击眼睛按钮可查看当前或已保存的密钥，30 秒后自动隐藏。切换为模拟模式可保留密钥；「清除接入配置」会删除数据库中的密钥并恢复模拟。

教学服务不再从 .env 或 LLM_* 环境变量加载模型配置。旧部署首次升级需由教师重新录入。密钥使用 AES-GCM 加密后存入 MySQL，服务账号首次保存时自动生成 `~/.codelens/model.key`。迁移时分别备份数据库与该文件，限制访问权限，切勿放进代码仓库。丢失文件后可重新输入 API Key。远程部署请为教师页面和后端接口启用 HTTPS。独立演示的配置随临时库销毁。独立批量实验仍使用[单独的实验凭据](docs/experiment.md)，不会读取教学密钥。

## 注意
当前还处于项目的开发阶段，不考虑写论文，等整个项目开发完成之后再考虑写论文的事情
