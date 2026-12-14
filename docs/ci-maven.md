# Java 验证遇到 Maven Central 限流

[实验复核 PR 的首次构建](https://github.com/xige169/CodeLens/actions/runs/49153505444/attempts/1) 和 [提交队列 PR 的首次构建](https://github.com/xige169/CodeLens/actions/runs/49172317761/attempts/1) 都在运行测试前下载 Maven Surefire 插件 POM 时收到 Central 的 HTTP 429。两次手动重跑均成功。

仅 `Verify CodeLens` 的 Java 单元测试步骤使用 `.github/ci/maven_test.py`。它原样运行项目 Maven Wrapper 并逐行显示日志。仅当 Maven 以 1 退出、没有出现执行目标或测试开始的日志，且错误明确为官方 Central 下载 Surefire POM 的 429 时，才等待 30 秒并追加 `-U` 重试一次，让 Maven 重新检查失败的下载。第二次结果直接决定步骤状态，不清理缓存、不换镜像。

构建已开始执行、测试断言失败、编译错误、其他仓库或依赖、其他 HTTP 状态、取消和无法识别的日志均不会自动重试。若某次符合条件的构建恢复成功，工作流仍会保留第一次的日志和一条警告。浏览器工作流及在线模型验收不走这个步骤。

在 Linux 仓库根目录运行 `python3 -m unittest discover -s .github/ci -v` 可用本地模拟进程核对分支和命令，不需连接 Maven 仓库。
