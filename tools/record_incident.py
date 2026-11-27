#!/usr/bin/env python3
"""Append source-faithful, credential-redacted development incident evidence."""
import argparse
import datetime as dt
import json
import re
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
LOCAL = dt.timezone(dt.timedelta(hours=8))


def redact(text):
    text = re.sub(r"(https?://)[^/\s]+@", r"\1[USERINFO REDACTED]@", text)
    credentials = r"(?:auth_token|access_token|refresh_token|password|client_secret|device_code|user_code|poll_ticket|authorization|cookie)"
    text = re.sub(r'(?i)((?:\\*")' + credentials + r'(?:\\*")\s*:\s*(?:\\*"))[^"\\]*((?:\\*"))', r'\1[REDACTED]\2', text)
    text = re.sub(r'(?i)("' + credentials + r'"\s*:\s*")[^"]*(")', r'\1[REDACTED]\2', text)
    text = re.sub(r"(?i)(auth_token\s+parameter:\s*)[^\s\"\\,}]+", r"\1[REDACTED]", text)
    text = re.sub(r"(?i)(Bearer\s+|" + credentials + r"\s*[=:]\s*)[^\s,;\"\\]+", r"\1[REDACTED]", text)
    text = re.sub(r"https?://[^\s\"<>]+[?][^\s\"<>]+", "[URL WITH QUERY REDACTED]", text)
    return re.sub(r"-----BEGIN [^-]*PRIVATE KEY-----.*?-----END [^-]*PRIVATE KEY-----", "[PRIVATE KEY REDACTED]", text, flags=re.S)


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--id", required=True)
    parser.add_argument("--title", required=True)
    parser.add_argument("--command", required=True)
    parser.add_argument("--layer", required=True)
    parser.add_argument("--impact", required=True)
    parser.add_argument("--result", required=True)
    parser.add_argument("--recommendation", required=True)
    parser.add_argument("--error-file", type=Path)
    parser.add_argument("--error", default="")
    parser.add_argument("--tool-return-time")
    parser.add_argument("--actual-error-time")
    parser.add_argument("--source", default="")
    args = parser.parse_args()
    now = dt.datetime.now(dt.timezone.utc)
    directory = ROOT / "docs/postmortem"
    logs = directory / "logs"
    logs.mkdir(parents=True, exist_ok=True)
    error = args.error_file.read_text() if args.error_file else args.error
    log = logs / f"{args.id}.log"
    log.write_text(redact(error) + "\n")
    record = {
        "id": args.id, "title": args.title, "layer": args.layer,
        "actual_error_time": args.actual_error_time,
        "tool_return_time": args.tool_return_time,
        "recorded_at_utc": now.isoformat(), "recorded_at_beijing": now.astimezone(LOCAL).isoformat(),
        "time_basis": "actual source time" if args.actual_error_time else "tool return time; original error time not present in source",
        "command": redact(args.command), "error": redact(error), "impact": args.impact,
        "result": args.result, "recommendation": args.recommendation,
        "source": args.source, "log": str(log.relative_to(ROOT)),
    }
    with (directory / "incidents.jsonl").open("a") as output:
        output.write(json.dumps(record, ensure_ascii=False) + "\n")
    print(f"Recorded {args.id}: {args.title}")


if __name__ == "__main__":
    main()
