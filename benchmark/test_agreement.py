"""Only transient, synthetic regression fixtures; not human annotations."""
import json
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest

import agreement
from test_tool import placeholder_packet
import tool


class AgreementTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.data = tool.load()
        cls.ce = next(i for i, f in cls.data["facts"].items() if f["compileFailed"])
        cls.ac = next(i for i, f in cls.data["facts"].items() if all(t["verdict"] == "AC" for t in f["cases"]))
        cls.wa = next(i for i, f in cls.data["facts"].items() if all(t["verdict"] == "WA" for t in f["cases"]))

    def setUp(self):
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.tmp = Path(temp.name)

    def packet(self, name, ids, reviewer=None):
        body = placeholder_packet(self.data, ids)
        body["reviewer"] = reviewer or name
        return self.write(name, body)

    def write(self, name, body):
        path = self.tmp / (name + ".json")
        path.write_text(json.dumps(body), encoding="utf-8")
        return path

    def test_kappa_and_undefined_cases(self):
        self.assertEqual(agreement.agreement([("a", "a"), ("a", "b"), ("b", "b")]),
                         dict(n=3, matched=2, rate=2/3, kappa=0.4))
        self.assertEqual(agreement.agreement([("a", "b"), ("b", "a")])["kappa"], -1)
        self.assertIsNone(agreement.agreement([("a", "a")])["kappa"])
        self.assertIsNone(agreement.agreement([])["rate"])

    def test_partial_overlap_ce_only_and_omissions(self):
        a = self.packet("A", [self.ce, self.ac])
        b = self.packet("B", [self.ce, self.wa])
        report = agreement.compare(self.data, a, b)
        self.assertEqual(report["leftOnly"], [self.ac])
        self.assertEqual(report["rightOnly"], [self.wa])
        self.assertEqual(len(report["neither"]), 497)
        self.assertEqual(report["primaryCategory"]["n"], 1)
        self.assertEqual(report["compiledPrimaryCategory"]["n"], 0)
        self.assertIsNone(report["marks"]["algorithm"]["meanAbsoluteDifference"])
        self.assertEqual(report["disagreements"], [])

    def test_packet_guards_and_overlap(self):
        a = self.packet("A", [self.ac])
        for b in (self.packet("empty", []), self.packet("different", [self.ce]),
                  self.packet("alias", [self.ac], " ａ ")):
            with self.assertRaises(ValueError):
                agreement.compare(self.data, a, b)
        body = tool.read(a) | dict(reviewer="B")
        for bad in (dict(datasetSha256="old"), dict(independent=False), dict(entries=body["entries"] * 2)):
            with self.assertRaises(ValueError):
                agreement.compare(self.data, a, self.write("B", body | bad))
        body["entries"][0]["marks"]["algorithm"] = True
        with self.assertRaisesRegex(ValueError, "越界"):
            agreement.compare(self.data, a, self.write("B", body))

    def test_structured_disagreements_third_review_and_no_free_text(self):
        a = self.packet("REVIEWER_PRIVATE", [self.wa, self.ac, self.ce])
        b = tool.read(a) | dict(reviewer="B")
        wa, ac, ce = b["entries"]
        wa["primaryError"]["caseIds"].reverse()
        wa["primaryError"]["reason"] = "DO_NOT_COPY"
        ac["marks"]["algorithm"] = 1
        ac["secondaryErrors"] = [dict(ac["primaryError"], category="STYLE_ERROR", subtype="FORMAT_ISSUE",
                                      startLine=1, endLine=1, verificationStatus="POTENTIAL")]
        ce["primaryError"]["subtype"] = "SYNTAX_ERROR"
        path = self.write("B", b)
        report = agreement.compare(self.data, a, path)
        self.assertEqual(report["primaryCategory"]["matched"], 3)
        self.assertEqual(report["marks"]["algorithm"]["meanAbsoluteDifference"], 0.5)
        self.assertEqual({item["sampleId"]: item["fields"] for item in report["disagreements"]},
                         {self.ac: ["secondaryErrors", "marks.algorithm"], self.ce: ["primaryError"]})
        for field in ("REVIEWER_PRIVATE", "DO_NOT_COPY", "sourceCode", "expectedOutput"):
            self.assertNotIn(field, json.dumps(report))
        for ids, reviewer in (([self.ac], "C"), ([self.ac, self.ce, self.wa], "C"), ([self.ac, self.ce], "B")):
            with self.assertRaises(ValueError):
                agreement.compare(self.data, a, path, self.packet("third", ids, reviewer))
        third = self.packet("third", [self.ce, self.ac])
        checked = agreement.compare(self.data, a, path, third)
        self.assertEqual(checked["awaitingThirdReview"], [])
        self.assertEqual(checked["disagreements"], report["disagreements"])
        self.assertEqual(checked["packetSha256"]["third"], tool.digest(third))

    def test_cli_reproducible_and_no_overwrite(self):
        a, b = self.packet("A", [self.ce, self.ac]), self.packet("B", [self.ce, self.ac])

        def run(out):
            return subprocess.run([sys.executable, tool.ROOT / "agreement.py", a, b, "--output", out],
                                  capture_output=True, text=True)

        out = self.tmp / "new/audit.json"
        duplicate = self.tmp / "second.json"
        for target in (out, duplicate):
            result = run(target)
            self.assertEqual(result.returncode, 0, result.stderr)
        self.assertEqual(out.read_bytes(), duplicate.read_bytes())
        self.assertEqual(tool.read(out)["packetSha256"]["left"], tool.digest(a))
        self.assertNotEqual(run(a).returncode, 0)
        self.assertEqual(tool.read(out)["packetSha256"]["left"], tool.digest(a))
        with self.assertRaises(ValueError):
            tool.annotations(self.data, [out])
