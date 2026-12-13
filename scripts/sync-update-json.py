#!/usr/bin/env python3
"""把某个 Release 的用户更新日志同步进仓库根目录的 update.json（App 备用更新源）。

为什么需要它：`update.json` 里的 `notes` 会**原样出现在 App 的「发现新版本」弹窗**里
（GitHub API 被限流时客户端读的就是这个文件）。0.7.5 之前这里写的是维护说明
（「发版时请把 version 改成新 tag…」），用户看到的是一串看不懂的开发注释。

用法：

    python scripts/sync-update-json.py --tag v0.7.5              # 从 GitHub API 读 Release 正文
    python scripts/sync-update-json.py --tag v0.7.5 --notes-file body.md   # API 被限流时用本地正文
    python scripts/sync-update-json.py --tag v0.7.5 --check      # 只校验 update.json 是否已对齐

规则：

- 只取「Android」那一节（桌面端编辑器目前不带 App 内更新检查）；
- Markdown 降级成纯文本，规则与 app 侧 `UpdateCheck.plainReleaseNotes` 一致：
  去 `**` / 反引号 / 行内链接，列表项换「· 」，丢掉 `---` 和 `>` 引用；
- 找不到 Android 小节时退回整篇正文；正文为空直接报错，绝不把空日志写进备用源。
"""

from __future__ import annotations

import argparse
import json
import os
import re
import sys
import urllib.error
import urllib.request
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
UPDATE_JSON = ROOT / "update.json"
RELEASES_LATEST = "https://github.com/chuncui24/ghostrun/releases/latest"

ANDROID_HEADING_RE = re.compile(r"^#{1,6}\s*(android|安卓)", re.IGNORECASE)
HEADING_RE = re.compile(r"^#{1,6}\s*")
BULLET_RE = re.compile(r"^[-*+]\s+")
LINK_RE = re.compile(r"\[([^\]]+)\]\([^)]*\)")
BARE_URL_RE = re.compile(r"<(https?://[^>]+)>")
HORIZONTAL_RULE_RE = re.compile(r"^(-{3,}|\*{3,}|_{3,})$")


def android_section(body: str) -> str:
    """取「## Android …」到下一个二级标题之间的正文；没有 Android 小节就退回全文。"""
    lines = body.replace("\r\n", "\n").replace("\r", "\n").split("\n")
    start = next((i for i, line in enumerate(lines) if ANDROID_HEADING_RE.match(line)), -1)
    if start < 0:
        return body
    rest = lines[start + 1:]
    end = next((i for i, line in enumerate(rest) if line.startswith("## ")), -1)
    return "\n".join(rest if end < 0 else rest[:end])


def strip_inline(text: str) -> str:
    text = LINK_RE.sub(r"\1", text)
    text = BARE_URL_RE.sub("", text)
    for marker in ("**", "__", "~~", "`"):
        text = text.replace(marker, "")
    return text.strip()


def to_plain_text(body: str) -> str:
    """Markdown → 弹窗可显示的纯文本；空行折叠成一个，首尾裁掉。"""
    out: list[str] = []
    for raw_line in android_section(body).split("\n"):
        line = raw_line.rstrip()
        stripped = line.strip()
        if not stripped:
            out.append("")
            continue
        if stripped.startswith(">"):
            continue
        if HORIZONTAL_RULE_RE.match(stripped):
            continue
        heading = HEADING_RE.match(stripped)
        if heading:
            out.append(strip_inline(stripped[heading.end():]))
            continue
        bullet = BULLET_RE.match(stripped)
        if bullet:
            out.append("· " + strip_inline(stripped[bullet.end():]))
            continue
        out.append(strip_inline(stripped))

    collapsed: list[str] = []
    for line in out:
        if not line and (not collapsed or not collapsed[-1]):
            continue
        collapsed.append(line)
    return "\n".join(collapsed).strip()


def fetch_release_body(repo: str, tag: str) -> str:
    url = f"https://api.github.com/repos/{repo}/releases/tags/{tag}"
    request = urllib.request.Request(
        url,
        headers={"Accept": "application/vnd.github+json", "User-Agent": "GhostRun-UpdateJson"},
    )
    token = os.environ.get("GITHUB_TOKEN") or os.environ.get("GH_TOKEN")
    if token:
        request.add_header("Authorization", f"Bearer {token}")
    try:
        with urllib.request.urlopen(request, timeout=20) as response:
            return json.load(response).get("body") or ""
    except urllib.error.HTTPError as error:
        if error.code == 403:
            raise SystemExit(
                "GitHub API 返回 403（多半是限流）。\n"
                "把 Release 正文另存成文件后重跑："
                "--notes-file <文件>",
            ) from error
        raise SystemExit(f"读取 Release {tag} 失败：HTTP {error.code}") from error
    except urllib.error.URLError as error:
        raise SystemExit(f"读取 Release {tag} 失败：{error.reason}") from error


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--tag", required=True, help="要同步的 tag，如 v0.7.5")
    parser.add_argument("--repo", default="chuncui24/ghostrun", help="owner/repo")
    parser.add_argument("--notes-file", default="", help="本地 Release 正文（.md），给了就不走 API")
    parser.add_argument("--check", action="store_true", help="只校验，不写文件；不一致时退出码 1")
    args = parser.parse_args()

    version = args.tag[1:] if args.tag.startswith("v") else args.tag
    body = (
        Path(args.notes_file).read_text(encoding="utf-8")
        if args.notes_file
        else fetch_release_body(args.repo, args.tag)
    )
    notes = to_plain_text(body)
    if not notes:
        raise SystemExit(f"{args.tag} 的 Release 正文没有可用内容，拒绝写入空更新日志")

    current = json.loads(UPDATE_JSON.read_text(encoding="utf-8")) if UPDATE_JSON.exists() else {}
    desired = {
        "version": version,
        "url": current.get("url") or RELEASES_LATEST,
        "notes": notes,
    }

    if args.check:
        drift = [key for key, value in desired.items() if current.get(key) != value]
        if drift:
            raise SystemExit(f"update.json 与 {args.tag} 不一致：{', '.join(drift)}")
        print(f"update.json 已对齐 {args.tag}")
        return 0

    UPDATE_JSON.write_text(
        json.dumps(desired, ensure_ascii=False, indent=2) + "\n",
        encoding="utf-8",
    )
    print(f"update.json 已同步到 {args.tag}（{len(notes)} 字，Android 段）")
    return 0


if __name__ == "__main__":
    sys.exit(main())
