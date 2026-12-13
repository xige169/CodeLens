"""CodeLens REST v1 client and command-line example. Python 3.10+, standard library."""

import argparse
from contextlib import contextmanager
from getpass import getpass
from http.cookiejar import CookieJar
import json
import os
from pathlib import Path
import sys
import time
from urllib.error import HTTPError
from urllib.parse import urlencode, urlsplit
from urllib.request import build_opener, HTTPCookieProcessor, HTTPRedirectHandler, Request


class NoRedirect(HTTPRedirectHandler):
    def redirect_request(self, *args):
        # Credentials and source code belong to the configured service only.
        return None


class CodeLens:
    def __init__(self, server="http://127.0.0.1:8080"):
        url = urlsplit(server)
        if (not url.hostname or url.username is not None or url.query or url.fragment
                or url.path not in ("", "/") or url.scheme not in ("http", "https")):
            raise ValueError("服务地址应为协议、主机和端口，例如 http://127.0.0.1:8080")
        if url.scheme == "http" and url.hostname not in ("localhost", "127.0.0.1", "::1"):
            raise ValueError("远程服务请使用 HTTPS")
        self.base = server.rstrip("/") + "/api/v1"
        self.http = build_opener(NoRedirect(), HTTPCookieProcessor(CookieJar()))

    def get(self, path, timeout=15):
        with self.http.open(self.base + path, timeout=timeout) as response:
            return json.load(response)

    def post(self, path, payload=None):
        # Login rotates the session and invalidates the previous token.
        token = self.get("/auth/csrf")["token"]
        request = Request(self.base + path, method="POST",
                          data=json.dumps(payload).encode() if payload is not None else None,
                          headers={"Content-Type": "application/json", "X-CSRF-TOKEN": token})
        with self.http.open(request, timeout=15) as response:
            body = response.read()
            return json.loads(body) if body else None

    @contextmanager
    def session(self, username, password):
        user = self.post("/auth/login", {"username": username, "password": password})
        try:
            yield user
        finally:
            try:
                self.post("/auth/logout")
            except OSError:
                print("退出会话失败，请检查服务连接。", file=sys.stderr)

    def problems(self, title=""):
        page = 1
        while True:
            params = urlencode(dict(title=title, status="PUBLISHED", page=page, pageSize=100))
            result = self.get("/problems?" + params)
            yield from result["items"]
            if not result["items"] or page * result["pageSize"] >= result["total"]:
                return
            page += 1

    def submit(self, problem_id, revision, source, allow_online=False):
        return self.post("/submissions", {"problemId": problem_id, "revision": revision,
                                          "language": "CPP17", "sourceCode": source, "allowOnline": allow_online})

    def demo(self, kind):
        for problem in self.problems("整数求和"):
            if problem["title"] != "整数求和":
                continue
            options = self.get(f"/problems/{problem['id']}/submission-options")
            if options["judgeMode"] != "MOCK" or options["llmMode"] != "MOCK":
                raise ValueError("演示仅适用于双 Mock 服务")
            for example in options["examples"]:
                if example["kind"] == kind:
                    return self.submit(problem["id"], problem["revision"], example["sourceCode"])
        raise ValueError("未找到匹配的整数求和示例，请核对预置题目版本和发布状态")

    def wait(self, evaluation_id, timeout=180):
        deadline = time.monotonic() + timeout
        path = f"/integrations/evaluations/{evaluation_id}"
        while (remaining := deadline - time.monotonic()) > 0:
            summary = self.get(path, timeout=min(remaining, 15))
            if summary["schemaVersion"] != "1.0" or summary["evaluationId"] != evaluation_id:
                raise ValueError("评测摘要版本或编号不匹配")
            if summary["status"] in ("COMPLETED", "PARTIAL", "FAILED"):
                return summary
            if summary["status"] not in ("PENDING", "COMPILING", "RUNNING", "EVALUATING"):
                raise ValueError("无法识别评测状态")
            time.sleep(min(0.5, max(0, deadline - time.monotonic())))
        raise TimeoutError(f"等待超时，可用 result {evaluation_id} 继续查询")


def positive(text):
    value = int(text)
    if value <= 0:
        raise argparse.ArgumentTypeError("请输入正整数")
    return value


def main():
    parser = argparse.ArgumentParser(description="CodeLens 外部接入示例")
    parser.add_argument("--server", default="http://127.0.0.1:8080")
    parser.add_argument("--user", default=os.getenv("CODELENS_USER"), help="已注册的用户名")
    parser.add_argument("--timeout", type=positive, default=180, help="轮询等待秒数")
    commands = parser.add_subparsers(dest="command", required=True)
    problems = commands.add_parser("problems", help="查询已发布题目编号、版本与站内链接")
    problems.add_argument("--title", default="")
    demo = commands.add_parser("demo", help="学生提交整数求和的双 Mock 示例")
    demo.add_argument("kind", choices=["BOUNDARY", "CE", "LOGIC"], default="BOUNDARY", nargs="?")
    submit = commands.add_parser("submit", help="学生提交 UTF-8 编码的 C++17 文件")
    submit.add_argument("problem_id", type=positive)
    submit.add_argument("revision", type=positive)
    submit.add_argument("file", type=Path)
    submit.add_argument("--online", action="store_true", help="允许发送源码给服务配置的在线模型")
    result = commands.add_parser("result", help="查询指定轮次的评测摘要")
    result.add_argument("evaluation_id", type=positive)
    args = parser.parse_args()
    if not args.user:
        parser.error("请设置 --user 或 CODELENS_USER")
    client = CodeLens(args.server)
    with client.session(args.user, os.getenv("CODELENS_PASSWORD") or getpass("CodeLens 密码: ")) as user:
        if args.command == "problems":
            rows = [dict(problemId=p["id"], revision=p["revision"], title=p["title"],
                         problemPath=f"/#/problems/{p['id']}") for p in client.problems(args.title)]
            print(json.dumps(rows, ensure_ascii=False, indent=2))
            return 0
        if args.command == "result":
            evaluation_id = args.evaluation_id
        else:
            if user["role"] != "STUDENT":
                raise ValueError("仅学生可提交代码")
            if args.command == "demo":
                ticket = client.demo(args.kind)
            else:
                options = client.get(f"/problems/{args.problem_id}/submission-options")
                if options["llmMode"] == "ONLINE" and not args.online:
                    raise ValueError("已开启在线模型。确认授权与费用后可追加 --online")
                # Preserve the exact line endings used to compute the source hash.
                source = args.file.read_bytes().decode("utf-8")
                ticket = client.submit(args.problem_id, args.revision, source, args.online)
            evaluation_id = ticket["evaluationId"]
            print(f"已受理提交 #{ticket['submissionId']}，可用 result {evaluation_id} 查询", file=sys.stderr)
        summary = client.wait(evaluation_id, args.timeout)
        print(json.dumps(summary, ensure_ascii=False, indent=2))
        return 0 if summary["status"] == "COMPLETED" else 3


if __name__ == "__main__":
    try:
        sys.exit(main())
    except HTTPError as error:
        hint = {401: "请检查账号或会话", 403: "角色或 CSRF 校验失败", 404: "记录不存在或无权访问",
                409: "题目版本变更，请重新获取题面并核对源码"}.get(error.code, error.reason)
        sys.exit(f"HTTP {error.code} · {hint}")
    except (OSError, ValueError, KeyError, EOFError) as error:
        sys.exit(f"接入失败 · {error}")
