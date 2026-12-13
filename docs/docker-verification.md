# Docker 判题回归

GitHub Actions 的 **Verify Docker Judge** 在主分支推送，以及改动判题、评测或相关数据路径的 PR 上，使用 GitHub 的独立 Linux 执行机。它不访问在线模型，不读 DeepSeek 密钥，不向外开放服务。

- 构建判题镜像，用真实 GCC 编译并执行仓库自编的 30 份样例，按用例核对结果；还检查内存上限与输出上限。
- 用独立 MySQL 启动真实 Spring 后端，通过学生 API 提交自编的「最大元素」样例，验收真实 Docker 判题来源、规则得分和 Mock 模型反馈。
- 两步均通过才表示 Docker 判题回归通过；这不代替开启线上模型的联合验收，也不证明运行未经信任的代码已经适合对公网开放。

本地在 Linux Docker 和 JDK 21 可用时，可重现判题层：

```sh
docker build -t ai-judge-cpp:1 ./docker
TEST_DOCKER=true ./backend/mvnw -B -ntp -f backend/pom.xml -Dtest=DockerJudgeTest test
```

真实在线模型与 Docker 判题的联合验收，使用受控的 [Verify DeepSeek evaluation](integration.md) 独立流程。
