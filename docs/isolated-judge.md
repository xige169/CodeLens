# 分离教学 API 和 Docker 判题进程

适用环境：单机 Linux、JDK 21、一个教学 API 和一个常驻判题进程，使用同版本后端 JAR。**不再给教学 API 账号授予 Docker 权限**。这是可选的权限分离措施，不是运行任意不可信代码的完整隔离方案。先参考[部署说明](deployment.md)准备镜像、数据库和同源 HTTPS。

## 启动顺序

1. 由管理员准备两个不同的服务账号。只有 `codelens-judge` 可访问专用 Docker 引擎，优先使用受限的 rootless 引擎并核验资源限制确实生效。教学 API 账号不得读写 Docker socket、镜像、worker 程序及配置，也不能通过其他方式调用引擎。两者仅加入专用的 `codelens-ipc` 组用于本机通信，禁止其他账号加入。
2. 独立启动 worker；不要为它加载 API 的环境文件或模型密钥。下面是 systemd 服务的最小示意，路径和 Docker 引擎配置按本机调整。JAR 和服务定义由管理员管理，服务账号仅可读。

   ```ini
   [Service]
   User=codelens-judge
   Group=codelens-ipc
   RuntimeDirectory=codelens-judge
   RuntimeDirectoryMode=0750
   UMask=0007
   Environment=JUDGE_IMAGE=ai-judge-cpp:1
   ExecStart=/usr/bin/java -jar /opt/codelens/backend-1.0.0.jar --judge-worker /run/codelens-judge/worker.sock
   ```

   worker 仅检查本地判题镜像并监听 Unix socket，不启动 Spring、HTTP、数据库或模型。进程要求目录由自身拥有、权限为 0750，socket 权限为 0660。确保上级目录不可由教学 API 修改，不使用公共临时目录。端点认证依赖 Linux 文件系统权限；不要通过 TCP 转发这个 socket。进程不删除已有 socket，停止时由服务管理器清理专用运行目录。手动启动时，须先确认原进程已停止才能处理残留文件。
3. 教学 API 仍使用 `SPRING_PROFILES_ACTIVE=deployment`、`JUDGE_MODE=DOCKER`。额外设置 `JUDGE_SOCKET=/run/codelens-judge/worker.sock`，并确保两边 `JUDGE_IMAGE` 相同。先启动 worker 再启动 API。API 只验证协议和镜像标识，不会在本机调用 Docker。未配置 socket 时保留原本的开发机 Docker 路径；Mock 流程不使用这个进程。
4. 在隔离测试环境提交自编的正确解和编译错误解，核对报告中的环境、结果与错误说明。关闭 worker 后，配置了 socket 的 API 不会切回本机 Docker 或 Mock：部署模式启动检查失败，运行中的新判题任务会记录判题环境不可用。恢复 worker 后人工重新提交，不自动重放。现有 readiness 只反映应用和数据库，不保证 worker 持续可用。

## 数据边界与验收

每次连接处理一份提交，逐条传递输入。API 仅发送源码、资源上限、用例数及各用例输入。worker 不接收用户信息、参考解、预期输出、Docker 参数或客户端二进制，只在进程内复用本次编译结果。答案比对、规则与模型评测仍在 API 一侧。协议校验单题 1–100 组、100–10000 毫秒、64–512 MiB、每段源码或输入最多 65536 字符；握手、传输与编译或单例执行有独立超时。

[独立 CI](../.github/workflows/verify-isolated-judge.yml) 在一次性 GitHub Linux 执行机上创建不同 UID 的 worker 和 API 测试账号。worker 可读取判题镜像；API 账号连接 Docker socket 必须得到权限拒绝，且不得写入 IPC 目录。随后由该 API 账号运行真实的判题客户端测试，经 Unix socket 连接独立 JAR，核验 Docker 的 AC、CE、镜像不匹配及恢复。这不是完整 HTTP 服务或生产主机权限测试。复现：先启动测试 worker，在 `backend` 运行 `TEST_JUDGE_SOCKET=/run/codelens-judge/worker.sock ./mvnw -Dtest=IsolatedJudgeTest test`。CI 不替代目标主机上两个服务账号实际权限的核验；若 worker 仍有 rootful Docker 权限，应按主机高权限服务防护。不要把此方案直接视作公网开放许可。
