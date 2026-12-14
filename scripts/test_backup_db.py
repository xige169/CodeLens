import gzip
import os
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch

from backup_db import backup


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
                  'echo "CREATE TABLE problems (id BIGINT);"\n')
        backup(self.config, "ai_judge", self.output)
        self.assertEqual(0o600, self.output.stat().st_mode & 0o777)
        payload = self.output.read_bytes()
        self.assertIn(b"CREATE TABLE problems", gzip.decompress(payload))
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

    def test_require_private_config_and_explicit_schema(self):
        self.fake("exit 4")
        for schema in ("--all-databases", "mysql", "a b"):
            with self.subTest(schema=schema), self.assertRaises(ValueError):
                backup(self.config, schema, self.output)
        self.config.chmod(0o644)
        with self.assertRaisesRegex(ValueError, "private regular file"):
            backup(self.config, "ai_judge", self.output)

    def test_competing_publish_preserves_other_artifact(self):
        self.fake('echo existing > "' + str(self.output) + '"\necho complete')
        with self.assertRaises(FileExistsError):
            backup(self.config, "ai_judge", self.output)
        self.assertEqual(self.output.read_text().strip(), "existing")
        self.assertEqual([], list(self.root.glob(".codelens-backup-*")))


if __name__ == "__main__":
    unittest.main()
