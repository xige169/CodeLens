# CodeLens · AI 代码智能评测系统

CodeLens 面向 C++17 程序设计教学。学生在浏览器里编写和提交代码，通过测试结果、分项得分和源码定位了解哪里需要修改。教师可以出题、管理公开与隐藏用例，查看学生提交，并用同一份判题结果发起多轮评测。

[快速体验](#快速体验) · [读懂评测报告](#读懂评测报告) · [本地开发](#本地开发) · [真实判题与在线模型](#真实判题与在线模型) · [构建与测试](#构建与测试)

## 快速体验

准备 **JDK 21** 和 **Node.js 22.12 或更高版本**。将 `JAVA_HOME` 指向 JDK，或确保终端能找到 `java`。仓库自带 Maven Wrapper，首次运行需要联网下载依赖。演示无需安装 MySQL、Docker 或配置模型密钥。

从仓库根目录执行以下命令。

```sh
cd frontend
npm ci
npm run demo
```

浏览器打开 [http://127.0.0.1:5173](http://127.0.0.1:5173/)。演示命令会构建前端并启动 Spring Boot 后端，使用 H2 内存数据库。**按 Ctrl+C 停止后，演示账号、题目修改和评测记录会清空。** 如需保留数据，请使用 [MySQL 开发环境](#本地开发)。

### 体验学生提交和教师复评

1. 点击「学生注册」，创建账号并进入「练习题库」。打开「整数求和」，点击「载入边界错误示例」，原样提交。
2. 查看评测报告。预期总分 **80 分**，主错误为「边界错误 · 数值溢出」。展开「查看评分依据」，再到「测试详情」核对普通用例和边界用例的通过情况。
3. 退出学生账号，用演示教师账号 `teacher` 和密码 `teacher-test-pw` 登录。在「提交记录」打开刚才的报告，查看隐藏用例详情，点击「发起复评」。
4. 点击「本次提交的全部评测」，对照两轮报告。教师复评沿用原来的编译和测试结果。学生点击「继续修改」并重新提交后，系统会创建一条新的提交记录。

演示使用模拟判题和模拟模型，按题目标识、版本和源码哈希精确匹配。**改动源码、换行符或题目版本都可能导致匹配失败。** 仓库含 [5 道题和 30 份示例源码](backend/src/main/resources/mock/fixtures.json)，练习页只提供逻辑错误和边界错误两类示例。要执行自己编写的程序，请启用 [Docker 判题](#真实判题与在线模型)。

## 读懂评测报告

判题记录编译和逐个用例的执行情况。评测结合这些证据与源码生成分数、诊断和教学反馈。当前实现的评测方案为 `RULE_LLM`。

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

## 本地开发

前端使用 Vue 3、TypeScript、Vite 和 CodeMirror。后端使用 Java 21、Spring Boot 4、Spring Security 与 MyBatis XML。开发时前后端分别启动，浏览器通过 Vite 代理访问 `/api/v1`，使用 Cookie 会话和 CSRF 令牌。

| 运行方式 | 前端 | 后端 | 数据库 |
| --- | --- | --- | --- |
| `npm run demo` | 5173 | 18180 | H2 内存库，停止后清空 |
| 后端 + `npm run dev` | 默认 5173 | 默认 8080 | MySQL 8.0，持久保存 |
| `npm run test:e2e` | 5178 | 18182 | 独立的 H2 内存库 |

切换到开发环境前先停止演示。以下命令均从仓库根目录开始。

### 1. 准备 MySQL

已有 MySQL 8.0 时，创建 `ai_judge` 数据库，并为应用账号授予该库的建表和读写权限。默认连接地址是 `127.0.0.1:3306`。

<details>
<summary>使用 Docker 新建 MySQL 并映射到本机 3307 端口（可选）</summary>

在 Bash 或 Zsh 中执行。记下应用账号的密码，启动后端时使用同一密码。

```sh
printf 'MySQL 管理员密码：'
read -rs MYSQL_ROOT_PASSWORD
printf '\nai_judge 数据库密码：'
read -rs MYSQL_PASSWORD
printf '\n'
export MYSQL_ROOT_PASSWORD MYSQL_PASSWORD

docker run --detach --name ai-judge-mysql \
  --publish 127.0.0.1:3307:3306 \
  --mount type=volume,source=ai-judge-mysql-data,target=/var/lib/mysql \
  --env MYSQL_ROOT_PASSWORD --env MYSQL_DATABASE=ai_judge \
  --env MYSQL_USER=ai_judge --env MYSQL_PASSWORD --env TZ=Asia/Shanghai \
  mysql:8.0 --character-set-server=utf8mb4 --collation-server=utf8mb4_0900_ai_ci

unset MYSQL_ROOT_PASSWORD MYSQL_PASSWORD
docker logs --tail 20 ai-judge-mysql
```

等待 MySQL 初始化完成。后续使用 `docker start ai-judge-mysql` 和 `docker stop ai-judge-mysql` 管理已有容器。数据卷会保留数据库和账号。

</details>

### 2. 启动后端

首次启动会执行[建表脚本](sql/schema.sql)、创建教师并导入演示题。默认教师用户名为 `teacher`。首次设置的密码至少 8 个字符，最多 72 个 UTF-8 字节。已有账号的密码不会因重启而重置。

以下示例使用 3306 端口。使用上面的 Docker 数据库时，将 `DB_URL` 中的端口改为 **3307**。

**Bash / Zsh**

```sh
export DB_URL='jdbc:mysql://127.0.0.1:3306/ai_judge?characterEncoding=utf8&connectionTimeZone=Asia/Shanghai'
export DB_USER=ai_judge
printf '数据库密码：'
read -rs DB_PASSWORD
printf '\n首次创建教师的密码：'
read -rs TEACHER_PASSWORD
printf '\n'
export DB_PASSWORD TEACHER_PASSWORD
./backend/mvnw -f backend/pom.xml spring-boot:run
```

<details>
<summary>Windows PowerShell 7</summary>

```powershell
$env:DB_URL = 'jdbc:mysql://127.0.0.1:3306/ai_judge?characterEncoding=utf8&connectionTimeZone=Asia/Shanghai'
$env:DB_USER = 'ai_judge'
$env:DB_PASSWORD = Read-Host '数据库密码' -MaskInput
$env:TEACHER_PASSWORD = Read-Host '首次创建教师的密码' -MaskInput
.\backend\mvnw.cmd -f backend/pom.xml spring-boot:run
```

</details>

后端默认监听 `127.0.0.1:8080`。可通过 `BIND_ADDRESS` 和 `PORT` 调整地址，通过 `TEACHER_USERNAME` 指定教师用户名。设置 `SEED_DEMO=false` 可关闭演示题初始化。完整默认值见 [application.yml](backend/src/main/resources/application.yml)。

### 3. 启动前端

另开终端，从仓库根目录执行。已安装依赖且锁文件没有变化时可跳过 `npm ci`。

```sh
cd frontend
npm ci
npm run dev
```

打开终端显示的地址，默认是 [http://127.0.0.1:5173](http://127.0.0.1:5173/)。如果后端端口有变化，请在前端启动前设置 `BACKEND_URL`，例如 `http://127.0.0.1:9090`，省略 `/api/v1`。

教师在「题目管理」创建草稿，保存参考答案，至少添加一条普通用例和一条边界用例后即可发布。用例类别与公开属性独立设置。隐藏用例的特征摘要对学生可见，请勿填入答案。

## 真实判题与在线模型

判题和模型可独立配置。**`npm run demo` 固定使用双 Mock**。只要任一模式为 `MOCK`，报告就会标记为模拟评测。

| `JUDGE_MODE` | `LLM_MODE` | 适用场景 |
| --- | --- | --- |
| `MOCK` | `MOCK` | 默认配置，回放预置程序的执行结果和反馈 |
| `DOCKER` | `MOCK` | 真实编译和测试。模型未匹配到示例时只保留规则结果 |
| `MOCK` | `ONLINE` | 使用预置执行证据调试在线模型 |
| `DOCKER` | `ONLINE` | 执行自编代码，并使用在线模型生成分项评分和反馈 |

以下命令适用于 Bash 和 Zsh。先停止开发环境的后端，在同一终端保留数据库配置，按需设置下面一项或两项，最后重新运行 `./backend/mvnw -f backend/pom.xml spring-boot:run`。

**Docker 判题**需要后端进程能调用 Docker CLI 和 Linux 容器引擎。在仓库根目录构建镜像，然后设置判题模式。

```sh
docker build -t ai-judge-cpp:1 ./docker
export JUDGE_MODE=DOCKER
```

后端默认使用 `ai-judge-cpp:1`，可通过 `JUDGE_IMAGE` 更换镜像。每次提交编译一次，每条用例在独立的非特权、禁网容器中运行。编译限制为 15 秒和 768 MiB，单用例默认限制为 2 秒和 256 MiB，标准输出上限为 1 MiB。当前执行环境面向本机开发和可信课程样本，后台任务按单实例设计。

**在线模型**需要兼容 Chat Completions 的服务，支持 JSON 对象响应和 `temperature=0`。以下命令将地址和密钥从终端读入后端环境。

```sh
export LLM_MODE=ONLINE
printf '模型服务根地址（含服务所需的 /v1 等前缀）：'
read -r LLM_BASE_URL
printf '模型名称：'
read -r LLM_MODEL
printf '模型密钥：'
read -rs LLM_API_KEY
printf '\n'
export LLM_BASE_URL LLM_MODEL LLM_API_KEY
```

后端自动追加 `/chat/completions`，远程服务需使用 HTTPS。在线评测和复评可能产生费用。启用前请确认有权向提供方发送题面、参考答案、学生源码、编译日志、公开样例和测试摘要。隐藏用例的原始输入输出不会发送。数据库保留模型请求与响应，需限制访问。在线调用失败时不会自动切换为模拟反馈。

## 构建与测试

除特别说明外，以下命令从仓库根目录执行。Windows 下将 `./backend/mvnw` 换为 `.\backend\mvnw.cmd`。

| 目标 | 命令 |
| --- | --- |
| 后端单元与接口测试 | `./backend/mvnw -f backend/pom.xml test` |
| 后端打包 | `./backend/mvnw -f backend/pom.xml clean package`，生成 `backend/target/backend-1.0.0.jar` |
| 前端安装依赖 | `npm --prefix frontend ci` |
| 前端类型检查与生产构建 | `npm --prefix frontend run build`，生成 `frontend/dist/` |
| 浏览器端到端测试 | 在 `frontend/` 首次运行 `npx playwright install chromium`，再执行 `npm run test:e2e`。已安装 Chrome 时也可设置 `PLAYWRIGHT_CHANNEL=chrome` 跳过下载 |

后端测试默认使用 H2 和本地模型替身。构建 `ai-judge-cpp:1` 镜像并设置 `TEST_DOCKER=true` 可启用 Docker 测试。通过 `TEST_DB_URL`、`TEST_DB_USER`、`TEST_DB_PASSWORD` 可改用独立的 MySQL 测试库。测试会写入账号、题目与评测记录，请勿指向业务库。

已启动后端时，也可以用 [PowerShell 7 冒烟脚本](scripts/Smoke.ps1) 创建随机命名的学生账号并提交示例。脚本会退出登录，账号和记录仍留在当前数据库中。

```powershell
# 本地演示环境，提交整数求和的边界错误示例
.\scripts\Smoke.ps1 -Port 18180

# 开发环境，验证编译失败时仍有诊断且无数值成绩
.\scripts\Smoke.ps1 -Port 8080 -Task SUM -Kind CE
```

## 项目导航

| 路径 | 内容 |
| --- | --- |
| [frontend/](frontend/) | 学生端、教师端、演示脚本与 Playwright 测试 |
| [backend/](backend/) | 身份认证、题库、异步判题、评分、模型调用和历史记录 |
| [docker/](docker/) · [sql/](sql/) | C++17 判题镜像、执行脚本和数据库表结构 |
| [前端说明](docs/frontend.md) · [接口约定](docs/api.md) | 页面操作、部署、会话、请求字段与结果解释 |
| [术语](CONTEXT.md) · [实验统计口径](docs/experiment.md) | 提交与评测的区别、评分资格和覆盖率计算 |
| [评分提示词](backend/src/main/resources/prompts/review.txt) · [错误字典](backend/src/main/resources/prompts/categories.json) | 模型输出要求、一级错误类别与二级类型 |

当前后端提供 39 个 REST 接口操作。开发环境启动后可访问 [Swagger UI](http://127.0.0.1:8080/swagger-ui/index.html) 和 [OpenAPI JSON](http://127.0.0.1:8080/v3/api-docs)。演示环境对应的后端端口为 `18180`。

现有样例用于开发验收。[开发计划](PLAN.md)中的正式 Benchmark、独立人工标注和多方案批量对比实验属于后续工作。
