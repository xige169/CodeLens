# 部署与上线前检查

`npm run demo` 与 `demo:isolated` 是开发和演示入口；它们不等于正式部署。以下配置用于**可信的内部环境**：后端单实例、MySQL 持久化、同源 HTTPS 反向代理。不要把 Maven 开发进程、MySQL 或 Docker 管理接口暴露到公网。

## 准备与启动

1. [备份现有 MySQL 库并校验归档](database-backup.md)。教师已保存在线模型配置时，另行备份模型加密密钥文件并限制访问。把数据库备份和密钥分开保管，先在独立环境演练恢复。
2. 准备 JDK 21、Node.js 22.12+、Linux Docker 引擎。构建前端和后端，构建判题镜像：

   ```sh
   npm --prefix frontend ci
   npm --prefix frontend run build
   ./backend/mvnw -B -f backend/pom.xml package
   docker build -t ai-judge-cpp:1 ./docker
   ```

3. 由进程管理器启动后端。用权限受限的环境文件提供 `DB_URL`、`DB_USER`、`DB_PASSWORD`、首次启动的 `TEACHER_PASSWORD`，设置 `APP_MODEL_KEY_FILE` 指向持久化、安全的路径。不在命令历史或仓库中填写真实密钥。

   ```sh
   SPRING_PROFILES_ACTIVE=deployment JUDGE_MODE=DOCKER \
     java -jar backend/target/backend-1.0.0.jar
   ```

   `deployment` 默认不导入演示题，要求 Docker 判题并检查镜像可访问。它关闭 Swagger/OpenAPI、启用只经 HTTPS 发送的会话 Cookie。数据库和判题模式都需由运维显式配置；是否开启在线模型仍由教师决定。首次升级请先读下面的数据库升级说明。
4. 反向代理在同一个 HTTPS 域名下提供 `frontend/dist/`，将 `/api/` 原路径转发到后端的本机地址。不要将 `/api/v1/health/ready` 暴露给公网；用本机，或仅限内部监控读取它。部署后检查 HTTPS 登录和提交路径。

## 验收与故障

- `curl --fail http://127.0.0.1:8080/api/v1/health/ready`：初始化完成且 MySQL 可连接时返回 200 和 `{"status":"UP"}`，不可用时返回 503。它不创建会话，不发送在线模型请求，也不证明 Docker 容器能完成判题。
- 用只包含自编样例的环境验收一次真实编译、测试与报告；有线上评测授权时再按[接入验收](integration.md)让同一轮走真实模型。报告应明确区分真实执行、Mock、部分评分和系统故障。
- 当前后端仅支持单实例消费任务，不要用启动多个进程代替扩容。

面向不受信任的外部学生前，仍需把判题权限从教学 API 隔离出来，定义模型日志访问和保留期限，并验证数据升级与恢复。完成这些之前不要对公网开放课堂服务。

## 数据库版本升级与回退

1. 先停旧后端并备份数据库；在测试库还原并演练。使用现有版本第一次升级时，数据库连接账号需要能在 CodeLens 库上建表并为 `evaluation` 增加索引（MySQL `INDEX` 权限）。迁移期间不要并行启动业务实例，也不要手工改版本记录。
2. 新后端在对外就绪前检查并升级数据库。V1 补齐用于排队的 `evaluation.idx_evaluation_queue (status,id)`，新库和已手动升级的旧库只记录版本，不会重复创建索引。可查 `SELECT version, name, applied_at FROM codelens_schema_history ORDER BY version;` 核对结果。
3. MySQL 的 DDL 不会随事务回滚。若升级在完成 DDL 后中断，重启可确认结构后补记版本；若出现同名异构索引、版本记录不一致或数据库版本过高，后端会停止启动。不要清空版本记录来绕过检查。先按错误排查，必要时恢复备份并用对应版本启动，再核验题目、历史提交和评测报告。
