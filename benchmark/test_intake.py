from hashlib import sha256
import json
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest

import intake


def fingerprint(n):
    return sha256(f"fictional-{n}".encode()).hexdigest()


def registry():
    base = dict(version="R1", proofSha256=fingerprint("proof"), attributionRef="CREDIT1",
                localStudy="GRANTED", providerTransfer="PENDING", redistribution="DENIED")
    sources = [dict(base, id="TASK", kind="COMPETITION", basis="LICENSE"),
               dict(base, id="WORK", kind="STUDENT", basis="PERMISSION", providerTransfer="GRANTED")]
    rows = [dict(problemKey="P1", statementSource="TASK", submissionSource="WORK", recordKey=f"R{i}",
                 sourceSha256=fingerprint(i), deidentified=True) for i in range(11)]
    rows[-1]["deidentified"] = False
    return dict(format="codelens-intake-v1", sources=sources, candidates=rows)


def check(obj):
    return intake.summary(json.dumps(obj).encode())


class IntakeTest(unittest.TestCase):
    def test_scopes_use_both_sources_and_exclude_unredacted(self):
        obj = registry()
        pool = check(obj)["studentReviewPool"]
        self.assertEqual(pool["localStudy"], dict(records=10, problems=1, problemsWithAtLeastTen=1))
        self.assertEqual(pool["providerTransfer"]["records"], 0)
        self.assertEqual(pool["redistribution"]["records"], 0)
        obj["sources"][0]["providerTransfer"] = "GRANTED"
        self.assertEqual(check(obj)["studentReviewPool"]["providerTransfer"]["records"], 10)

    def test_pending_competition_and_synthetic_are_not_student_coverage(self):
        obj = registry()
        for kind in ("COMPETITION", "SYNTHETIC"):
            obj["sources"][1]["kind"] = kind
            self.assertEqual(check(obj)["studentReviewPool"]["localStudy"]["records"], 0)
        obj["sources"][1].update(kind="STUDENT", localStudy="PENDING", providerTransfer="PENDING",
                                 proofSha256=None, attributionRef=None, basis="PENDING")
        self.assertEqual(check(obj)["studentReviewPool"]["localStudy"]["records"], 0)

    def test_reject_duplicate_unknown_or_overbroad_records(self):
        for change in (dict(recordKey="R1"), dict(sourceSha256=fingerprint(1)), dict(deidentified=1),
                       dict(sourceCode="not allowed"), dict(statementSource="UNKNOWN"),
                       dict(recordKey="someone@example.invalid"), dict(sourceSha256="0"*64)):
            with self.subTest(change=change), self.assertRaises(ValueError):
                obj = registry()
                obj["candidates"][0].update(change)
                check(obj)
        with self.assertRaises(ValueError):
            intake.summary(b'{"format":"a","format":"b"}')

    def test_reject_missing_evidence_and_inconsistent_grants(self):
        for change in (dict(basis="LICENSE"), dict(proofSha256=None), dict(attributionRef=None),
                       dict(localStudy="DENIED"), dict(providerTransfer=True), dict(id="TASK")):
            with self.subTest(change=change), self.assertRaises(ValueError):
                obj = registry()
                obj["sources"][1].update(change)
                check(obj)

    def test_known_synthetic_hash_cannot_be_rebranded(self):
        obj = registry()
        row = (intake.DATA / "evidence.jsonl").read_text(encoding="utf8").splitlines()[0]
        obj["candidates"][0]["sourceSha256"] = json.loads(row)["sourceSha256"]
        with self.assertRaisesRegex(ValueError, "合成样本"):
            check(obj)

    def test_cli_read_only_and_summary_only(self):
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp) / "local.json"
            data = json.dumps(registry()).encode()
            path.write_bytes(data)
            cmd = [sys.executable, intake.__file__, str(path), "--expect"]
            ok = subprocess.run(cmd + [sha256(data).hexdigest()], capture_output=True, check=True)
            self.assertEqual(json.loads(ok.stdout)["state"], "METADATA_ONLY")
            for text in ("TASK", "WORK", fingerprint(1), "CREDIT1", "R1", fingerprint("proof")):
                self.assertNotIn(text.encode(), ok.stdout)
            self.assertEqual(subprocess.run(cmd + [fingerprint("wrong")], capture_output=True).returncode, 1)
            self.assertEqual(path.read_bytes(), data)
            self.assertEqual(list(path.parent.iterdir()), [path])
