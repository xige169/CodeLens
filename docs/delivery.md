# CodeLens 系统交付记录

2026-12-13 在 Linux、Java 21、Node 24、Chrome、Docker 与临时 MySQL 8.0 环境验收。按[快速启动](../README.md)保留数据，或用[独立演示](integration.md)创建临时环境。压缩包内含源码、backend/target/backend-1.0.0.jar 和 frontend/dist，不含本地密码、依赖缓存、数据库或模型密钥。源码和 JAR 包含教师私有材料，请限制分发。

## 验收范围

| 范围 | 结果 |
| --- | --- |
| 后端打包与测试 | 26 项通过，无跳过。覆盖 Spring HTTP 会话、权限、题目、提交、版本冲突、历史、复评、摘要、评分及模型响应校验。真实 Docker 逐用例比对 5 题 30 份程序，另验 OLE、MLE |
| 历史规则专项 | 已计入后端测试，ArchiveTest 通过。使用临时旧字典和当前字典检查同一提交的不同轮次，旧规则缺失时保留分数和编码 |
| 前端 | 类型检查和生产构建成功，Chrome 7 项通过。含教师模型配置和学生访问限制、移动端、隐藏用例、教师管理、复评、导出重试、版本冲突、缺失字典。零分、部分评分和缺失字典使用浏览器响应替身 |
| Python 客户端 | 5 项通过，含独立演示真实 HTTP 会话。重启后可重新注册同名用户，查询提交数为 0 |
| Benchmark 和实验 | 15 项通过，含临时数据库和本地模型替身。另用 Chrome 验证标注页导入导出，3 条临时测试标注通过 check，未纳入正式数据 |
| [离线演练](experiment-preview.md) | 3 方案 × 3 轮 × 500 份，完成 4,500 次，无失败或缺失。3,000 次模拟模型输出排除在效果统计外 |

## 复测

先安装前端依赖并确保 Docker 可访问。从仓库根目录依次执行。

```sh
docker build -t ai-judge-cpp:1 docker
TEST_DOCKER=true ./backend/mvnw -f backend/pom.xml package
npm --prefix frontend run build
PLAYWRIGHT_CHANNEL=chrome npm --prefix frontend run test:e2e
TEST_EXPERIMENT=true python3 -m unittest discover -s benchmark -v
python3 benchmark/tool.py check
python3 benchmark/experiment.py run --out benchmark/work/new-trial
```

实验输出使用新目录。客户端复测需另外启动独立演示，见[接入步骤](integration.md)。

## 版本与剩余依赖

D1 采用已确认的具体根因优先，未修改数值评分或正式字典。D2 的通用接口、客户端与演示已验证。D3 保持正式规则 1.0。升级前将当前 evaluation-standards 响应与 error-categories 响应中的 categories 合并为同一 JSON 对象，保存到 backend/src/main/resources/standards/1.0.json，再切换当前版本。重复版本会阻止启动。已存报告按 ruleVersion 查询，复评使用当前版本。

[验收规格](remaining-spec.md)中的 B1 仍需独立人工确认 500 份样本，本次没有载入正式标注。E1、E2 需要冻结包、授权模型和预算、独立实验库及人工评审。X1–X4 需要四个平台的版本化协议、测试身份和联调环境。本次未调用外部模型或回写成绩。论文按项目说明暂缓。

## 教师模型配置更新

教学模型凭据由教师在「模型接入」页录入。启动时自动创建 model_settings 表。旧版部署请重新录入，备份要求见 [README](../README.md)。本次后端测试通过本机 HTTP 模型替身核对鉴权、连接测试、密钥沿用、地址变更、配置版本冲突、学生授权和在线评测调用。未使用真实付费密钥。

## Docker 判题与在线评分联调

2026-12-13 通过独立学生账号在实际教学服务验证 Docker + deepseek-flash。线上模型调用 7 次均返回可用结果。以下分数仅代表当次输出，未评判模型与人工评分的一致性。

| 样例 | 判题结果 | 功能 / 边界 / 逻辑 / 质量 | 总分 |
| --- | --- | --- | --- |
| 正确求和 | AC | 50 / 20 / 20 / 10 | 100 |
| 32 位整数溢出 | WA | 50 / 10 / 17 / 9 | 86 |
| 输入流拼写错误 | CE | 全部为空 | 无 |
| 减法代替加法 | WA | 0 / 10 / 12 / 10 | 32 |
| 变量未声明、语法错误（浏览器提交） | CE | 全部为空 | 无 |
| 异常退出 | RE | 0 / 0 / 10 / 8 | 18 |
| 死循环 | TLE | 0 / 0 / 14 / 7 | 21 |

已按实际用例独立核算普通和边界通过率，核对可评分报告的七个模型子项、四个分项和总分，并在 Chrome 检查全部七轮的学生反馈与总分。RE 和 TLE 只要编译成功仍有逻辑和质量分。CE 保留编译信息和诊断。此前使用模拟判题而未命中预置数据的记录保持原样，可从「继续修改」载入原源码后重新提交。

常规 demo 启动默认使用 Docker 判题。独立演示与自动化浏览器测试继续使用 Mock 判题。教师页面默认只显示密钥占位圆点，点击查看时通过受保护的独立请求读取原文。此次回归测试通过 24 项后端测试（2 项独立 Docker 专项未在本轮 Maven 命令中启用）和 7 项 Chrome 测试。密钥查看与隐藏使用合成凭据测试。
