"""All test labels below are placeholders, used only in temporary directories."""
from copy import deepcopy
from hashlib import sha256
import json
from pathlib import Path
import tempfile
import unittest
import tool


def placeholder_packet(data, ids):
    entries = []
    for sid in ids:
        fact = data["facts"][sid]
        ce = fact["compileFailed"]
        failed = [c["caseId"] for c in fact["cases"] if c["verdict"] not in ("AC", "NOT_RUN")]
        category, subtype = ("COMPILE_ERROR", "OTHER_COMPILE_ERROR") if ce else (
            ("UNKNOWN_ERROR", "UNDETERMINED") if failed else ("NO_ERROR", "NONE"))
        tag = dict(category=category, subtype=subtype, startLine=None, endLine=None,
                   reason="test", evidence="test", suggestion="test", caseIds=failed,
                   verificationStatus="CONFIRMED")
        entries.append(dict(sampleId=sid, sourceSha256=fact["sourceSha256"],
                            marks=None if ce else dict.fromkeys(data["standards"]["metrics"], 0),
                            basis="test", primaryError=tag, secondaryErrors=[]))
    return dict(reviewer="AUTOMATED_TEST_ONLY", entries=entries, independent=True,
                datasetSha256=data["datasetSha256"])


class BenchmarkTest(unittest.TestCase):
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

    def packet(self, ids):
        return placeholder_packet(self.data, ids)

    def read_packet(self, packet):
        path = self.tmp / "test.json"
        path.write_text(json.dumps(packet), encoding="utf-8")
        return tool.annotations(self.data, [path])

    def test_primary_by_evidence_then_count_then_execution_order(self):
        data = deepcopy(self.data)
        row = self.packet([self.wa])["entries"][0]
        data["facts"][self.wa]["cases"] = [dict(caseId=i, verdict="WA") for i in (9, 2, 4)]
        unknown = dict(row["primaryError"], caseIds=[2, 4])
        loop = dict(unknown, category="LOGIC_ERROR", subtype="LOOP_ERROR", startLine=1, endLine=1, caseIds=[9])
        index = dict(loop, category="BOUNDARY_ERROR", subtype="OFF_BY_ONE", caseIds=[2, 4])
        for winner, other in [(loop, unknown), (index, loop), (loop, dict(index, caseIds=[2]))]:
            tool.validate_entry(data, dict(row, primaryError=winner, secondaryErrors=[other]))
            with self.assertRaisesRegex(ValueError, "主错误"):
                tool.validate_entry(data, dict(row, primaryError=other, secondaryErrors=[winner]))

    def test_candidate_rejects_drift_and_duplicate_keys(self):
        for name in (*tool.FILES, "manifest.json"):
            (self.tmp / name).write_bytes((tool.DATA / name).read_bytes())
        with (self.tmp / "samples.jsonl").open("a") as out:
            out.write("\n")
        with self.assertRaisesRegex(ValueError, "散列"):
            tool.load(self.tmp)
        with self.assertRaisesRegex(ValueError, "重复键"):
            tool.parse('{"sampleId":1,"sampleId":2}')

    def test_independent_rounding_and_seven_metric_totals(self):
        sid = next(i for i, f in self.data["facts"].items() if not f["compileFailed"]
                   and len(f["cases"]) == 6 and sum(t["verdict"] == "AC" for t in f["cases"][:3]) == 1
                   and sum(t["verdict"] == "AC" for t in f["cases"][3:]) == 2)
        marks = {key: spec["max"] for key, spec in self.data["standards"]["metrics"].items()}
        self.assertEqual(tool.scores(self.data, sid, marks), dict(
            correctness=16.67, boundary=13.33, logic=20, quality=10, totalScore=60))

    def test_unreviewed_incomplete_duplicate_and_stale_packages(self):
        packet = self.packet([self.ce])
        for bad in (dict(independent=False), dict(reviewer="  "), dict(datasetSha256="old"),
                    dict(entries=packet["entries"]*2)):
            with self.assertRaises(ValueError):
                self.read_packet(packet | bad)
        with self.assertRaisesRegex(ValueError, "未标注"):
            tool.freeze(self.data, self.read_packet(packet), self.tmp / "incomplete")
        self.assertFalse((self.tmp / "incomplete").exists())

    def test_ce_exclusion_and_real_zero(self):
        entries = self.packet([self.ce, self.wa])["entries"]
        self.assertIsNone(tool.scores(self.data, self.ce, None)["totalScore"])
        self.assertEqual(tool.scores(self.data, self.wa, entries[1]["marks"])["totalScore"], 0)
        entries[0]["marks"] = entries[1]["marks"]
        with self.assertRaisesRegex(ValueError, "编译失败"):
            tool.validate_entry(self.data, entries[0])
        for bad in (9, -1, 1.5, True, None):
            entries[1]["marks"]["algorithm"] = bad
            with self.assertRaisesRegex(ValueError, "越界"):
                tool.validate_entry(self.data, entries[1])

    def test_diagnosis_requires_compatible_evidence(self):
        entry = self.packet([self.wa])["entries"][0]
        for change in (dict(caseIds=[]), dict(caseIds=[999]), dict(subtype="NONE"),
                       dict(verificationStatus="POTENTIAL"), dict(startLine=1, endLine=9999),
                       dict(category="RUNTIME_ERROR", subtype="OTHER_RUNTIME_ERROR", startLine=1, endLine=1),
                       dict(category="PERFORMANCE_ERROR", subtype="TIME_LIMIT_EXCEEDED", startLine=1, endLine=1)):
            bad = deepcopy(entry)
            bad["primaryError"].update(change)
            with self.assertRaises(ValueError):
                tool.validate_entry(self.data, bad)
        entry["primaryError"]["caseIds"] = [2]
        entry["secondaryErrors"] = [dict(entry["primaryError"], category="LOGIC_ERROR",
                                          subtype="CONDITION_ERROR", startLine=1, endLine=1, caseIds=[1])]
        with self.assertRaisesRegex(ValueError, "主错误"):
            tool.validate_entry(self.data, entry)
        negative = self.packet([self.ac])["entries"][0]
        style = dict(entry["primaryError"], category="STYLE_ERROR", subtype="FORMAT_ISSUE",
                     startLine=1, endLine=1, caseIds=[])
        negative["secondaryErrors"] = [style]
        with self.assertRaisesRegex(ValueError, "互斥"):
            tool.validate_entry(self.data, negative)
        style["verificationStatus"] = "POTENTIAL"
        tool.validate_entry(self.data, negative)

    def test_release_round_trip_and_no_overwrite(self):
        rows = self.read_packet(self.packet(self.data["samples"]))
        out = self.tmp / "test-only"
        tool.freeze(self.data, rows, out)
        release = tool.read(out / "release.json")
        self.assertEqual(tool.load(out)["datasetSha256"], release["datasetSha256"])
        for name, expected in release["sha256"].items():
            self.assertEqual(sha256((out / name).read_bytes()).hexdigest(), expected)
        coverage = tool.read(out / "coverage.json")
        self.assertEqual(len(coverage), 500)
        self.assertEqual(sum(s["compileFailed"] for s in coverage), 50)
        self.assertTrue(all(s["diagnosticLabel"] for s in coverage))
        with self.assertRaisesRegex(ValueError, "不能覆盖"):
            tool.freeze(self.data, rows, out)
