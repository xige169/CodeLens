"""Check a trusted CodeLens MySQL dump offline, without executing SQL."""
import argparse
import gzip
import hashlib
from pathlib import Path
import re
import zlib


# The history table can be absent on pre-V1 installations. Require all teaching
# tables, including those not necessarily populated in a fresh installation.
TABLES = frozenset("""
    sys_user problem test_case submission judge_result judge_case_result
    evaluation evaluation_dimension evaluation_error evaluation_feedback
    llm_call_log model_settings problem_bookmark
""".split())


def check(path: Path, expected: str | None = None) -> str:
    if expected is not None and not re.fullmatch("[0-9a-fA-F]{64}", expected):
        raise ValueError("Expected SHA-256 must contain 64 hexadecimal characters")
    digest = hashlib.sha256()
    missing = set(TABLES)
    with path.open("rb") as raw:
        for chunk in iter(lambda: raw.read(256 * 1024), b""):
            digest.update(chunk)
        fingerprint = digest.hexdigest()
        if expected is not None and fingerprint != expected.lower():
            raise ValueError("Archive SHA-256 mismatch")
        raw.seek(0)
        # Only inspect the beginning of physical lines. INSERT statements may
        # contain large blobs and escaped student text. Read through EOF for CRC.
        with gzip.GzipFile(fileobj=raw, mode="rb") as dump:
            footer = False
            while line := dump.readline(4096):
                if line.strip():
                    footer = line.startswith(b"-- Dump completed on ")
                match = re.match(rb"CREATE TABLE `([a-z_]+)` \(", line)
                if match:
                    missing.discard(match[1].decode("ascii"))
                while line and not line.endswith(b"\n"):
                    line = dump.readline(65536)
    if missing:
        raise ValueError("Missing CodeLens tables: " + ", ".join(sorted(missing)))
    if not footer:
        raise ValueError("Missing final mysqldump completion marker")
    return fingerprint


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("archive", type=Path)
    parser.add_argument("--sha256", help="Previously recorded digest of the compressed file")
    args = parser.parse_args()
    try:
        fingerprint = check(args.archive, args.sha256)
    except (OSError, EOFError, ValueError, zlib.error):
        parser.exit(1, "Backup check failed: verify archive, SHA-256, tables and dump completion.\n")
    print(f"Core tables and gzip checked; restore not tested. SHA-256: {fingerprint}")


if __name__ == "__main__":
    main()
