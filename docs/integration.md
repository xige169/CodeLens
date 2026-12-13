# 独立演示与 Python 接入

在仓库根目录使用 JDK 21、Docker Linux 引擎、Node.js 22.12+ 和 Python 3.10+。首次运行先执行 `npm --prefix frontend ci`。

1. 运行 `npm --prefix frontend run demo:isolated`。打开 http://127.0.0.1:5179/ 注册学生。另开隐私窗口，用 teacher 和终端本次密码登录。后端地址为 http://127.0.0.1:18183 。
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

按 Ctrl+C 停止独立演示，临时数据库随服务清理。重启可重新注册同名学生。常规 `npm --prefix frontend run demo` 使用持久卷和 5173、8080 端口。前端端口冲突可设置 WEB_PORT，后端端口冲突需先停止占用服务。修改预置题后示例失效，可启动全新的独立演示，保留原库。

电子书可使用 problems 输出的 problemPath，Code Lab 可调用 submit，Tutor 与 Course Harness 可按评测编号读取摘要。正式绑定学生、授权回写和去重需要各平台提供协议与联调环境。摘要本身无法证明学生身份。
