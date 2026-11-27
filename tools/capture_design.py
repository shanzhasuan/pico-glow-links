#!/usr/bin/env python3
"""Capture the isolated local design preview with an existing headless Chrome."""
import json
import subprocess
import sys
import tempfile
from pathlib import Path

from record_incident import redact

ROOT = Path(__file__).resolve().parents[1]
CHROME = "/Applications/Google Chrome.app/Contents/MacOS/Google Chrome"


def main():
    output = ROOT / "design/screenshots"
    output.mkdir(parents=True, exist_ok=True)
    server = subprocess.Popen([sys.executable, "-m", "http.server", "8766", "--bind", "127.0.0.1",
                               "--directory", str(ROOT / "design")],
                              stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
    try:
        with tempfile.TemporaryDirectory(prefix="glow-design-") as profile:
            for state in ("play", "hint", "solved", "gardens", "large", "last-solved", "held"):
                path = output / f"{state}.png"
                candidate = Path(profile) / f"{state}.png"
                command = [CHROME, "--headless", "--disable-gpu", "--no-first-run",
                           "--no-default-browser-check", "--password-store=basic", "--use-mock-keychain",
                           f"--user-data-dir={profile}", "--window-size=1600,1620", "--hide-scrollbars",
                           "--virtual-time-budget=5000", f"--screenshot={candidate}",
                           f"http://127.0.0.1:8766/preview.html?state={state}"]
                result = subprocess.run(command, capture_output=True, text=True, timeout=60)
                if result.returncode or not candidate.is_file():
                    print(json.dumps({"state": state, "exit_code": result.returncode, "captured": candidate.exists()}))
                    print(redact(result.stderr[-8000:]), file=sys.stderr)
                    sys.exit(result.returncode or 1)
                candidate.replace(path)
                print(f"Captured design {state}: {path}", flush=True)
    finally:
        server.terminate()
        try:
            server.wait(timeout=5)
        except subprocess.TimeoutExpired:
            server.kill()
            server.wait()


if __name__ == "__main__":
    main()
