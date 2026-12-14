#!/usr/bin/env python3
"""根据 Release 更新日志生成仓库根目录的 update.json（检查更新的备用源）。

release.yml 的 publish job 在发版成功后调用；本机也可以手动跑：

    python scripts/update-manifest.py --version 0.8.0 --notes RELEASE_NOTES.md

为什么要有这个脚本：update.json 是 GitHub API 被限流 / 被墙时客户端的回退源。
之前每次发版都要人工改版本号和 notes，容易漏；现在把「发布注意」里的
Android 更新日志条目直接转成 notes（纯文本、每行一条、以「·」开头），
由 CI 和 README 版本同步一起提交，不再需要手工维护。

约定：
  - 只写 version / url / notes 三个字段，顺序固定，2 空格缩进，UTF-8 不转义；
  - notes 只取「## Android 更新日志」小节里以 `- ` 开头的条目，去掉行尾的
    commit 链接后缀；没有条目时退化为一行「详见 Release 页面」；
  - 内容没变化时不写文件，退出码仍为 0，便于 CI 判断是否有 diff。
"""

from __future__ import annotations

import argparse
import json
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
DEFAULT_URL = "https://github.com/chuncui24/ghostrun/releases/latest"
VERSION_RE = re.compile(r"\d+\.\d+\.\d+(?:-[0-9A-Za-z][0-9A-Za-z.-]*)?")
ANDROID_HEADING_RE = re.compile(r"^##\s+Android 更新日志\s*$")
ANY_HEADING_RE = re.compile(r"^##\s+")
BULLET_RE = re.compile(r"^-\s+(.*)$")
LINK_SUFFIX_RE = re.compile(r"（\[[^\]]*\]\([^)]*\)）\s*$")


def extract_android_notes(notes_text: str) -> list[str]:
    """从 RELEASE_NOTES.md 里取出 Android 小节的条目，去掉 commit 链接。"""
    items: list[str] = []
    in_section = False
    for raw_line in notes_text.splitlines():
        line = raw_line.strip()
        if ANDROID_HEADING_RE.match(line):
            in_section = True
            continue
        if in_section and ANY_HEADING_RE.match(line):
            break
        if not in_section:
            continue
        bullet = BULLET_RE.match(line)
        if not bullet:
            continue
        item = LINK_SUFFIX_RE.sub("", bullet.group(1)).strip()
        item = item.replace("**", "").strip()
        if item:
            items.append(item)
    return items


def build_manifest(version: str, notes_text: str, url: str) -> dict[str, str]:
    items = extract_android_notes(notes_text)
    notes = "\n".join(f"· {item}" for item in items)
    if not notes:
        notes = f"· 详见 Release 页面：{url}"
    return {"version": version, "url": url, "notes": notes}


def render(manifest: dict[str, str]) -> str:
    return json.dumps(manifest, ensure_ascii=False, indent=2) + "\n"


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--version", required=True, help="发布版本，X.Y.Z 或预发布后缀")
    parser.add_argument(
        "--notes",
        default="RELEASE_NOTES.md",
        help="release-notes.py 生成的更新日志路径",
    )
    parser.add_argument(
        "--output",
        default=str(ROOT / "update.json"),
        help="update.json 输出路径",
    )
    parser.add_argument("--url", default=DEFAULT_URL, help="客户端跳转的 Release 页面")
    args = parser.parse_args()

    if not VERSION_RE.fullmatch(args.version):
        print(f"版本格式不对：{args.version}", file=sys.stderr)
        return 2

    notes_path = Path(args.notes)
    if not notes_path.is_file():
        print(f"找不到更新日志：{notes_path}", file=sys.stderr)
        return 2

    manifest = build_manifest(
        args.version,
        notes_path.read_text(encoding="utf-8"),
        args.url,
    )
    text = render(manifest)

    output = Path(args.output)
    old_text = output.read_text(encoding="utf-8") if output.is_file() else ""
    if text == old_text:
        print(f"update.json 已是 {args.version}，无需修改")
        return 0

    output.write_text(text, encoding="utf-8")
    print(f"update.json 已更新为 {args.version}（{len(manifest['notes'].splitlines())} 条 notes）")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
