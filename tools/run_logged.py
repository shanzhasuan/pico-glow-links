#!/usr/bin/env python3
"""Run a build/check once, retain timestamps, redact output and propagate status."""
import argparse
import datetime as dt
import json
import os
import subprocess
import sys
import threading
import time
from pathlib import Path
from record_incident import LOCAL, ROOT, redact


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--name", required=True)
    parser.add_argument("command", nargs=argparse.REMAINDER)
    args = parser.parse_args()
    command = args.command[1:] if args.command[:1] == ["--"] else args.command
    if not command or any("auth" in word or "sgs" in word for word in command[:3]):
        parser.error("Use credential-aware structured adapters for authentication and generation commands")
    started = dt.datetime.now(dt.timezone.utc)
    directory = ROOT / "docs/postmortem/logs"
    directory.mkdir(parents=True, exist_ok=True)
    stem = f"{started.strftime('%Y%m%dT%H%M%SZ')}-{args.name}"
    log_path = directory / f"{stem}.log"
    environment = os.environ.copy()
    jdk = Path.home() / ".pico/primer-cli/jdk/jdk-21.0.12.1+1/Contents/Home"
    if jdk.is_dir():
        environment["JAVA_HOME"] = str(jdk)
    clock = time.monotonic()
    process = subprocess.Popen(command, cwd=ROOT, env=environment,
                               stdout=subprocess.PIPE, stderr=subprocess.PIPE,
                               text=True, bufsize=1)
    lock = threading.Lock()
    with log_path.open("w", buffering=1) as log:
        def relay(stream, label):
            for line in stream:
                received = dt.datetime.now(dt.timezone.utc).astimezone(LOCAL).isoformat()
                safe = redact(line.rstrip("\n"))
                with lock:
                    log.write(f"{received} [{label}] {safe}\n")
                    print(safe, flush=True)
        threads = [threading.Thread(target=relay, args=(process.stdout, "stdout")),
                   threading.Thread(target=relay, args=(process.stderr, "stderr"))]
        for thread in threads:
            thread.start()
        result = process.wait()
        for thread in threads:
            thread.join()
    finished = dt.datetime.now(dt.timezone.utc)
    receipt = {"command": command, "pid": process.pid, "exit_code": result,
               "started_at_utc": started.isoformat(), "started_at_beijing": started.astimezone(LOCAL).isoformat(),
               "finished_at_utc": finished.isoformat(), "finished_at_beijing": finished.astimezone(LOCAL).isoformat(),
               "elapsed_seconds": round(time.monotonic() - clock, 3),
               "timestamp_basis": "local receipt of each stdout/stderr line; source-event timestamps preserved when present",
               "log": str(log_path.relative_to(ROOT))}
    (directory / f"{stem}.json").write_text(json.dumps(receipt, ensure_ascii=False, indent=2) + "\n")
    print(f"Command exit={result}; log={receipt['log']}")
    sys.exit(result)


if __name__ == "__main__":
    main()
