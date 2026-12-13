"""Experiments use only temporary test labels and loopback services in this suite."""
from copy import deepcopy
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
import json
import os
from pathlib import Path
import secrets
import subprocess
import sys
import tempfile
import threading
import time
import unittest

import experiment
import metrics
import reporting
import tool
from test_tool import placeholder_packet


def tag(category="LOGIC_ERROR", subtype="CONDITION_ERROR", status="CONFIRMED"):
    return dict(category=category, subtype=subtype, verificationStatus=status)


def row(points, tags=None, status="COMPLETED", simulated=False):
    scores = dict(correctness=points, boundary=0, logic=0, quality=0)
    return dict(runId="run", attempt=1, status=status, callStatus="OK", simulated=simulated,
                tags=[tag()] if tags is None else tags, scores=scores, feedback=None)


class StatisticsTest(unittest.TestCase):
    def setUp(self):
        self.data = tool.load()
        self.wa = next(i for i, f in self.data["facts"].items() if all(t["verdict"] == "WA" for t in f["cases"]))
        self.ce = next(i for i, f in self.data["facts"].items() if f["compileFailed"])
        self.ac = next(i for i, f in self.data["facts"].items() if all(t["verdict"] == "AC" for t in f["cases"]))
        self.plan = dict(runId="run", worker=dict(mode="ONLINE"), strategies=list(experiment.STRATEGIES),
                         rounds=1, tolerance=5, datasetSha256=self.data["datasetSha256"], releaseSha256="test")
        self.labels = {i: dict(scores=row(0)["scores"], primaryError=tag(), secondaryErrors=[])
                       for i in [self.wa, self.ac, self.ce]}

    def test_pure_model_receives_no_evidence_or_hidden_fields(self):
        self.data["problems"][self.data["samples"][self.ce]["problemId"]]["extra"] = "hidden"
        job = experiment.job(self.data, "run", "LLM_ONLY", 1, self.ce, 1)
        for key in ["evidence", "cases", "marks", "compileFailed", "extra", "compileLog"]:
            self.assertNotIn(key, job)
            self.assertNotIn(key, job["problem"])
        self.assertIn("evidence", experiment.job(self.data, "run", "RULE_LLM", 1, self.ce, 1))

    def test_fixed_denominators_and_common_intersection(self):
        jobs = {
            ("TRADITIONAL", 1, self.wa):row(0),
            ("LLM_ONLY", 1, self.wa):row(5),
            ("LLM_ONLY", 1, self.ce):row(22),
            ("LLM_ONLY", 1, self.ac):row(11),
            ("RULE_LLM", 1, self.wa):row(0),
            ("RULE_LLM", 1, self.ac):row(10, status="PARTIAL"),
        }
        out = metrics.summarize(self.plan, jobs, self.data, self.labels)
        r = out["rounds"][0]
        self.assertEqual((out["N"], out["N_eligible"]), (500,450))
        self.assertIsNone(r["groups"]["TRADITIONAL"]["coverage"])
        self.assertEqual(r["groups"]["LLM_ONLY"]["coverage"]["valid"], 2)
        self.assertEqual(r["groups"]["LLM_ONLY"]["N_diagValid"], 3)
        self.assertEqual(r["groups"]["RULE_LLM"]["coverage"]["valid"], 1)
        self.assertEqual(r["groups"]["RULE_LLM"]["ruleCoverage"]["valid"], 2)
        self.assertEqual(r["groups"]["RULE_LLM"]["missing"], 498)
        self.assertEqual(r["pairedScores"]["totalScore"]["LLM_ONLY"], dict(n=1, mae=5, rmse=5, withinTolerance=1))
        self.assertEqual(r["pairedDiagnosis"]["LLM_ONLY"]["n"], 1)

    def test_repetitions_only_use_complete_series(self):
        result = metrics.stability([{1:0,2:5},{1:2},{1:4,2:100}])
        self.assertEqual(result, dict(n=1, meanStdDev=1.632993, meanPairwiseAbsoluteDifference=2.666667))
        self.assertIsNone(metrics.stability([{1:2}]))
        self.assertIsNone(metrics.stability([{},{}])["meanStdDev"])
        self.assertEqual(metrics.score_error({1:3,2:4},{1:0,2:0},{1,2},3),
                         dict(n=2,mae=3.5,rmse=3.535534,withinTolerance=0.5))

    def test_paired_stability_keeps_only_common_complete_series(self):
        plan = dict(self.plan, rounds=2)
        jobs = {(s, n, self.wa): row(0) for s in plan["strategies"] for n in (1, 2)}
        jobs["LLM_ONLY", 2, self.wa] = row(4)
        jobs["LLM_ONLY", 1, self.ac] = row(50)
        jobs["LLM_ONLY", 2, self.ac] = row(0)
        jobs["RULE_LLM", 1, self.ac] = row(0)
        result = metrics.summarize(plan, jobs, self.data, self.labels)
        self.assertEqual(result["stability"]["LLM_ONLY"]["totalScore"]["n"], 2)
        paired = result["pairedStability"]["totalScore"]
        self.assertEqual(set(paired), {"LLM_ONLY", "RULE_LLM"})
        self.assertEqual(paired["LLM_ONLY"], dict(n=1, meanStdDev=2, meanPairwiseAbsoluteDifference=4))
        self.assertEqual(paired["RULE_LLM"]["meanStdDev"], 0)
        del jobs["LLM_ONLY", 1, self.wa]
        empty = metrics.summarize(plan, jobs, self.data, self.labels)["pairedStability"]["totalScore"]
        self.assertIsNone(empty["RULE_LLM"]["meanStdDev"])

    def test_detection_is_not_category_accuracy(self):
        clean = tag("NO_ERROR", "NONE")
        self.labels[self.ac]["primaryError"] = clean
        predictions = {self.ac: [tag()], self.wa: [clean], self.ce: [tag("STYLE_ERROR", "FORMAT_ISSUE")]}
        categories = self.data["standards"]["categories"]
        result = metrics.classification(predictions, self.labels, predictions.keys(), categories)
        self.assertEqual(result["primaryAccuracy"], 0)
        self.assertEqual(result["errorDetection"], dict(tp=1, fp=1, fn=1, tn=0, precision=.5, recall=.5,
                                                        f1=.5, fpr=1, fnr=.5))
        only_ce = metrics.classification(predictions, self.labels, {self.ce}, categories)
        self.assertIsNone(only_ce["errorDetection"]["fpr"])
        self.assertEqual(only_ce["errorDetection"]["fnr"], 0)

    def test_offline_report_replays_exact_attempt_bytes_and_rejects_bad_rows(self):
        plan = dict(self.plan, worker=dict(mode="ONLINE", model="fixture", promptVersion=1),
                    workerSha256="fixture", datasetVersion="fixture", ruleVersion=1, rounds=2)
        with tempfile.TemporaryDirectory() as d:
            root = Path(d)
            experiment.save(root/"run.json", plan)
            record = dict(row(0), sampleId=self.wa, round=1, strategy="LLM_ONLY")
            path = root/"attempts.jsonl"
            path.write_bytes((json.dumps(record)+"\r\n").encode())
            config, latest = experiment.read_run(root, self.data, "test")
            reporting.generate(root, config, latest, self.data, self.labels)
            summary = tool.read(root/"summary.json")
            self.assertEqual(summary["config"]["attemptsSha256"], tool.digest(path))
            self.assertEqual(summary["reportingSha256"], tool.digest(tool.ROOT/"reporting.py"))
            report = (root/"report.md").read_text(encoding="utf-8")
            for word in ("非真实学生提交", "误报率", "共同样本", "尚未跑完", tool.digest(path)):
                self.assertIn(word, report)
            for bad in (dict(record, round=True), dict(record, status="FAILED"), dict(record, attempt=1.0)):
                path.write_text(json.dumps(bad))
                with self.assertRaisesRegex(ValueError, "第 1 行"):
                    experiment.read_run(root, self.data, "test")
            experiment.save(root/"run.json", dict(plan, strategies=["LLM_ONLY", "LLM_ONLY"]))
            with self.assertRaisesRegex(ValueError, "方案"):
                experiment.read_run(root, self.data, "test")

    def test_multilabel_negative_and_potential(self):
        style = tag("STYLE_ERROR","FORMAT_ISSUE")
        potential = {**style, "verificationStatus":"POTENTIAL"}
        self.labels[self.wa]["secondaryErrors"] = [style]
        self.labels[self.ac]["secondaryErrors"] = [style]
        predictions = {self.wa:[tag(),style],self.ac:[tag("NO_ERROR","NONE"),potential],self.ce:[tag(),style]}
        result = metrics.classification(predictions,self.labels,self.labels.keys(),self.data["standards"]["categories"])
        self.assertEqual(result["primaryAccuracy"],0.666667)
        self.assertEqual(result["confusion"]["LOGIC_ERROR"]["NO_ERROR"],1)
        self.assertEqual(result["secondary"]["FORMAT_ISSUE"],
                         dict(tp=1,fp=1,fn=1,tn=0,precision=.5,recall=.5,f1=.5,fpr=1,fnr=.5))
        self.assertIsNone(result["secondary"]["REDUNDANT_CODE"]["precision"])

    def test_failure_supersedes_previous_and_mock_cannot_enter_formal_run(self):
        with tempfile.TemporaryDirectory() as d:
            root = Path(d)
            experiment.save(root/"run.json",self.plan)
            old = dict(row(0), sampleId=self.wa, round=1, strategy="LLM_ONLY")
            failed = dict(old, attempt=2, status="FAILED",callStatus="INVALID_RESPONSE",scores={},tags=[])
            path = root/"attempts.jsonl"
            path.write_text(json.dumps(old)+"\n"+json.dumps(failed)+"\n")
            config, jobs = experiment.read_run(root,self.data,"test")
            result = metrics.summarize(config,jobs,self.data,self.labels)["rounds"][0]["groups"]["LLM_ONLY"]
            self.assertEqual(result["coverage"]["valid"],0)
            self.assertEqual(result["calls"]["INVALID_RESPONSE"],1)
            self.assertEqual(result["retries"],1)
            self.assertEqual(result["N_diagValid"],0)
            path.write_text(json.dumps(dict(old, simulated=True)))
            with self.assertRaisesRegex(ValueError,"模拟"):
                experiment.read_run(root,self.data,"test")

    def test_release_hash_and_human_score_validation(self):
        with tempfile.TemporaryDirectory() as d:
            root = Path(d)
            packet = root/"placeholder.json"
            experiment.save(packet, placeholder_packet(self.data,self.data["samples"]))
            release = root/"release"
            tool.freeze(self.data,tool.annotations(self.data,[packet]),release)
            _,labels,digest = experiment.load_data(release)
            self.assertEqual(len(labels),500)
            self.assertTrue(digest)
            path = release/"labels.jsonl"
            path.write_text(path.read_text()+"\n")
            with self.assertRaisesRegex(ValueError,"散列"):
                experiment.load_data(release)

    def test_anonymous_quality_ratings_require_valid_current_identifiers(self):
        jobs = {("LLM_ONLY",1,self.wa):dict(row(0),feedback={"summary":"good"})}
        with tempfile.TemporaryDirectory() as d:
            path = Path(d)/"reviews.jsonl"
            reporting.export_reviews(path,self.plan,jobs,self.data)
            record = tool.read(path)
            self.assertNotIn("strategy",record)
            record.update(reviewer="local-test",ratings={k:4 for k in metrics.RATINGS})
            path.write_text(json.dumps(record)+"\n")
            result = reporting.read_ratings(path,self.plan,jobs)
            self.assertEqual(result[("LLM_ONLY",1)][0]["clarity"],4)
            jobs["LLM_ONLY",1,self.wa]["attempt"] += 1
            with self.assertRaisesRegex(ValueError,"过期"):
                reporting.read_ratings(path,self.plan,jobs)


@unittest.skipUnless(os.environ.get("TEST_EXPERIMENT") == "true", "需打包后端和本机 Docker")
class LocalPipelineTest(unittest.TestCase):
    def test_loopback_failure_resume_audit_and_reports(self):
        # All resources, including placeholder human labels, are disposable.
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        root = Path(tmp.name)
        release, out = root/"release", root/"run"
        data = tool.load()
        experiment.save(root/"packet.json", placeholder_packet(data, data["samples"]))
        tool.freeze(data, tool.annotations(data,[root/"packet.json"]), release)

        password = secrets.token_hex(16)
        cid = subprocess.check_output([
            "docker", "run", "--rm", "--detach", "--tmpfs", "/var/lib/mysql", "--publish", "127.0.0.1::3306",
            "-e", "MYSQL_RANDOM_ROOT_PASSWORD=yes", "-e", "MYSQL_USER=lab", "-e", "MYSQL_PASSWORD",
            "-e", "MYSQL_DATABASE=lab", "docker.io/library/mysql:8.0"],
            env=dict(os.environ,MYSQL_PASSWORD=password), text=True).strip()
        self.addCleanup(subprocess.run, ["docker","stop",cid], stdout=subprocess.DEVNULL)
        address = subprocess.check_output(["docker","port",cid,"3306/tcp"],text=True).strip()
        mysql = ["docker","exec",cid,"sh","-c",
                 'MYSQL_PWD="$MYSQL_PASSWORD" mysql -h 127.0.0.1 -u lab -D lab -Nse "$1"',"mysql"]
        for _ in range(90):
            if not subprocess.run(mysql+["SELECT 1"],capture_output=True).returncode:
                break
            time.sleep(1)
        else:
            self.fail("MySQL 初始化超时")

        received = []

        class Provider(BaseHTTPRequestHandler):
            def log_message(self, *args):
                pass

            def do_POST(self):
                request = tool.parse(self.rfile.read(int(self.headers["Content-Length"])))
                payload = tool.parse(request["messages"][1]["content"])
                received.append(payload)
                response = dict(issues=[], feedback=dict(summary="test",strengths=[],improvements=[]),
                                marks={key:dict(points=1,basis="test") for key in data["standards"]["metrics"]})
                if "cases" not in payload:
                    response.update(correctness=20,boundary=8)
                content = "malformed" if len(received)==2 else json.dumps(response)
                body = json.dumps({"choices":[{"message":{"content":content}}]}).encode()
                self.send_response(503 if len(received)==1 else 200)
                self.send_header("Content-Length", str(len(body)))
                self.end_headers()
                self.wfile.write(body)

        server = ThreadingHTTPServer(("127.0.0.1",0),Provider)
        self.addCleanup(server.server_close)
        self.addCleanup(server.shutdown)
        threading.Thread(target=server.serve_forever, daemon=True).start()
        env = dict(os.environ, LLM_BASE_URL=f"http://127.0.0.1:{server.server_port}/v1",
                   LLM_API_KEY=secrets.token_hex(20), LLM_MODEL="test-only", LLM_MODE="ONLINE",
                   EXPERIMENT_DB_URL=f"jdbc:mysql://{address}/lab", EXPERIMENT_DB_USER="lab",
                   EXPERIMENT_DB_PASSWORD=password)
        command = [sys.executable,str(tool.ROOT/"experiment.py"),"run","--release",str(release),
                   "--out",str(out),"--online","--rounds","1","--max-jobs","3"]
        subprocess.run(command,env=env,check=True)
        groups = tool.read(out/"summary.json")["rounds"][0]["groups"]
        self.assertEqual(groups["LLM_ONLY"]["calls"],{"HTTP_503":1})
        self.assertEqual(groups["RULE_LLM"]["calls"],{"INVALID_RESPONSE":1})
        self.assertEqual(groups["RULE_LLM"]["ruleCoverage"]["valid"],1)
        self.assertEqual(set(received[0]),{"problem","source","reference","categories","standards"})
        self.assertIn("cases",received[1])
        self.assertTrue(all("expected" not in c for c in received[1]["cases"] if c["caseId"]==2))
        subprocess.run(command+["--resume","--retry-failed"],env=env,check=True)
        result = tool.read(out/"summary.json")["rounds"][0]
        self.assertEqual(result["groups"]["LLM_ONLY"]["retries"],1)
        self.assertEqual(result["groups"]["LLM_ONLY"]["priorFailures"],{"HTTP_503":1})
        self.assertEqual(result["groups"]["RULE_LLM"]["priorFailures"],{"INVALID_RESPONSE":1})
        self.assertEqual(result["pairedScores"]["totalScore"]["RULE_LLM"]["n"],1)
        self.assertEqual(len(received),4)
        self.assertEqual(subprocess.check_output(mysql+["SELECT COUNT(*) FROM experiment_call WHERE response_body IS NOT NULL"],
                                                text=True).strip(),"4")
        for filename in ["run.json","attempts.jsonl","summary.json","report.md","confusion.csv","secondary.csv"]:
            contents = (out/filename).read_text()
            self.assertNotIn(env["LLM_API_KEY"],contents)
            self.assertNotIn(password,contents)
            self.assertNotIn('"messages":',contents)
        mismatch = subprocess.run(command+["--resume"],env=dict(env,LLM_MODEL="changed"),capture_output=True)
        self.assertNotEqual(mismatch.returncode,0)
        self.assertEqual(len(received),4)
