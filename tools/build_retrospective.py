#!/usr/bin/env python3
"""Build a source-faithful local Feishu draft from redacted incident observations."""
import datetime as dt
import html
import hashlib
import json
from pathlib import Path
import zipfile

from record_incident import redact

ROOT = Path(__file__).resolve().parents[1]
DRAFT = ROOT / "draft_c900dab1_folder/draft.xml"


def text(value):
    return value if isinstance(value, str) else json.dumps(value, ensure_ascii=False)


def paragraph(label, value):
    return f"<p><b>{html.escape(label)}</b>{html.escape(text(value))}</p>"


def local_time(value):
    if not value:
        return "未在来源中给出"
    try:
        parsed = dt.datetime.fromisoformat(value.replace("Z", "+00:00"))
        return parsed.astimezone(dt.timezone(dt.timedelta(hours=8))).isoformat()
    except ValueError:
        return value


def main():
    source = ROOT / "docs/postmortem/consolidated-incidents.json"
    data = json.loads(source.read_text())
    incidents = data["incidents"]
    evidence = ROOT / "docs/postmortem/glow-links-development-evidence.zip"
    with zipfile.ZipFile(evidence, "w", zipfile.ZIP_DEFLATED) as archive:
        for directory in (ROOT / "docs/postmortem/logs", ROOT / "scene-production/logs"):
            for path in directory.rglob("*"):
                if path.is_file() and path.suffix.lower() in (".log", ".json", ".jsonl", ".txt"):
                    archive.writestr(str(path.relative_to(ROOT)), redact(path.read_text()))
        archive.writestr(str(source.relative_to(ROOT)), redact(source.read_text()))
        for path in (ROOT / "docs/postmortem/resolution-summary.json", ROOT / "docs/delivery.json", ROOT / "docs/runtime-verification.json",
                     ROOT / "docs/build-verification.json", ROOT / "docs/postmortem/redaction-verification.json"):
            if path.exists():
                archive.writestr(str(path.relative_to(ROOT)), redact(path.read_text()))
        for path in (ROOT / "performance-check").glob("*/summary.md"):
            archive.writestr(str(path.relative_to(ROOT)), redact(path.read_text()))
        for path in (ROOT / "scene-production/direct-review").glob("garden-review-r[23]-*.jpeg"):
            archive.write(path, str(path.relative_to(ROOT)))
        for path in (ROOT / "scene-production/direct-review").glob("review-request-r[23].json"):
            archive.writestr(str(path.relative_to(ROOT)), redact(path.read_text()))
        for path in (ROOT / "design/review.md", ROOT / "scene-production/models/build_garden_models.py"):
            if path.exists():
                archive.writestr(str(path.relative_to(ROOT)), redact(path.read_text()))
        for path in (ROOT / "docs/postmortem/repro").glob("*.kt"):
            archive.write(path, str(path.relative_to(ROOT)))
    checksum = ROOT / "docs/postmortem/SHA256SUMS"
    checksum.write_text(f"{hashlib.sha256(evidence.read_bytes()).hexdigest()}  {evidence.name}\n")
    now = dt.datetime.now(dt.timezone.utc)
    final = ROOT / "docs/delivery.json"
    delivery = json.loads(final.read_text()) if final.exists() else {"status":"开发与最终场景验证仍在进行"}
    blocks = ["<title>Glow Links 光能花园：开发工具与技能问题复盘</title>",
              "<h1 seq=\"auto\">结果与适用范围</h1>",
              paragraph("读者与任务：", "供 PICO CLI、Spatial Editor 和 Agent 工具链研发依据时间、命令和原始日志复现问题，区分能力限制、工具缺陷、生成质量问题和应用实现错误。"),
              paragraph("记录状态：", delivery),
              paragraph("资料截止与写入时间（北京时间）：", local_time(now.isoformat())),
              paragraph("已验证的游戏行为：", "首关与末关公开节点动作、花朵能量到达、撤销、提示不改变棋盘、下一关、20 项选关列表、进程重启后的关卡和完成记录恢复。写实场景最终交付和性能结果以交付记录为准。"),
              "<h1 seq=\"auto\">时间来源与归因原则</h1>",
              paragraph("实际报错时间：", "只使用原始事件、设备日志或明确的内部观察时间；缺失则写明未给出。"),
              paragraph("工具返回时间：", "TRAE 工具记录返回时间，与实际报错时间分开；不能反推为错误发生时间。"),
              paragraph("补录与复现时间：", "写入时间和后续复现分别保留，不覆盖首次证据。"),
              paragraph("归因：", "源码编译或 Agent 编码错误、地区不支持的能力、预期搜索无匹配、工具通道故障、生成模型缺陷分别记录；不将这些统一称为 SDK 故障。"),
              "<h1 seq=\"auto\">优先处理的问题</h1>",
              "<ul><li>模板下载失败、地区缓存渠道不匹配与多层重试导致开发阻塞：应支持明确缓存回退和总时长预算。</li><li>调用 Agent 上下文缺失、ACP 沙箱启动失败和主机权限差异：应在启动前说明实际上下文与影响。</li><li>图片上传失败使场景 Run 非重试终止并返回空输出：应保留部分成果、明确清理状态、支持缩小图片或文件式交接恢复。</li><li>无障碍库存误判有效 Kotlin 语法及动态 ID/组件绑定局限：应输出准确行列、支持标准语法和有界实例集合。</li><li>生成模型朝向、叶面、苔藓密度和小模型捕获问题：模型质量检查、捕获状态和实际渲染应分别提供证据。</li></ul>",
              "<h1 seq=\"auto\">完整时间与问题记录</h1>"]
    for index, item in enumerate(incidents, 1):
        blocks.append(f"<h2 seq=\"auto\">{html.escape(str(item['title']))}</h2>")
        blocks.extend([paragraph("问题标识与分类：", f"{item['id']} / {item['classification']}"),
                       paragraph("实际报错时间：", local_time(item["actual_error_time"])),
                       paragraph("工具返回时间：", local_time(item["tool_return_time"])),
                       paragraph("观察检查点时间（不等同于工具返回）：", local_time(item.get("tool_observation_time"))),
                       paragraph("记录写入时间：", local_time(item["recorded_at"])),
                       paragraph("操作：", item["operation"] or "见原始证据"),
                       paragraph("错误原文（节选，完整内容见附件）：", text(item["error"])[:1800]),
                       paragraph("影响：", item["impact"] or "以来源记录为准"),
                       paragraph("处理结果：", item["result"] or "待补充最终结果；原始观察保留"),
                       paragraph("研发建议：", item["recommendation"] or "先复现对应来源，不将未确认原因写为结论"),
                       paragraph("证据位置：", {"source":item["source"],"log":item["log"]})])
    blocks.extend(["<h1 seq=\"auto\">脱敏日志附件</h1>",
                   paragraph("附件范围：", "包含命令与工作流事件、模型/捕获问题、清理证据、构建及真机验证日志，以及修复前 Kotlin 复现源码。账号令牌、Cookie、密码、私钥、授权码和签名 URL 不进入附件。"),
                   "<source path=\"@./docs/postmortem/glow-links-development-evidence.zip\" name=\"Glow-Links-开发问题脱敏证据.zip\"/>",
                   "<source path=\"@./docs/postmortem/SHA256SUMS\" name=\"SHA256SUMS\"/>",
                   "<h1 seq=\"auto\">复现与改进验收</h1>",
                   "<ol><li>按原始地区、CLI/SDK 版本、Host 权限和来源类型复现；先确认没有新 Run 或外部任务被重复提交。</li><li>工具修复应验证状态、输出与真实结果一致，包括部分写入、图片消费失败和终止后的清理。</li><li>静态分析修复用编译通过的最小 Kotlin 片段回归，并验证定位行列和有界动态节点。</li><li>场景问题复测模型朝向、闭合、叶面和材质，捕获问题复测可见性快照、视距和近裁剪；性能在真机验证。</li></ol>"])
    DRAFT.write_text("\n".join(blocks)+"\n")
    print(f"Drafted {len(incidents)} source-separated incident observations")
    print(str(DRAFT))


if __name__ == "__main__":
    main()
