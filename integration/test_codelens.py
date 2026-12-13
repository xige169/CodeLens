"""Local tests. Set CODELENS_TEST_PORT only for an isolated dual-Mock backend."""
import os
import unittest
from unittest.mock import patch
from urllib.error import HTTPError
from uuid import uuid4

from codelens import CodeLens


class ClientTest(unittest.TestCase):
    def setUp(self):
        self.client = CodeLens()

    def test_demo_checks_both_modes_before_submitting(self):
        for judge, llm in (("MOCK", "ONLINE"), ("DOCKER", "MOCK")):
            options = dict(judgeMode=judge, llmMode=llm, examples=[dict(kind="CE", sourceCode="bad")])
            with patch.object(self.client, "problems", return_value=[dict(title="整数求和", id=5, revision=2)]), \
                    patch.object(self.client, "get", return_value=options), \
                    patch.object(self.client, "submit") as submit:
                with self.assertRaisesRegex(ValueError, "双 Mock"):
                    self.client.demo("CE")
                submit.assert_not_called()

    def test_wait_tracks_one_round_and_stops_on_partial_or_failed(self):
        for status in ("PARTIAL", "FAILED"):
            reply = dict(schemaVersion="1.0", evaluationId=7, status=status)
            with patch.object(self.client, "get", side_effect=[dict(reply, status="RUNNING"), reply]) as get, \
                    patch("codelens.time.sleep"):
                self.assertEqual(self.client.wait(7), reply)
                self.assertEqual([call.args[0] for call in get.call_args_list], ["/integrations/evaluations/7"] * 2)

    def test_reject_unknown_responses_and_do_not_resubmit_on_timeout(self):
        for changed in (dict(evaluationId=8), dict(schemaVersion="2.0"), dict(status="UNKNOWN")):
            reply = dict(schemaVersion="1.0", evaluationId=7, status="COMPLETED") | changed
            with patch.object(self.client, "get", return_value=reply), self.assertRaises(ValueError):
                self.client.wait(7)
        with patch.object(self.client, "post") as post:
            with self.assertRaisesRegex(TimeoutError, "result 7"):
                self.client.wait(7, timeout=0)
            post.assert_not_called()

    def test_server_origin(self):
        for url in ("https://student:password@example.com", "http://example.com", "https://example.com/api"):
            with self.assertRaises(ValueError):
                CodeLens(url)

    def test_model_probe_refuses_wrong_mode_or_modified_seed_before_submit(self):
        seed = dict(title="最大元素", id=3, revision=2)
        options = dict(judgeMode="MOCK", llmMode="MOCK")
        for problem in (seed, {**seed, "revision": 3}):
            with patch.object(self.client, "problems", return_value=[problem]), \
                    patch.object(self.client, "get", return_value=options), \
                    patch.object(self.client, "submit") as submit:
                with self.assertRaisesRegex(ValueError, "未提交|未经修改"):
                    self.client.verify_model(online=True)
                submit.assert_not_called()

    def test_model_probe_requires_feedback_and_checks_source_flags(self):
        seed = dict(title="最大元素", id=3, revision=2)
        options = dict(judgeMode="MOCK", llmMode="ONLINE")
        report = dict(status="COMPLETED", verdict="AC", llmMode="ONLINE", scoreValid=True,
                      judgeMode="MOCK", simulated=True,
                      scores=dict(correctness=50, boundary=20, logic=16, quality=9))
        for detail, flags, expected_error in [
            ({"feedback": {"summary": "教学反馈"}}, {}, None),
            ({"feedback": {"summary": " "}}, {}, "没有有效教学反馈"),
            ({}, {"simulated": False}, "来源标记不一致"),
            ({}, {"status": "PARTIAL"}, "未通过"),
        ]:
            with self.subTest(expected_error=expected_error), \
                    patch.object(self.client, "problems", return_value=[seed]), \
                    patch.object(self.client, "get", side_effect=[options, detail]), \
                    patch.object(self.client, "submit", return_value={"evaluationId": 42}) as submit, \
                    patch.object(self.client, "wait", return_value={**report, **flags}):
                if expected_error:
                    with self.assertRaisesRegex(ValueError, expected_error):
                        self.client.verify_model(online=True)
                else:
                    verified = self.client.verify_model(online=True)
                    self.assertTrue(verified["feedbackPresent"])
                    self.assertNotIn("feedback", verified)
                submit.assert_called_once()
                self.assertTrue(submit.call_args.kwargs["allow_online"])


@unittest.skipUnless(os.getenv("CODELENS_TEST_PORT"), "需要独立的本机双 Mock 测试服务")
class ServiceTest(unittest.TestCase):
    def test_model_probe_on_seeded_mock_stack(self):
        client = CodeLens("http://127.0.0.1:" + os.environ["CODELENS_TEST_PORT"])
        account = dict(username="model-smoke-" + uuid4().hex, password=uuid4().hex)
        client.post("/auth/register", account)
        with client.session(**account):
            result = client.verify_model(online=False)
            self.assertEqual((result["verdict"], result["llmMode"]), ("AC", "MOCK"))
            self.assertTrue(result["feedbackPresent"])

    def test_cookie_csrf_revision_and_reports(self):
        client = CodeLens("http://127.0.0.1:" + os.environ["CODELENS_TEST_PORT"])
        account = dict(username="cli-" + uuid4().hex, password=uuid4().hex)
        client.post("/auth/register", account)
        with client.session(**account):
            boundary = client.demo("BOUNDARY")
            first = client.wait(boundary["evaluationId"])
            self.assertEqual(first["totalScore"], 80)
            self.assertTrue(first["simulated"])
            self.assertEqual(first["primaryError"]["subtype"], "NUMERIC_OVERFLOW")
            self.assertNotIn("studentId", first)
            with self.assertRaises(HTTPError) as conflict:
                client.submit(first["problemId"], first["revision"] + 1, "int main(){}")
            self.assertEqual(conflict.exception.code, 409)
            second = client.wait(client.demo("CE")["evaluationId"])
            self.assertEqual(second["verdict"], "CE")
            self.assertIsNone(second["totalScore"])
            self.assertTrue(all(score is None for score in second["scores"].values()))
            self.assertEqual(client.wait(boundary["evaluationId"]), first)
            self.assertEqual(client.get("/submissions")["total"], 2)
        with self.assertRaises(HTTPError) as expired:
            client.wait(boundary["evaluationId"])
        self.assertEqual(expired.exception.code, 401)
