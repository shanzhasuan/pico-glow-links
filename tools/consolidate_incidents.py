#!/usr/bin/env python3
"""Refresh the retrospective index without changing append-only source evidence."""
import datetime as dt
import json
from pathlib import Path

from record_incident import redact

ROOT = Path(__file__).resolve().parents[1]
OUTPUT = ROOT / "docs/postmortem/consolidated-incidents.json"


def first(item, *keys, default=None):
    for key in keys:
        if item.get(key) is not None:
            return item[key]
    return default


def main():
    previous = json.loads(OUTPUT.read_text()) if OUTPUT.exists() else {"incidents": []}
    enriched = {(item["source"], item["id"]): item for item in previous["incidents"]}
    paths = [ROOT / "docs/postmortem/incidents.jsonl", ROOT / "scene-production/logs/incidents.jsonl"]
    paths.extend(sorted((ROOT / "scene-production/logs").glob("*issues.jsonl")))
    incidents = []
    for path in paths:
        for line_number, line in enumerate(path.read_text().splitlines(), 1):
            if not line.strip():
                continue
            raw = json.loads(line)
            identifier = first(raw, "id", "incidentId", "code")
            source = str(path.relative_to(ROOT))
            item = {
                "id": identifier,
                "title": first(raw, "title", default=identifier),
                "classification": first(raw, "classification", "layer", default="asset_or_tool_observation"),
                "actual_error_time": first(raw, "actual_error_time", "actualErrorTimeUTC", "actualInternalTimeUTC"),
                "tool_return_time": first(raw, "tool_return_time", "toolReturnTimeUTC"),
                "tool_observation_time": first(raw, "toolObservationTimeUTC"),
                "recorded_at": first(raw, "recorded_at_utc", "loggingWriteTimeUTC", "logWriteTimeUTC"),
                "operation": first(raw, "command", "operation", "action", "tool", default=""),
                "error": first(raw, "safeErrorText", "error", "reason", default=""),
                "impact": first(raw, "impact", default=""),
                "result": first(raw, "result", "recoveryResult", "recovery", default=""),
                "recommendation": first(raw, "recommendation", "rdRecommendation", "rAndDRecommendation", default=""),
                "source": source,
                "source_line": line_number,
                "log": first(raw, "log", "logPath", "sourceEvidence", default=""),
                "original_evidence": raw,
            }
            old = enriched.get((source, identifier), {})
            if raw.get("workflowError"):
                item["error"] = {"workflow_error": raw["workflowError"], "tool_error": item["error"]}
            if raw.get("secondaryHelperError"):
                item["error"] = {"helper_error": raw["secondaryHelperError"], "tool_error": item["error"]}
            for key in ("title", "classification", "result", "recommendation"):
                if old.get(key):
                    item[key] = old[key]
            # Earlier indexes mixed observation checkpoints into return time.
            # Keep both independently from the original source's named fields.
            incidents.append(json.loads(redact(json.dumps(item, ensure_ascii=False))))
    incidents.sort(key=lambda item: item["actual_error_time"] or item["tool_return_time"] or item["tool_observation_time"] or item["recorded_at"] or "")
    data = {"status": previous.get("status", "ongoing"), "refreshed_at": dt.datetime.now(dt.timezone.utc).isoformat(), "incidents": incidents}
    OUTPUT.write_text(json.dumps(data, ensure_ascii=False, indent=2) + "\n")
    print(f"Indexed {len(incidents)} source observations; original incident files unchanged")


if __name__ == "__main__":
    main()
