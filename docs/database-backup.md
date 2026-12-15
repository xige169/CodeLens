# MySQL 备份与恢复演练

正式升级前，先验证 **备份能恢复**，不要只看有没有文件。本工具面向 Linux、Python 3.10+、MySQL 8 客户端和 InnoDB，只备份指定库，不修改源库，不把密码作为命令行参数。生成的 gzip 不是加密文件。

## 备份

1. 在私有目录准备 `chmod 600` 的专用 MySQL 连接文件，只有 `[client]` 连接信息（如 `host`、`port`、`user`、`password` 和需要的 TLS 参数）。不要复用含有 `[mysqldump]` 输出或表筛选选项的全局文件，不要把它提交到 Git。给备份账号所需的最小库权限，例如 CodeLens 表的 `SELECT`；源库与还原库的账号分开。
2. 确认没有并行的架构升级或 DDL。正常 InnoDB 写入不需要停机，库结构变更时应先完成维护再执行。

   ```sh
   umask 077
   python3 scripts/backup_db.py --options /private/source.cnf --schema ai_judge \
     --output "/private/backups/ai_judge-$(date -u +%Y%m%dT%H%M%SZ).sql.gz"
   ```

   文件只有在转储成功后才会出现，权限为 0600，不覆盖已有文件。连接失败或转储中断时不会发布半份备份。源数据库账号、MySQL 服务配置和模型加密密钥不在 SQL 中；恢复在线配置所需的模型密钥须另行加密备份、分开保管。备份含源码和历史报告，不放到网页目录、PR 或公开链接。

## 发布前校验与离线复核

即使 `mysqldump` 以状态 0 退出，连错空库或账号只有部分表权限也可能产生不可用的文件。备份脚本在发布前读完整个 gzip，检查压缩校验、[当前建表脚本](../sql/schema.sql)中 13 张教学表的建表语句和转储结束标记。缺少任一项时返回非零，不发布该文件。迁移历史表可能在升级前不存在，不作为必需表。

成功后请把输出的 **SHA-256** 连同库名、日期及版本保存到与备份分开的可信记录中。复制归档后或恢复前可离线复核，不需要账号或数据库，不会执行 SQL：

```sh
python3 scripts/backup_check.py /private/backups/your-snapshot.sql.gz --sha256 "$RECORDED_SHA256"
```

将 `RECORDED_SHA256` 设为备份时记录的 64 位十六进制摘要。非零退出时停止恢复，检查文件、来源和权限。此前用本项目脚本生成、符合上述格式的完整归档可省略 `--sha256` 检查结构并计算当前摘要，但无法追溯历史改动；旧版表结构或其他工具生成的文件应使用对应版本工具在隔离库验证，不要直接丢弃。

摘要只能核对压缩文件字节，不是签名。结构检查不会验证行数、列定义、源库身份或 SQL 安全，也不能替代实际恢复演练。只检查来自可信渠道的备份。

## 在隔离库演练，不要覆盖现网

- 新建一个**空的**演练库及只对该库有权限的还原账号，核实独立的 `restore.cnf` 指向测试实例。以下示例名是 `codelens_restore_check`。
- 只还原自己生成、来源可信的 SQL。先验证压缩文件完整性，再在启用管道错误检测的 Bash 中还原：

  ```bash
  set -euo pipefail
  python3 scripts/backup_check.py /private/backups/your-snapshot.sql.gz --sha256 "$RECORDED_SHA256"
  gzip -dc /private/backups/your-snapshot.sql.gz |
    mysql --defaults-file=/private/restore.cnf --no-login-paths --database=codelens_restore_check
  ```

- 启动隔离的 CodeLens，连接测试库，禁用演示种子和真实模型调用。核对关键表数量、教师和学生登录、之前的真实提交流程与报告内容。若备份中已有在线模型设置，不要在演练环境提供可用在线密钥或主动提交评测；需要验收在线功能时再单独走受控流程。
- 记录备份日期、应用版本与验收结果；还原失败先保留原库和备份，不在生产库尝试覆盖。账户、触发器、事件和存储过程不属于此项目转储范围。
