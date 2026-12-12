"""Rebuild factual C++17 evidence for the repository's synthetic samples on Linux."""
import argparse
from concurrent.futures import ThreadPoolExecutor
import hashlib
import json
from pathlib import Path
import subprocess
from tempfile import TemporaryDirectory

ROOT = Path(__file__).resolve().parent
DATA = ROOT / "v1"
FLAGS = ["-std=c++17", "-O2", "-fmax-errors=6"]
BOX = [
    "bwrap", "--unshare-all", "--die-with-parent", "--new-session", "--clearenv",
    "--setenv", "PATH", "/usr/bin", "--setenv", "LC_ALL", "C",
    "--ro-bind", "/usr/lib", "/usr/lib", "--symlink", "usr/lib", "/lib",
    "--ro-bind", "/usr/lib64", "/usr/lib64", "--symlink", "usr/lib64", "/lib64",
    "--proc", "/proc", "--dev", "/dev", "--tmpfs", "/tmp",
]


def compiler():
    def query(*args):
        return subprocess.check_output(["/usr/bin/g++", *args], text=True).strip()
    return {"compiler": query("--version").splitlines()[0], "target": query("-dumpmachine"),
            "flags": FLAGS, "isolation": subprocess.check_output(["bwrap", "--version"], text=True).strip(),
            "compileLimitMs": 15000, "compileMemoryMb": 768}


def compile_source(work, source):
    (work / "main.cpp").write_text(source, encoding="utf-8")
    command = BOX + ["--ro-bind", "/usr/include", "/usr/include", "--ro-bind", "/usr/bin", "/usr/bin",
                     "--bind", str(work), "/work", "--chdir", "/work", "/usr/bin/prlimit",
                     "--as=805306368", "--fsize=8388608", "--core=0", "--",
                     "/usr/bin/g++", *FLAGS, "main.cpp", "-o", "answer"]
    result = subprocess.run(command, capture_output=True, timeout=15)
    if result.returncode == 0:
        return ""
    log = result.stderr.decode("utf-8", "replace")
    # Toolchain, sandbox and resource failures must never become student CE labels.
    if (result.returncode != 1 or "internal compiler error" in log or "bwrap:" in log
            or not ("main.cpp:" in log and "error:" in log or "undefined reference to" in log)):
        raise RuntimeError(log)
    return log[:16384]


def run_case(work, problem, case):
    # Only expose the binary and runtime libraries. The expected output stays outside.
    command = ["prlimit", "--core=0", "--fsize=1048576", "--as=" + str(problem["memoryMb"] * 1024**2),
               "--", *BOX, "--ro-bind", str(work / "answer"), "/answer", "--chdir", "/tmp", "/answer"]
    with (work / "out").open("w+b") as out:
        try:
            run = subprocess.run(command, input=case["inputData"].encode(), stdout=out,
                                 stderr=subprocess.PIPE, timeout=problem["timeLimitMs"] / 1000)
        except subprocess.TimeoutExpired:
            return {"caseId": case["id"], "verdict": "TLE", "actualOutput": None}
        if b"bwrap:" in run.stderr or b"prlimit:" in run.stderr or b"error while loading" in run.stderr:
            raise RuntimeError(run.stderr.decode("utf-8", "replace"))
        out.seek(0)
        actual = out.read().decode("utf-8")
    match = actual.replace("\r\n", "\n").rstrip() == case["expectedOutput"].replace("\r\n", "\n").rstrip()
    verdict = "RE" if run.returncode else ("AC" if match else "WA")
    return {"caseId": case["id"], "verdict": verdict, "actualOutput": actual}


def measure(problem, source):
    with TemporaryDirectory() as tmp:
        work = Path(tmp)
        log = compile_source(work, source)
        trials = [{"caseId": c["id"], "verdict": "NOT_RUN", "actualOutput": None}
                  if log else run_case(work, problem, c) for c in problem["cases"]]
        return {"sourceSha256": hashlib.sha256(source.encode()).hexdigest(),
                "compileFailed": bool(log), "compileLog": log, "cases": trials}


def check_reference(problem):
    result = measure(problem, problem["referenceCode"])
    if result["compileFailed"] or any(c["verdict"] != "AC" for c in result["cases"]):
        raise ValueError(f"Reference {problem['id']} failed: {result}")


def collect(jobs):
    problems = json.loads((DATA / "problems.json").read_text(encoding="utf-8"))
    by_id = {p["id"]: p for p in problems}
    samples = [json.loads(line) for line in (DATA / "samples.jsonl").read_text(encoding="utf-8").splitlines()]

    def process(sample):
        return {"sampleId": sample["sampleId"], **measure(by_id[sample["problemId"]], sample["sourceCode"])}

    with ThreadPoolExecutor(max_workers=jobs) as pool:
        list(pool.map(check_reference, problems))
        print(f"Verified {len(problems)} references", flush=True)
        results = []
        for index, item in enumerate(pool.map(process, samples), 1):
            results.append(json.dumps(item, ensure_ascii=False))
            if index % 50 == 0:
                print(f"Measured {index}/{len(samples)}", flush=True)
    return ("\n".join(results) + "\n").encode()


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jobs", type=int, default=4)
    parser.add_argument("--output", type=Path, help="Write to a new evidence file instead of comparing v1")
    args = parser.parse_args()
    if args.jobs < 1:
        parser.error("--jobs must be positive")
    environment = compiler()
    print(json.dumps(environment, ensure_ascii=False), flush=True)
    if args.output is None:
        from tool import load
        manifest = load()["manifest"]
        if environment != manifest["environment"]:
            parser.error("Environment differs from v1. Use --output with a new path to run separately.")
    elif args.output.exists():
        parser.error("Output already exists, choose a new path.")
    measured = collect(args.jobs)
    if args.output:
        with args.output.open("xb") as output:
            output.write(measured)
    elif measured != (DATA / "evidence.jsonl").read_bytes():
        raise SystemExit("Evidence differs from v1. Check compiler version, inputs and per-case output.")
    else:
        print("All compile and run records match.")
