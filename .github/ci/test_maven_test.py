import contextlib
import io
from pathlib import Path
import subprocess
import tempfile
import unittest
from unittest.mock import patch

import maven_test as runner


# The error format from failed runs 49153505444 and 49172317761.
LIMIT = ("[ERROR] \tThe following artifacts could not be resolved: "
         "org.apache.maven.plugins:maven-surefire-plugin:pom:3.5.6 (absent): "
         "Could not transfer artifact org.apache.maven.plugins:maven-surefire-plugin:pom:3.5.6 "
         "from/to central (https://repo.maven.apache.org/maven2): "
         "status code: 429, reason phrase: Too Many Requests (429)\n")


class MavenTest(unittest.TestCase):
    def invoke(self, first, status=1, then=None):
        with tempfile.TemporaryDirectory() as directory:
            script = Path(directory) / "mvnw"
            script.write_text('#!/bin/sh\ncat "$1" >&2\nexit "$2"\n')
            script.chmod(0o700)
            attempts = []
            popen = subprocess.Popen

            def fake(command, **kw):
                attempts.append(command)
                fixture, code = (first, status) if len(attempts) == 1 else then
                log = Path(directory) / "log"
                log.write_text(fixture)
                return popen([str(script), str(log), str(code)], **kw)

            output = io.StringIO()
            with patch.object(subprocess, "Popen", fake), patch.object(runner.time, "sleep") as wait, \
                    contextlib.redirect_stdout(output):
                result = runner.main()
            self.assertIn(first, output.getvalue())
            self.assertEqual(attempts[0], runner.COMMAND)
            if then is None:
                wait.assert_not_called()
                self.assertEqual(attempts, [runner.COMMAND])
                self.assertEqual(result, status)
            else:
                wait.assert_called_once_with(30)
                self.assertEqual(attempts, [runner.COMMAND, (*runner.COMMAND[:-1], "-U", "test")])
                self.assertEqual(result, then[1])

    def test_one_retry_only_and_preserve_last_status(self):
        self.invoke(LIMIT, then=("[INFO] BUILD SUCCESS\n", 0))
        self.invoke(LIMIT, then=(LIMIT, 1))
        self.invoke(LIMIT, then=("[ERROR] There are test failures.\n", 7))

    def test_other_failures_never_retry(self):
        for output in ("[ERROR] COMPILATION ERROR\n", "[ERROR] There are test failures.\n",
                       LIMIT.replace("429", "403"), LIMIT.replace("429", "404"),
                       LIMIT.replace("repo.maven.apache.org", "other.example"),
                       LIMIT.replace("surefire", "other"), "HTTP 429\n",
                       "[INFO] --- compiler:3.12:compile (default-compile) @ backend ---\n" + LIMIT,
                       "[INFO] Running com.aijudge.ApiTest\n" + LIMIT,
                       LIMIT + "[INFO] Tests run: 1, Failures: 1\n"):
            with self.subTest(output=output):
                self.invoke(output)

    def test_success_and_termination_never_retry(self):
        for code in (0, 2, 130, 137, 143):
            with self.subTest(code=code):
                self.invoke(LIMIT, status=code)


if __name__ == "__main__":
    unittest.main()
