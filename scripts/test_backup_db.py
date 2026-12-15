import gzip
import hashlib
import re
import subprocess
import sys
import os
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch

from backup_db import backup
from backup_check import TABLES, check


def dump(tables=TABLES, footer=True):
    lines = [f"CREATE TABLE `{name}` (id BIGINT);" for name in sorted(tables)]
    if footer:
        lines.append("-- Dump completed on 2026-12-01 00:00:00")
    return "\n".join(lines) + "\n"


def emit(sql):
    return "cat <<'SQL'\n" + sql + "SQL\n"



class BackupTest(unittest.TestCase):
    def setUp(self):
        work = tempfile.TemporaryDirectory()
        self.addCleanup(work.cleanup)
        self.root = Path(work.name)
        self.config = self.root / "mysql options.cnf"
        self.config.write_text("[client]\n")
        self.config.chmod(0o600)
        self.output = self.root / "private.sql.gz"
        self.client = self.root / "mysqldump"
        override = patch.dict(os.environ, PATH=f"{self.root}:{os.environ['PATH']}")
        override.start()
        self.addCleanup(override.stop)

    def fake(self, program):
        self.client.write_text("#!/bin/sh\nset -eu\n" + program)
        self.client.chmod(0o700)

    def test_non_clobber_private_dump(self):
        self.fake('test "$1" = "--defaults-file=' + str(self.config) + '"\n'
                  'for arg; do last=$arg; done\ntest "$last" = ai_judge\n'
                  + emit(dump()))
        backup(self.config, "ai_judge", self.output)
        self.assertEqual(0o600, self.output.stat().st_mode & 0o777)
        payload = self.output.read_bytes()
        self.assertIn(b"CREATE TABLE `problem`", gzip.decompress(payload))
        with self.assertRaises(FileExistsError):
            backup(self.config, "ai_judge", self.output)
        self.assertEqual(payload, self.output.read_bytes())

    def test_never_publish_partial_or_empty_dump(self):
        for stub in ('echo "partial"; exit 42', 'exit 0'):
            with self.subTest(stub=stub):
                self.fake(stub)
                with self.assertRaisesRegex(OSError, "no complete backup"):
                    backup(self.config, "ai_judge", self.output)
                self.assertFalse(self.output.exists())
                self.assertEqual([], list(self.root.glob(".codelens-backup-*")))

    def test_current_schema_coverage(self):
        schema = Path(__file__).resolve().parents[1] / "sql/schema.sql"
        tables = re.findall(r"CREATE TABLE IF NOT EXISTS (\w+)", schema.read_text())
        self.assertEqual(TABLES, set(tables))

    def test_reject_successful_but_incomplete_dump(self):
        for sql in (dump([]), dump(TABLES - {"submission"}), dump(footer=False),
                    dump() + "extra statement;\n"):
            with self.subTest(sql=sql):
                self.fake(emit(sql))
                with self.assertRaises(ValueError):
                    backup(self.config, "ai_judge", self.output)
                self.assertFalse(self.output.exists())
                self.assertEqual([], list(self.root.glob(".codelens-backup-*")))

    def test_offline_check(self):
        sql = "INSERT " + "x" * 100000 + "\n" + dump()
        data = gzip.compress(sql.encode())
        self.output.write_bytes(data)
        expected = hashlib.sha256(data).hexdigest()
        self.assertEqual(expected, check(self.output, expected.upper()))
        for invalid in ("0" * 64, "bad"):
            with self.assertRaises(ValueError):
                check(self.output, invalid)
        for bad in (data[:-5], data[:-8] + bytes(8), b"private content"):
            self.output.write_bytes(bad)
            result = subprocess.run([sys.executable, str(Path(__file__).with_name("backup_check.py")),
                                     str(self.output)], capture_output=True)
            self.assertEqual(result.returncode, 1)
            self.assertNotIn(b"private", result.stderr)
            self.assertNotIn(b"Traceback", result.stderr)

    def test_require_private_config_and_explicit_schema(self):
        self.fake("exit 4")
        for schema in ("--all-databases", "mysql", "a b"):
            with self.subTest(schema=schema), self.assertRaises(ValueError):
                backup(self.config, schema, self.output)
        self.config.chmod(0o644)
        with self.assertRaisesRegex(ValueError, "private regular file"):
            backup(self.config, "ai_judge", self.output)

    def test_competing_publish_preserves_other_artifact(self):
        self.fake('echo existing > "' + str(self.output) + '"\n\n' + emit(dump()))
        with self.assertRaises(FileExistsError):
            backup(self.config, "ai_judge", self.output)
        self.assertEqual(self.output.read_text().strip(), "existing")
        self.assertEqual([], list(self.root.glob(".codelens-backup-*")))


if __name__ == "__main__":
    unittest.main()
