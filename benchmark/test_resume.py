"""Run the real command parser, journal and report writer with an offline worker."""
import contextlib
import io
import json
from pathlib import Path
import sys
import tempfile
import unittest
from unittest.mock import patch

import experiment
import tool


class ResumeTest(unittest.TestCase):
    def setUp(self):
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.folder = Path(temp.name) / "trial"
        self.log = self.folder / "attempts.jsonl"
        self.calls = []
        self.invoke()
        self.original = self.log.read_bytes()
        self.calls.clear()

    @contextlib.contextmanager
    def worker(self, mode):
        self.assertEqual(mode, "REHEARSAL")

        def evaluate(job):
            self.calls.append(job["sampleId"])
            return dict(status="COMPLETED", callStatus="OK", simulated=True, tags=[], scores={}, feedback=None)

        yield dict(mode=mode, standards=tool.load()["standards"], promptVersion="test"), evaluate

    def invoke(self, *options):
        argv = ["experiment.py", "run", "--out", str(self.folder), "--strategies", "LLM_ONLY",
                "--rounds", "1", "--max-jobs", "2", *options]
        with patch.object(sys, "argv", argv), patch("experiment.worker", self.worker), \
             patch("experiment.worker_hash", return_value="a"*64), contextlib.redirect_stdout(io.StringIO()):
            experiment.main()

    def test_missing_empty_cut_and_rewritten_journals_never_replay(self):
        first, second = self.original.splitlines(keepends=True)
        report = (self.folder / "summary.json").read_bytes()
        for raw in (None, b"", first, first + second.rstrip(), second + first):
            with self.subTest(raw=raw):
                if raw is None:
                    self.log.unlink()
                else:
                    self.log.write_bytes(raw)
                with contextlib.redirect_stderr(io.StringIO()) as error, self.assertRaises(SystemExit) as exit_code:
                    self.invoke("--resume", "--retry-failed")
                self.assertEqual(exit_code.exception.code, 2)
                self.assertIn("attempts.jsonl", error.getvalue())
                self.assertEqual(self.calls, [])
                self.assertEqual(self.log.read_bytes() if self.log.exists() else None, raw)
                self.assertEqual((self.folder / "summary.json").read_bytes(), report)
                self.assertFalse((self.folder / "running.lock").exists())

    def test_interrupted_after_checkpoint_skips_every_recorded_job(self):
        ids = sorted(tool.load()["samples"])
        extra = dict(json.loads(self.original.splitlines()[0]), sampleId=ids[2])
        prefix = self.original + (json.dumps(extra) + "\n").encode()
        self.log.write_bytes(prefix)
        self.invoke("--resume")
        self.assertEqual(self.calls, ids[3:5])
        self.assertTrue(self.log.read_bytes().startswith(prefix))
        self.assertEqual(len(self.log.read_bytes().splitlines()), 5)
        self.assertEqual(tool.read(self.folder / "summary.json")["config"]["attemptsSha256"], tool.digest(self.log))
