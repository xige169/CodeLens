"""Each invocation handles one compile or one case, with no answers in the container."""
import base64
import json
from pathlib import Path
import resource
import signal
import subprocess
import sys
import time

request = json.load(sys.stdin)
compile_mode = request["action"] == "compile"
binary = Path("answer")
if compile_mode:
    Path("main.cpp").write_text(request["data"], encoding="utf-8")
    command = ["g++", "-std=c++17", "-O2", "-fmax-errors=6", "main.cpp", "-o", "./answer"]
    stdin = b""
    limit = 8 * 1024 * 1024
else:
    binary.write_bytes(base64.b64decode(request["binary"], validate=True))
    binary.chmod(0o500)
    command = ["./answer"]
    stdin = request["data"].encode()
    limit = 1024 * 1024

def limits():
    resource.setrlimit(resource.RLIMIT_CORE, (0, 0))
    resource.setrlimit(resource.RLIMIT_FSIZE, (limit+1, limit+1))

def oom_kills():
    events = Path("/sys/fs/cgroup/memory.events")
    if not events.exists():
        return 0
    return int(dict(line.split() for line in events.read_text().splitlines())["oom_kill"])

with open("out", "w+b") as out, open("err", "w+b") as err:
    before = oom_kills()
    started = time.monotonic()
    proc = subprocess.Popen(command, stdin=subprocess.PIPE, stdout=out, stderr=err,
                            preexec_fn=limits, start_new_session=True)
    try:
        proc.communicate(input=stdin, timeout=request["timeoutMs"] / 1000)
        verdict = "OK" if proc.returncode == 0 else ("CE" if compile_mode else "RE")
    except subprocess.TimeoutExpired:
        proc.kill()
        proc.wait()
        verdict = "SYSTEM_ERROR" if compile_mode else "TLE"
    duration = int((time.monotonic() - started) * 1000)
    memory = resource.getrusage(resource.RUSAGE_CHILDREN).ru_maxrss
    out.seek(0)
    err.seek(0)
    output = out.read(limit+1)
    if oom_kills() > before:
        verdict = "SYSTEM_ERROR" if compile_mode else "MLE"
    elif not compile_mode and (len(output) > limit or proc.returncode == -signal.SIGXFSZ):
        verdict = "OLE"
    if compile_mode:
        data = (base64.b64encode(binary.read_bytes()).decode() if verdict == "OK"
                else err.read(16384).decode(errors="replace"))
    else:
        data = output[:limit].decode(errors="replace")
    print(json.dumps(dict(verdict=verdict, data=data, elapsedMs=duration,
                          memoryKb=memory, compiler=subprocess.getoutput("g++ -dumpfullversion")
                          if compile_mode else ""), ensure_ascii=False))
