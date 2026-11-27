#!/usr/bin/env python3
"""Run the source-proven public Garden 20 recipe from its selected initial board."""
import argparse
import datetime as dt
import json
import subprocess
from pathlib import Path

from record_incident import redact

ROOT = Path(__file__).resolve().parents[1]
PACKAGE = "com.glowlinks.garden"


def invoke(arguments, device):
    command = ["pico-cli", "interact", *arguments, "--device", device,
               "--package", PACKAGE, "--compact", "--format", "json"]
    print(dt.datetime.now(dt.timezone.utc).isoformat(), json.dumps(command), flush=True)
    result = subprocess.run(command, cwd=ROOT, capture_output=True, text=True, timeout=120)
    print(redact(result.stdout), flush=True)
    if result.stderr:
        print(redact(result.stderr), flush=True)
    if result.returncode:
        raise RuntimeError(f"Public operation exited {result.returncode}")
    return json.loads(result.stdout)


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--device", required=True)
    args = parser.parse_args()
    actions = ROOT / "docs/garden20-test-actions.json"
    expected = len(json.loads(actions.read_text()))
    result = invoke(["batch", "--project", str(ROOT), "--actions", "@" + str(actions),
                     "--refresh", "never"], args.device)
    performed = result.get("results", [])
    if len(performed) != expected or not all(item.get("performed") for item in performed):
        raise RuntimeError("Required public turns were not all performed")
    snapshot = invoke(["query"], args.device)
    controls = snapshot.get("controls", [])
    if snapshot.get("truncated") or snapshot.get("partial"):
        raise RuntimeError("Completion snapshot is partial")
    nodes = [control for control in controls if str(control.get("semanticId", "")).startswith("glow.node.")]
    if len(nodes) != 24:
        raise RuntimeError("Expected 24 current Garden 20 nodes")
    names = {control.get("name") for control in controls + snapshot.get("content", [])}
    flowers = [control for control in controls if str(control.get("value", "")).startswith("flower,")]
    if snapshot.get("package") != PACKAGE or len(flowers) != 4 or not all("has light" in control["value"] for control in flowers):
        raise RuntimeError("Current public snapshot does not prove all four flowers received light")
    if "All gardens" not in names or "Garden 20 of 20 · 27 turns · 4 of 4 flowers" not in names or "3 of 3 stars" not in names:
        raise RuntimeError("Final garden completion markers do not match the verified recipe")
    print("VERIFIED: 27 public turns, 4/4 flowers lit, 3 stars, All gardens visible", flush=True)


if __name__ == "__main__":
    main()
