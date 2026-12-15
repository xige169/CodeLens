"""Create a private, non-overwriting gzip backup of one CodeLens MySQL schema."""
import argparse
import gzip
import os
from pathlib import Path
import re
import shutil
import stat
import subprocess
import tempfile
import zlib

from backup_check import check


def backup(options: Path, schema: str, destination: Path) -> str:
    """Publish a complete gzip atomically; never publish a failed partial dump."""
    if not re.fullmatch(r"[A-Za-z][A-Za-z0-9_]{0,63}", schema):
        raise ValueError("MySQL schema must be an explicit simple name")
    if schema.lower() in {"mysql", "sys", "performance_schema", "information_schema"}:
        raise ValueError("MySQL system schemas are not CodeLens backups")
    details = options.stat()
    if not stat.S_ISREG(details.st_mode) or stat.S_IMODE(details.st_mode) & 0o077:
        raise ValueError("MySQL option file must be a private regular file (chmod 600)")
    if not destination.name.endswith(".sql.gz"):
        raise ValueError("Backup name must end in .sql.gz")
    if os.path.lexists(destination):
        raise FileExistsError("Backup already exists; choose a new output filename")

    cmd = [
        "mysqldump", f"--defaults-file={options.resolve()}", "--no-login-paths",
        "--skip-all-databases", "--skip-databases", "--skip-force", "--single-transaction", "--quick",
        "--skip-lock-tables", "--no-tablespaces", "--set-gtid-purged=OFF",
        "--column-statistics=0", "--skip-add-drop-table", "--skip-add-locks", "--hex-blob",
        "--skip-triggers", "--skip-routines", "--skip-events", "--default-character-set=utf8mb4",
        schema,
    ]
    temporary = None
    try:
        with tempfile.NamedTemporaryFile(dir=destination.parent, prefix=".codelens-backup-",
                                         delete=False) as raw:
            temporary = Path(raw.name)
            with subprocess.Popen(cmd, stdin=subprocess.DEVNULL, stdout=subprocess.PIPE,
                                  stderr=subprocess.DEVNULL) as proc:
                assert proc.stdout is not None
                with proc.stdout, gzip.GzipFile(filename="", fileobj=raw, mode="wb", mtime=0) as gz:
                    first = proc.stdout.read(16 * 1024)
                    if first:
                        gz.write(first)
                        shutil.copyfileobj(proc.stdout, gz, length=256 * 1024)
                if proc.wait() != 0 or not first:
                    raise OSError("mysqldump returned no complete backup; check connection, version and privileges")
            raw.flush()
            os.fsync(raw.fileno())
        # A successful mysqldump may only contain the tables visible to the account.
        try:
            digest = check(temporary)
        except (OSError, EOFError, zlib.error) as err:
            raise ValueError("Dump failed gzip verification") from err
        # link is both atomic and exclusive, including if another job publishes meanwhile.
        os.link(temporary, destination)
        dir_fd = os.open(destination.parent, os.O_RDONLY | os.O_DIRECTORY)
        try:
            os.fsync(dir_fd)
        finally:
            os.close(dir_fd)
        return digest
    finally:
        if temporary is not None:
            temporary.unlink(missing_ok=True)


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--options", type=Path, required=True, help="Private MySQL client option file")
    parser.add_argument("--schema", required=True, help="CodeLens MySQL database name")
    parser.add_argument("--output", type=Path, required=True, help="New local .sql.gz output path")
    args = parser.parse_args()
    try:
        digest = backup(args.options, args.schema, args.output)
    except (ValueError, OSError) as err:
        parser.exit(1, f"Backup failed: {err}\n")
    print(f"Backup written: {args.output}\nSHA-256: {digest}")


if __name__ == "__main__":
    main()
