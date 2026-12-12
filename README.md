# AI 代码智能评测系统 · 第一阶段

面向程序设计教学的 C++17 代码评测后端。教师可以管理题目、参考答案和测试用例，学生提交代码后可查看执行结果、分项得分、错误诊断和修改建议。教师可复用原始判题证据发起复评，历史结果会保留。

本阶段提供 **38 个 REST 接口操作、5 道演示题和 30 份示例源码**。默认使用 Mock Judge 和 Mock LLM 回放预置样例，无需模型密钥。当前通过 Swagger UI 或脚本演示，学生和教师前端留到后续阶段。

| 服务 | 推荐运行方式 | 访问地址 |
| --- | --- | --- |
| MySQL 8.0 | Docker 容器 `ai-judge-mysql`，数据卷 `ai-judge-mysql-data` | `127.0.0.1:3307/ai_judge` |
| Java 21 后端 | 本机 Spring Boot 4.0 + MyBatis XML | `http://127.0.0.1:8080/api/v1` |
| 接口调试 | 后端启动后访问 | [Swagger UI](http://127.0.0.1:8080/swagger-ui/index.html) · [OpenAPI JSON](http://127.0.0.1:8080/v3/api-docs) |

- [接口与评分说明](docs/api.md)
- [实验统计口径](docs/experiment.md)
- [建表脚本](sql/schema.sql)
- [演示题与 30 份源码](backend/src/main/resources/mock/fixtures.json)
- [完整错误字典](backend/src/main/resources/prompts/categories.json)

## 快速启动

以下命令使用 **PowerShell 7**，从项目根目录执行。准备好 JDK 21 和 Docker Desktop 的 Linux 容器引擎。项目自带 Maven Wrapper，首次构建需要联网下载依赖。

### 已配置过的开发机

如果本机已有 `.local/Start.ps1`、相应的加密凭据、数据库容器和 JAR，直接执行下列命令。脚本会启动已有容器，等待数据库就绪，再在本机后台启动双 Mock 后端。

```powershell
.\.local\Start.ps1
```

运行日志在 `.local/backend.log` 和 `.local/backend-error.log`。初始教师用户名为 `teacher`，本机创建凭据的 Windows 用户可以用 `(Import-Clixml .\.local\teacher.xml).GetNetworkCredential().Password` 查看密码。请勿分享命令输出。`.local/` 不随 Git 分发，新检出的项目请按下面两步启动。

### 1. 首次创建 MySQL 容器

宿主机使用 3307 端口，保留 3306 给本机已有的 MySQL。记下应用账号 `ai_judge` 的密码。以下初始化命令只需执行一次。

```powershell
$env:MYSQL_ROOT_PASSWORD = Read-Host '设置 MySQL 管理员密码' -MaskInput
$env:MYSQL_PASSWORD = Read-Host '设置 ai_judge 的数据库密码' -MaskInput
docker run --detach --name ai-judge-mysql `
  --publish 127.0.0.1:3307:3306 `
  --mount type=volume,source=ai-judge-mysql-data,target=/var/lib/mysql `
  --env MYSQL_ROOT_PASSWORD --env MYSQL_DATABASE=ai_judge `
  --env MYSQL_USER=ai_judge --env MYSQL_PASSWORD --env TZ=Asia/Shanghai `
  --health-cmd 'MYSQL_PWD="$MYSQL_PASSWORD" mysql --protocol=TCP --host=127.0.0.1 --user=ai_judge --database=ai_judge --execute="SELECT 1" --silent' `
  --health-interval 10s --health-timeout 4s --health-retries 6 --health-start-period 40s `
  mysql:8.0 --character-set-server=utf8mb4 --collation-server=utf8mb4_0900_ai_ci
docker inspect --format '{{.State.Health.Status}}' ai-judge-mysql
```

等状态从 `starting` 变为 `healthy` 再启动后端。已有容器处于停止状态时运行 `docker start ai-judge-mysql` 即可。数据卷保留账号和业务数据，修改初始化变量不会重置已有密码。

也可以直接使用已有 MySQL 8 实例。请准备独立的 `ai_judge` 数据库和可建表、读写的账号，在下一步替换端口和用户名。使用已有数据库且双 Mock 运行时无需 Docker。

### 2. 构建并在本机启动后端

首次启动自动执行[建表脚本](sql/schema.sql)，创建教师并导入演示题。教师密码至少 8 个字符，最多 72 个 UTF-8 字节。后续启动可省略 `TEACHER_PASSWORD`，已有账号的密码不会被重置。

```powershell
$env:DB_URL = 'jdbc:mysql://127.0.0.1:3307/ai_judge?characterEncoding=utf8&connectionTimeZone=Asia/Shanghai'
$env:DB_USER = 'ai_judge'
$env:DB_PASSWORD = Read-Host '输入 ai_judge 的数据库密码' -MaskInput
$env:TEACHER_PASSWORD = Read-Host '首次创建 teacher 的密码' -MaskInput
$env:JUDGE_MODE = 'MOCK'
$env:LLM_MODE = 'MOCK'
.\backend\mvnw.cmd -f backend/pom.xml clean package
if ($LASTEXITCODE -eq 0) { java -jar backend/target/backend-1.0.0.jar }
```

如果已有 JAR，设置好数据库环境变量后可以直接执行 `java -jar backend/target/backend-1.0.0.jar`。也可以在 IDEA 中导入 `backend/pom.xml`，选择 JDK 21，给启动配置添加相同环境变量并运行 `AiJudgeApplication`。登录与 CSRF 操作见[接口说明](docs/api.md)。

前台运行时用 `Ctrl+C` 停止后端，再按需执行 `docker stop ai-judge-mysql` 停止数据库。切换判题或模型模式前请先停止旧的后端进程，保留数据库配置。

## 用样例验证

在另一个 PowerShell 7 窗口从项目根目录执行。每次调用会创建一个随机命名的学生账号，提交代码并轮询到评测结束，最后退出登录。账号和提交记录保留在数据库中。

```powershell
.\scripts\Smoke.ps1
.\scripts\Smoke.ps1 -Task SUM -Kind CE
.\scripts\Smoke.ps1 -Task MAX -Kind LOGIC
.\scripts\Smoke.ps1 -Task LEAP -Kind AC
```

双 Mock 模式下，默认样例为 SUM 的 32 位整数溢出。预期 `status=COMPLETED`，总分 **80**，主错误为 `BOUNDARY_ERROR / NUMERIC_OVERFLOW`。CE 样例仍会给出错误位置与修改建议，`scoreValid=false`，四个分项及总分均为 `null`。

| Task | 题目 | 可用 Kind |
| --- | --- | --- |
| SUM | 整数求和 | AC、CE、LOGIC、BOUNDARY、RE、STYLE |
| MAX | 最大元素 | AC、CE、LOGIC、BOUNDARY、RE、TLE |
| EVEN | 统计偶数 | AC、CE、LOGIC、BOUNDARY、RE、STYLE |
| ABS | 绝对值 | AC、CE、LOGIC、BOUNDARY、RE、TLE |
| LEAP | 闰年判断 | AC、CE、LOGIC、BOUNDARY、STYLE、TLE |

预置数据按题目标识、版本和源码 UTF-8 SHA-256 精确匹配，包括换行符。手工修改预置题或源码后不再匹配。Mock Judge 未命中时任务失败并提示原因。Mock LLM 未命中时已有规则结果保留，状态为 PARTIAL。新增题目的任意源码需要真实判题，完整智能评分还需要可用的在线模型。

## 评分与诊断

| 维度 | 满分 | 评分依据 |
| --- | ---: | --- |
| 功能正确性 | 50 | 普通测试用例通过率 |
| 边界意识 | 20 | 边界测试用例通过率，作为处理特殊输入能力的代理指标 |
| 逻辑结构 | 20 | 模型结合源码评价算法、控制流程与数据处理 |
| 代码质量 | 10 | 模型评价命名、规范、结构与简洁性 |

规则模块计算前两项和总分。模型可以指出源码中潜在的边界遗漏，无法改写测试得分。系统分别保存执行状态、主错误和附加标签。编译失败样本参与诊断和教学反馈评价，排除在数值评分实验之外。两种评分覆盖率的分母见[实验口径](docs/experiment.md)。

## 可选的真实判题

在项目根目录启动 Docker Desktop 的 Linux 容器引擎，构建镜像，修改环境变量并重启应用。

```powershell
docker build -t ai-judge-cpp:1 ./docker
$env:JUDGE_MODE = 'DOCKER'
java -jar backend/target/backend-1.0.0.jar
```

每份源码在非特权容器编译一次，每个用例启用独立容器。禁用网络、宿主目录挂载和额外权限。编译限制为 15 秒、768 MiB，运行默认 2 秒、256 MiB，单用例标准输出最多 1 MiB。可执行文件通过标准流中转，预期答案保留在后端。超时判定以容器内程序运行的墙钟时间为准。隔离环境面向本机开发、演示和可信课程样本。面向公网开放前需要进一步隔离执行节点并评审运行环境。

## 可选的在线模型

```powershell
$env:LLM_MODE = 'ONLINE'
$env:LLM_BASE_URL = Read-Host '兼容接口根地址，包含服务所需的 /v1 等前缀'
$env:LLM_MODEL = Read-Host '模型名称'
$env:LLM_API_KEY = Read-Host '服务密钥' -MaskInput
java -jar backend/target/backend-1.0.0.jar
```

系统会追加 `/chat/completions`，要求支持 JSON 对象响应和 temperature=0。只对本机测试服务允许 HTTP。在线模式会向配置的提供方传输题目、参考答案、学生源码、编译日志、公开样例与测试摘要，可能产生费用。先确定数据授权。隐藏用例不发送原始输入、预期或实际输出。数据库保存模型请求和响应以供复现，应限制访问。线上失败不会自动改用模拟模型。

## 配置与测试

| 环境变量 | 默认或用途 |
| --- | --- |
| DB_URL | `jdbc:mysql://127.0.0.1:3306/ai_judge?characterEncoding=utf8&connectionTimeZone=Asia/Shanghai` |
| DB_USER、DB_PASSWORD | 默认用户 ai_judge，密码需自行配置 |
| PORT、BIND_ADDRESS | 8080、127.0.0.1 |
| TEACHER_USERNAME、TEACHER_PASSWORD | 默认用户名 teacher，仅首次建号使用密码 |
| SEED_DEMO | true，关闭时不再初始化缺失的演示题 |
| JUDGE_MODE、JUDGE_IMAGE | MOCK 或 DOCKER，镜像默认 ai-judge-cpp:1 |
| LLM_MODE | MOCK 或 ONLINE |

从项目根目录执行 `.\backend\mvnw.cmd -f backend/pom.xml test`，默认使用独立内存数据库和本地 HTTP 模型替身，无需真实模型密钥。

完整集成测试需要先构建判题镜像，并单独创建 **`ai_judge_test` 测试库**，为测试用户授予建表与读写权限。下面以 3307 端口为例。集成测试会保留测试账号、题目和评测记录，请勿指向业务库。

```powershell
$env:TEST_DB_URL = 'jdbc:mysql://127.0.0.1:3307/ai_judge_test?characterEncoding=utf8'
$env:TEST_DB_USER = Read-Host '测试库用户名'
$env:TEST_DB_PASSWORD = Read-Host '测试库密码' -MaskInput
$env:TEST_DOCKER = 'true'
.\backend\mvnw.cmd -f backend/pom.xml clean verify
```

完整验收包含 30 份源码逐用例比较、额外的内存与输出超限、账号权限、隐藏用例、历史快照、模型异常与样本统计。批量实验、另外两种基线、前端和论文属于后续阶段。
