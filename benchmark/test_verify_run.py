"""Read-only replay using only the unreviewed candidate set; no model or human labels."""
import contextlib
import io
import json
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest
from unittest.mock import patch

import experiment
import reporting
import tool
import verify_run


class RunAuditTest(unittest.TestCase):
    def setUp(self):
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.folder = Path(temp.name)
        self.data = tool.load()
        self.config = dict(runId="rehearsal", datasetSha256=self.data["datasetSha256"], releaseSha256=None,
                           datasetVersion=self.data["manifest"]["version"],
                           ruleVersion=self.data["standards"]["version"],
                           runnerSha256=tool.digest(tool.ROOT / "experiment.py"),
                           validatorSha256=tool.digest(tool.ROOT / "tool.py"),
                           worker=dict(mode="REHEARSAL", promptVersion="test"), workerSha256="a"*64,
                           strategies=["LLM_ONLY"], rounds=1, tolerance=5)
        experiment.save(self.folder / "run.json", self.config)
        self.log = self.folder / "attempts.jsonl"
        self.record = dict(runId="rehearsal", sampleId=1001, strategy="LLM_ONLY", round=1, attempt=1,
                           simulated=True, status="COMPLETED", callStatus="OK",
                           feedback={"summary": "not for audit output"}, tags=[], scores={})
        self.log.write_bytes((json.dumps(self.record) + "\n").encode())
        self.generate()

    def generate(self):
        config, latest = experiment.read_run(self.folder, self.data, None)
        with contextlib.redirect_stdout(io.StringIO()):
            reporting.generate(self.folder, config, latest, self.data, {})

    def test_partial_batch_is_reproducible_but_not_complete_or_frozen(self):
        contents = {path: path.read_bytes() for path in self.folder.iterdir()}
        with patch("experiment.worker", side_effect=AssertionError), \
             patch("experiment.worker_hash", side_effect=AssertionError):
            audit = verify_run.verify(self.folder)
            self.assertEqual(audit, verify_run.verify(self.folder, expect=audit["bundleSha256"]))
        self.assertNotIn("not for audit output", json.dumps(audit))
        self.assertEqual((audit["completed"], audit["simulated"], audit["missing"]), (1, 1, 499))
        self.assertFalse(audit["allTasksCompleted"])
        self.assertFalse(audit["workerChecked"])
        with self.assertRaisesRegex(ValueError, "未完整成功"):
            verify_run.verify(self.folder, require_complete=True)
        with self.assertRaisesRegex(ValueError, "冻结包"):
            verify_run.verify(self.folder, require_frozen=True)
        self.assertEqual(contents, {path: path.read_bytes() for path in self.folder.iterdir()})

    def test_fingerprint_includes_raw_bytes_and_replay_never_repairs_them(self):
        audit = verify_run.verify(self.folder)
        report = self.folder / "report.md"
        original = report.read_bytes()
        report.write_bytes(original + b"changed")
        with self.assertRaisesRegex(ValueError, "report.md"):
            verify_run.verify(self.folder)
        self.assertEqual(report.read_bytes(), original + b"changed")
        report.write_bytes(original)
        self.log.write_bytes(self.log.read_bytes().replace(b"\n", b"\r\n"))
        with self.assertRaisesRegex(ValueError, "summary.json|report.md"):
            verify_run.verify(self.folder)
        self.generate()
        with self.assertRaisesRegex(ValueError, "留存值"):
            verify_run.verify(self.folder, expect=audit["bundleSha256"])

    def test_rejects_locked_mixed_and_missing_inputs(self):
        for name in ("running.lock", "secondary.csv", "confusion.csv"):
            path = self.folder / name
            path.touch()
            with self.assertRaisesRegex(ValueError, "running.lock|正式实验表格"):
                verify_run.verify(self.folder)
            path.unlink()
        self.log.unlink()
        with self.assertRaises(FileNotFoundError):
            verify_run.verify(self.folder)

    def test_program_provenance(self):
        with patch("experiment.worker_hash", return_value="a"*64):
            self.assertTrue(verify_run.verify(self.folder, check_worker=True)["workerChecked"])
        with patch("experiment.worker_hash", return_value="b"*64):
            with self.assertRaisesRegex(ValueError, "JAR"):
                verify_run.verify(self.folder, check_worker=True)
        for key in ("runnerSha256", "validatorSha256", "ruleVersion", "datasetVersion"):
            experiment.save(self.folder / "run.json", {**self.config, key: "changed"})
            self.generate()
            with self.assertRaisesRegex(ValueError, "版本"):
                verify_run.verify(self.folder)

    def test_includes_failed_tasks_and_does_not_count_retries_as_extra_samples(self):
        failed = dict(self.record, status="FAILED", callStatus="INVALID_RESPONSE")
        retry = dict(self.record, attempt=2)
        another = dict(failed, sampleId=1002)
        self.log.write_bytes(b"".join((json.dumps(r)+"\n").encode() for r in (failed, retry, another)))
        self.generate()
        audit = verify_run.verify(self.folder)
        self.assertEqual((audit["completed"], audit["failed"], audit["missing"]), (1, 1, 498))

    def test_comparison_gate_cli_and_common_sample_coverage(self):
        def run(*flags):
            return subprocess.run([sys.executable, str(tool.ROOT / "verify_run.py"),
                                   "--out", str(self.folder), *flags], capture_output=True,
                                  encoding="utf-8", check=False)

        def plan(strategies, rounds):
            experiment.save(self.folder / "run.json", dict(self.config, strategies=strategies, rounds=rounds))
            with self.log.open("w", encoding="utf-8") as stream:
                for name in strategies:
                    for number in range(1, rounds + 1):
                        for sid in self.data["samples"]:
                            row = dict(self.record, strategy=name, round=number, sampleId=sid,
                                       simulated=name != "TRADITIONAL",
                                       callStatus="NOT_USED" if name == "TRADITIONAL" else "OK")
                            print(json.dumps(row), file=stream)
            self.generate()

        plan(["LLM_ONLY"], 2)
        self.assertEqual(run("--require-complete").returncode, 0)
        self.assertIn("TRADITIONAL", run("--require-comparison").stderr)
        plan(experiment.STRATEGIES, 1)
        self.assertIn("至少需要两轮", run("--require-comparison").stderr)
        plan(experiment.STRATEGIES, 2)
        result = run("--require-comparison")
        self.assertEqual(result.returncode, 0, result.stderr)
        audit = json.loads(result.stdout)
        self.assertEqual((audit["mode"], audit["simulated"]), ("REHEARSAL", 2000))
        self.assertEqual(audit["taskCoverage"]["samplesCompletedAcrossPlan"], 500)
        self.assertNotIn("not for audit output", result.stdout)
        self.assertIn("冻结包", run("--require-comparison", "--require-frozen").stderr)

        rows = self.log.read_bytes().splitlines(keepends=True)
        del rows[1001]  # LLM_ONLY misses the second sample.
        del rows[0]     # TRADITIONAL misses the first sample.
        self.log.write_bytes(b"".join(rows))
        self.generate()
        self.assertIn("未执行 2", run("--require-comparison").stderr)
        coverage = json.loads(run().stdout)["taskCoverage"]
        self.assertEqual(coverage["samplesCompletedAcrossPlan"], 498)
        self.assertEqual(coverage["byStrategy"]["LLM_ONLY"]["samplesCompletedAllRounds"], 499)

    def test_rejects_files_modified_during_replay(self):
        generate = reporting.generate

        def race(*args):
            generate(*args)
            self.log.write_bytes(self.log.read_bytes() + b" ")

        with patch("reporting.generate", side_effect=race):
            with self.assertRaisesRegex(ValueError, "核验期间"):
                verify_run.verify(self.folder)


if __name__ == "__main__":
    unittest.main()
