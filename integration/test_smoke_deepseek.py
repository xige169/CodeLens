import io
import os
import unittest
from contextlib import contextmanager, redirect_stdout
from unittest.mock import patch

import smoke_deepseek


class DeepSeekSmokeTest(unittest.TestCase):
    @contextmanager
    def session(self, username, password):
        yield {"role": "TEACHER" if username == "teacher" else "STUDENT"}

    def test_guarded_setup_and_one_live_probe(self):
        for revision, judge in ((0, "MOCK"), (0, "DOCKER"), (7, "MOCK")):
            with self.subTest(revision=revision, judge=judge), patch.dict(os.environ, {
                "CODELENS_DEEPSEEK_SMOKE_KEY": "dummy-unit-test-value",
                "CODELENS_TEST_TEACHER_PASSWORD": "dummy-teacher-password",
                "CODELENS_SMOKE_JUDGE_MODE": judge,
            }), patch("smoke_deepseek.CodeLens") as factory, redirect_stdout(io.StringIO()) as output:
                client = factory.return_value
                client.session.side_effect = self.session
                client.problems.return_value = [{"title": "最大元素", "id": 3, "revision": 2}]
                client.get.side_effect = [
                    {"judgeMode": judge, "llmMode": "MOCK"},
                    {"revision": revision, "mode": "MOCK", "baseUrl": "", "model": "", "hasKey": False},
                ]
                client.verify_model.return_value = {"evaluationId": 1, "feedbackPresent": True}
                if revision:
                    with self.assertRaisesRegex(ValueError, "拒绝改写"):
                        smoke_deepseek.main()
                    client.put.assert_not_called()
                    client.verify_model.assert_not_called()
                else:
                    smoke_deepseek.main()
                    factory.assert_called_once_with("http://127.0.0.1:18184")
                    client.put.assert_called_once()
                    path, body = client.put.call_args.args
                    self.assertEqual((path, body["baseUrl"], body["model"]),
                                     ("/model-settings", "https://api.deepseek.com", "deepseek-flash"))
                    client.verify_model.assert_called_once_with(online=True, timeout=180)
                    self.assertNotIn("dummy-", output.getvalue())
