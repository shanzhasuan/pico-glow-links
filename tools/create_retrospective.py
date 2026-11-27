#!/usr/bin/env python3
"""Create one user-owned retrospective, then verify content and downloaded evidence."""
import datetime as dt
import hashlib
import json
import os
from pathlib import Path
import subprocess
import xml.etree.ElementTree as ET

from record_incident import ROOT, redact

WORK = ROOT / ".scratch/feishu-retrospective"


def invoke(name, arguments):
    WORK.mkdir(parents=True, exist_ok=True)
    command = ["lark-cli", "docs", *arguments, "--as", "user", "--format", "json"]
    environment = os.environ.copy()
    environment["LARKSUITE_CLI_NO_UPDATE_NOTIFIER"] = "1"
    environment["LARKSUITE_CLI_NO_SKILLS_NOTIFIER"] = "1"
    start = dt.datetime.now(dt.timezone.utc).isoformat()
    result = subprocess.run(command, cwd=ROOT, env=environment, capture_output=True, text=True)
    (WORK / f"{name}.stdout.json").write_text(redact(result.stdout))
    (WORK / f"{name}.stderr.log").write_text(redact(result.stderr))
    (WORK / f"{name}.receipt.json").write_text(json.dumps({
        "command": command, "started_at": start,
        "finished_at": dt.datetime.now(dt.timezone.utc).isoformat(), "exit_code": result.returncode,
    }, indent=2) + "\n")
    if name == "create":
        for stream in (result.stdout, result.stderr):
            try:
                partial = json.loads(stream)
                if partial.get("data", {}).get("document", {}).get("document_id"):
                    (WORK / "created.json").write_text(redact(json.dumps(partial, ensure_ascii=False, indent=2)) + "\n")
                    break
            except ValueError:
                continue
    if result.returncode:
        raise RuntimeError(redact(result.stderr or result.stdout))
    response = json.loads(result.stdout)
    if not response.get("ok") or response.get("identity") != "user":
        raise RuntimeError(f"Unexpected result or identity for {name}")
    return response


def main():
    terms = ["实际报错时间", "工具返回时间", "记录写入时间", "研发建议", "10006", "LANGGRAPH_EXECUTION_FAILED"]
    draft = (ROOT / "draft_c900dab1_folder/draft.xml").read_text()
    if not all(term in draft for term in terms):
        raise RuntimeError("Final local draft lacks required evidence terms")
    created = WORK / "created.json"
    if created.exists():
        result = json.loads(created.read_text())
    else:
        result = invoke("create", ["+create", "--doc-format", "xml", "--content",
                                    "@./draft_c900dab1_folder/draft.xml"])
        # Persist the actual document before readback or attachment handling.
        created.write_text(redact(json.dumps(result, ensure_ascii=False, indent=2)) + "\n")
    document = result["data"]["document"]
    doc_id = document["document_id"]
    print(f"Retrospective document: {document['url']}", flush=True)
    fetched = invoke("fetch", ["+fetch", "--doc", doc_id, "--detail", "with-ids"])
    content = fetched["data"]["document"]["content"]
    verified = {term: term in content for term in terms}
    if not all(verified.values()):
        raise RuntimeError(f"Required document content missing: {verified}")
    tree = ET.fromstring("<root>" + content + "</root>")
    resources = [dict(node.attrib) for node in tree.iter("source")]
    expected = {
        "Glow-Links-开发问题脱敏证据.zip": ROOT / "docs/postmortem/glow-links-development-evidence.zip",
        "SHA256SUMS": ROOT / "docs/postmortem/SHA256SUMS",
    }
    downloads = WORK / "downloads"
    downloads.mkdir(exist_ok=True)
    attachments = []
    for index, (name, local) in enumerate(expected.items(), 1):
        matches = [item for item in resources if item.get("name") == name and item.get("token")]
        if len(matches) != 1:
            raise RuntimeError(f"Expected one attachment named {name}; actual source metadata saved in fetch response")
        output = downloads / ("evidence.zip" if index == 1 else "SHA256SUMS.txt")
        invoke(f"download-{index}", ["+media-download", "--token", matches[0]["token"],
                                       "--output", "./" + str(output.relative_to(ROOT))])
        actual_hash = hashlib.sha256(output.read_bytes()).hexdigest()
        expected_hash = hashlib.sha256(local.read_bytes()).hexdigest()
        if actual_hash != expected_hash:
            raise RuntimeError(f"Downloaded attachment hash differs: {name}")
        attachments.append({"name": name, "sha256": actual_hash, "download_matches_local": True})
    delivery = {"document_id": doc_id, "url": document["url"], "identity": "user",
                "content_checks": verified, "attachments": attachments,
                "create_warnings": result["data"].get("warnings", []),
                "verified_at": dt.datetime.now(dt.timezone.utc).isoformat()}
    (ROOT / "docs/postmortem/feishu-delivery.json").write_text(json.dumps(delivery, ensure_ascii=False, indent=2) + "\n")
    print(json.dumps(delivery, ensure_ascii=False), flush=True)


if __name__ == "__main__":
    main()
