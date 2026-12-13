"""Opt-in hosted CI smoke test, strictly for its disposable app and MySQL."""
import json
import os
import secrets
import sys
from urllib.error import HTTPError

from codelens import CodeLens


def main():
    key = os.environ.pop("CODELENS_DEEPSEEK_SMOKE_KEY", "").strip()
    teacher_password = os.environ.pop("CODELENS_TEST_TEACHER_PASSWORD", "")
    judge_mode = os.environ.get("CODELENS_SMOKE_JUDGE_MODE", "MOCK")
    if not key or not teacher_password:
        raise ValueError("缺少在线验收密钥或独立环境教师密码。")
    if judge_mode not in ("MOCK", "DOCKER"):
        raise ValueError("在线验收的判题模式无效。")
    client = CodeLens("http://127.0.0.1:18184")
    account = {"username": "deepseek-smoke-" + secrets.token_hex(8), "password": secrets.token_hex(16)}
    client.post("/auth/register", account)

    with client.session(**account):
        problems = [item for item in client.problems("最大元素") if item["title"] == "最大元素"]
        if len(problems) != 1 or problems[0]["revision"] != 2:
            raise ValueError("模型验收要求未经修改的独立预置题。")
        options = client.get(f"/problems/{problems[0]['id']}/submission-options")
        if (options["judgeMode"], options["llmMode"]) != (judge_mode, "MOCK"):
            raise ValueError("仅允许在判题模式匹配且尚未启用在线模型的独立环境进行验收。")

    with client.session("teacher", teacher_password) as teacher:
        if teacher["role"] != "TEACHER":
            raise ValueError("独立模型验收教师身份不匹配。")
        current = client.get("/model-settings")
        if current != {"revision": 0, "mode": "MOCK", "baseUrl": "", "model": "", "hasKey": False}:
            raise ValueError("模型接入已被设置过，拒绝改写；请创建全新的临时数据库。")
        client.put("/model-settings", {
            "revision": current["revision"], "mode": "ONLINE", "baseUrl": "https://api.deepseek.com",
            "model": "deepseek-flash", "apiKey": key,
        })
    del key

    with client.session(**account):
        result = client.verify_model(online=True, timeout=180)
        print(json.dumps(result, ensure_ascii=False, indent=2))


if __name__ == "__main__":
    try:
        main()
    except HTTPError as error:
        sys.exit(f"在线模型验收失败：应用返回 HTTP {error.code}。未输出响应正文。")
    except (ValueError, TimeoutError) as error:
        sys.exit(f"在线模型验收失败：{error}")
    except (OSError, KeyError):
        sys.exit("在线模型验收失败：应用连接不可用或返回缺少必需字段。")
