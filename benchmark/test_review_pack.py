"""No candidate source is executed; annotation fixtures stay in a temporary directory."""
import json
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest

import review_pack as pack
import tool
from test_tool import placeholder_packet


class ReviewPackTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.data = tool.load()

    def setUp(self):
        tmp = TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.dest = Path(tmp.name) / "pack"

    def test_reproducible_whole_problem_pilot(self):
        plan = pack.assignment(self.data, "pilot", 42)
        self.assertEqual(plan["problemIds"], [1, 40, 43])
        self.assertEqual(len(plan["sampleIds"]), 30)
        self.assertEqual({self.data["problems"][i]["difficulty"] for i in plan["problemIds"]},
                         set(pack.LEVELS))
        explicit = pack.assignment(self.data, "problems", [43, 40, 1])
        self.assertEqual(plan["sampleIds"], explicit["sampleIds"])
        self.assertEqual(plan, pack.assignment(self.data, "pilot", 42))
        for kind, value in [("pilot", -1), ("problems", []), ("problems", [1, 1]),
                            ("samples", [999]), ("samples", [True])]:
            with self.assertRaises(ValueError):
                pack.assignment(self.data, kind, value)

    def test_html_carries_only_assigned_evidence_and_escapes_script(self):
        data = self.data
        sid = 1001
        sample = dict(data["samples"][sid], sourceCode="</script><script>throw 1</script>")
        synthetic = dict(data, samples={**data["samples"], sid: sample})
        plan = pack.assignment(data, "samples", [sid])
        pack.create(synthetic, plan, self.dest)
        html = (self.dest / "review.html").read_text(encoding="utf-8")
        self.assertNotIn(sample["sourceCode"], html)
        payload = json.loads(html.split('id="dataset">', 1)[1].split("</script>", 1)[0])
        self.assertEqual(payload["samples"], {str(sid): sample})
        self.assertEqual(payload["facts"], {str(sid): data["facts"][sid]})
        self.assertEqual(list(payload["problems"]), [str(sample["problemId"])])
        self.assertEqual(payload["datasetSha256"], data["datasetSha256"])
        with self.assertRaises(FileExistsError):
            pack.create(data, plan, self.dest)

    def test_exact_return_rejects_omissions_extras_duplicates_and_stale_plan(self):
        plan = pack.assignment(self.data, "samples", [1001, 1002])
        pack.create(self.data, plan, self.dest)
        path = self.dest / "assignment.json"
        packet = self.dest / "test.json"
        def check(ids):
            packet.write_text(json.dumps(placeholder_packet(self.data, ids)), encoding="utf-8")
            pack.check(self.data, path, packet)
        check([1002, 1001])
        for ids in [[1001], [1001, 1002, 1003], [1001, 1001]]:
            with self.assertRaises(ValueError):
                check(ids)
        for field, value in [("datasetSha256", "stale"), ("sampleIds", [1002])]:
            path.write_text(json.dumps(dict(plan, **{field: value})), encoding="utf-8")
            with self.assertRaises(ValueError):
                check([1001, 1002])
