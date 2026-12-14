"""Run the isolated Java suite. Retry one pre-execution Central rate limit only."""
import re
import subprocess
import sys
import time


COMMAND = ("./backend/mvnw", "-B", "-ntp", "-f", "backend/pom.xml", "test")
RATE_LIMIT = re.compile(
    r"^\[ERROR\]\s+.*Could not transfer artifact "
    r"org\.apache\.maven\.plugins:maven-surefire-plugin:pom:[\w.-]+ "
    r"from/to central \(https://repo\.maven\.apache\.org/maven2/?\): "
    r"status code: 429(?:,|\s|$)"
)


def run_once(command):
    rate_limited = started = False
    with subprocess.Popen(command, stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
                          text=True, errors="replace") as process:
        for line in process.stdout:
            print(line, end="", flush=True)
            if line.startswith(("[INFO] --- ", "[INFO] Running ", "[INFO] Tests run:")):
                # Once a Maven goal has started, never rerun the build.
                started = True
            if RATE_LIMIT.match(line):
                rate_limited = True
        return process.wait(), rate_limited and not started


def main():
    status, retryable = run_once(COMMAND)
    if status != 1 or not retryable:
        return status
    print("::warning::Maven Central HTTP 429 resolving Surefire before execution; "
          "retrying once in 30 seconds.", flush=True)
    time.sleep(30)
    # Recheck failed downloads without removing anything from the Maven cache.
    status, _ = run_once((*COMMAND[:-1], "-U", "test"))
    return status


if __name__ == "__main__":
    sys.exit(main())
