# 独立演示与 Python 接入

在仓库根目录使用 JDK 21、Docker Linux 引擎、Node.js 22.12+ 和 Python 3.10+。首次运行先执行 `npm --prefix frontend ci`。

1. 运行 `npm --prefix frontend run demo:isolated`。打开 http://127.0.0.1:5179/ 注册学生。另开隐私窗口，用 teacher 和终端提示的临时文件中的密码（类 Unix 系统权限为 0600；Windows 继承用户临时目录的访问权限；正常退出或按 Ctrl+C 后删除）登录。后端地址为 http://127.0.0.1:18183 。
2. 在「整数求和」原样提交边界错误示例。预期 WA、数值溢出、四项 50/10/10/10、总分 80。编译错误示例应有诊断且无成绩。下载 JSON，对照[接口摘要](api.md)。
3. 教师核对隐藏用例并复评，学生从评测历史分别打开两轮报告。学生不能查看隐藏输入输出。教师复评后旧摘要不变。
4. 在另一终端执行以下命令。将 alice 换成刚注册的账号，编号换成实际值。密码由终端询问，自动化可注入 CODELENS_PASSWORD。远端服务必须使用 HTTPS，地址不含路径或凭据。

```sh
export CODELENS_USER=alice
python3 integration/codelens.py --server http://127.0.0.1:18183 problems
python3 integration/codelens.py --server http://127.0.0.1:18183 demo BOUNDARY
python3 integration/codelens.py --server http://127.0.0.1:18183 demo CE
python3 integration/codelens.py --server http://127.0.0.1:18183 result 8
CODELENS_TEST_PORT=18183 python3 -m unittest discover -s integration -v
```

自编程序应连接启用 Docker 判题的服务。例如 `python3 integration/codelens.py submit 1 2 main.cpp` 使用默认本机 8080 端口，题号 1、版本 2，保留 UTF-8 源文件换行。在线模型会收到源码并可能计费，取得授权后追加 `--online`。登录过期时重新登录，用 result 查询原编号。

### 验收在线模型（一次固定样例）

使用本机独立演示，不要连接课堂或生产数据库。用教师账号打开「模型接入」，填服务地址、模型 ID 和密钥，测试连接后选择在线并保存。例如 DeepSeek 的服务地址为 `https://api.deepseek.com`，模型 ID 为 `deepseek-flash`；以[服务商当前文档](https://api-docs.deepseek.com/)为准。直接在页面输入密钥，不要放进命令、聊天、Git 或截图。

```sh
python3 integration/codelens.py --server http://127.0.0.1:18183 --user alice verify-model --online
```

命令用学生账号提交项目自带的「最大元素」正确源码，只提交一次，不自动重试。通过条件是评测完成、判题 AC、规则分 50/20、取得模型分项和非空教学反馈，且报告明确标记 `llmMode=ONLINE`。输出评测编号、得分和来源标记，不打印密钥、模型原文或反馈正文。如果 `judgeMode=MOCK`，这是「预置判题证据 + 真实模型」，**不是**真实编译；要同时验证两者需用启用 Docker 判题的隔离实例。没有密钥时用 `verify-model --mock` 验证链路，它会拒绝误向在线模型提交。

也可以在 GitHub 仓库的 **Settings → Secrets and variables → Actions** 保存专用、限额的 `CODELENS_DEEPSEEK_SMOKE_KEY`。合入默认分支后，在 **Actions → Verify DeepSeek evaluation → Run workflow** 手动运行。默认使用 `DOCKER` 真实判题，如只排查模型可选 `MOCK`。只在 `master` 的临时 MySQL 环境中运行一次，不读取教学库，不在普通 PR 或计划任务上自动消耗密钥。

演示启动器和 Docker / 在线冒烟工作流为每次本机启动生成独立的 `CODELENS_LAUNCH_ID`（非敏感 UUID）。只有就绪接口的 `X-CodeLens-Launch-Id` 响应头匹配，且返回 HTTP 200 和 `{"status":"UP"}` 时才继续，不跟随重定向。标识不符时检查后端端口是否已被其他服务占用，不要向该地址提交登录信息。此检查避免误连旧进程，不是身份认证；日常部署无需设置该变量，未设置时不返回此响应头。

按 Ctrl+C 停止独立演示，临时数据库随服务清理。重启可重新注册同名学生。常规 `npm --prefix frontend run demo` 使用持久卷和 5173、8080 端口。前端端口冲突可设置 `WEB_PORT`，后端端口冲突需先停止占用服务。Maven 后端默认最多等待 240 秒；首次下载依赖确实较慢时，可在启动前设 `CODELENS_STARTUP_TIMEOUT_MS=360000` 后重试。修改预置题后示例失效，可启动全新的独立演示，保留原库。

电子书可使用 problems 输出的 problemPath，Code Lab 可调用 submit，Tutor 与 Course Harness 可按评测编号读取摘要。正式绑定学生、授权回写和去重需要各平台提供协议与联调环境。摘要本身无法证明学生身份。
