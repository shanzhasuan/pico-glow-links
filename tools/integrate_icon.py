#!/usr/bin/env python3
"""Integrate verified layers without relaying JVM environment option values."""
import datetime as dt
import json
import os
import re
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]


def main():
    images = ROOT / "design/assets/app-icon"
    command = ["pico-cli", "project", "icon", "create", "--dir", str(ROOT), "--target-module", ":app",
               "--image", str(images/"icon_bg.png"), "--image", str(images/"icon_fg2.png"), "--format", "json"]
    environment = os.environ.copy()
    environment["JAVA_TOOL_OPTIONS"] = (environment.get("JAVA_TOOL_OPTIONS", "") + " -Djava.awt.headless=true").strip()
    started = dt.datetime.now(dt.timezone.utc).isoformat()
    result = subprocess.run(command, cwd=ROOT, env=environment, capture_output=True, text=True)
    try:
        raw = json.loads(result.stdout)
    except ValueError:
        print(json.dumps({"exit_code":result.returncode,"error":"ICON_RESULT_PARSE_FAILED"}))
        sys.exit(result.returncode or 1)
    data = raw.get("data") or {}
    safe = {"tool_name":raw.get("tool_name"),"tool_status":raw.get("tool_status"),
            "exit_code":result.returncode,"started_at_utc":started,
            "finished_at_utc":dt.datetime.now(dt.timezone.utc).isoformat(),
            "data":{key:data[key] for key in ["projectPath","targetModule","type","method","resourcesPath","imageCount","layerCount","warnings"] if key in data},
            "errors":[]}
    for error in raw.get("errors", []):
        safe["errors"].append({key:re.sub(r"(?mi)^.*JAVA_TOOL_OPTIONS.*$","[JVM option value omitted]",str(error[key]))
                               for key in ["code","message"] if key in error})
    log = ROOT / "docs/postmortem/logs/icon-integration.json"
    log.parent.mkdir(parents=True, exist_ok=True)
    log.write_text(json.dumps(safe, ensure_ascii=False, indent=2)+"\n")
    print(json.dumps(safe, ensure_ascii=False, indent=2))
    sys.exit(result.returncode)


if __name__ == "__main__":
    main()
