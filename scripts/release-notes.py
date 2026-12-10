#!/usr/bin/env python3
"""生成按端拆分的 Release 更新日志（Android / 桌面端（Windows、Linux）分开）。

release.yml 的 publish job 调用；也可以本地手动跑：

    python scripts/release-notes.py --tag v0.6.6 \
        --android-base v0.6.5 --desktop-base v0.6.5 \
        --repo chuncui24/ghostrun --output RELEASE_NOTES.md

规则：
- 以 base..tag 的非 merge 提交为素材（没有 base 时视为首个版本）；
- Android 端：`app/`、`core/`、`gradle/`、根构建文件；
- 桌面端（Windows / Linux）：`editor/`、`core/`、`gradle/`、根构建文件；
- `core/` 与根构建文件是两端共用，改了两端都列；
- 文档（`docs/`、`*.md`）、CI（`.github/`）、脚本（`scripts/`）不进任何一端；
- `ci / docs / test / style` 类型的提交（只影响开发流程）不写进日志。
"""

from __future__ import annotations

import argparse
import re
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent

ANDROID_PREFIXES = ("app/", "core/", "gradle/")
DESKTOP_PREFIXES = ("editor/", "core/", "gradle/")
ROOT_BUILD_FILES = {
    "build.gradle.kts",
    "settings.gradle.kts",
    "gradle.properties",
    "gradlew",
    "gradlew.bat",
}

# 只影响开发流程的提交类型，不写进用户更新日志（例：ci(release): ...、docs: ...）。
# 不禁用 chore / build：依赖升级、构建行为变化可能是用户可见的。
NON_USER_TYPES = ("ci", "docs", "test", "style")
NON_USER_RE = re.compile(rf"^({'|'.join(NON_USER_TYPES)})(\(|:|!)")


def git(*args: str) -> str:
    proc = subprocess.run(
        ["git", *args],
        cwd=ROOT,
        check=True,
        text=True,
        capture_output=True,
        encoding="utf-8",
    )
    return proc.stdout


def commits_in_range(base: str, tag: str) -> list[tuple[str, str]]:
    """返回 (sha, subject)，按提交时间从新到旧；没有 base 时视为首个版本。"""
    if not base:
        return []
    raw = git("log", "--no-merges", "--format=%H\t%s", f"{base}..{tag}")
    rows: list[tuple[str, str]] = []
    for line in raw.splitlines():
        if not line.strip():
            continue
        sha, _, subject = line.partition("\t")
        rows.append((sha.strip(), subject.strip()))
    return rows


def changed_files(sha: str) -> list[str]:
    out = git("diff-tree", "--no-commit-id", "--name-only", "-r", "--root", sha)
    return [line.strip() for line in out.splitlines() if line.strip()]


def is_user_facing(subject: str) -> bool:
    return not NON_USER_RE.match(subject)


def classify(paths: list[str]) -> tuple[bool, bool]:
    android = desktop = False
    for path in paths:
        if path.startswith(ANDROID_PREFIXES):
            android = True
        if path.startswith(DESKTOP_PREFIXES):
            desktop = True
        if path in ROOT_BUILD_FILES:
            android = desktop = True
    return android, desktop


def render_section(
    title: str,
    commits: list[tuple[str, str]],
    base: str,
    tag: str,
    repo: str,
) -> list[str]:
    lines = [f"## {title}", ""]
    if not commits:
        if base:
            lines.append("- 本版无该端代码改动。")
        else:
            lines.append("- 首个版本，暂无对比基线。")
        lines.append("")
    else:
        for sha, subject in commits:
            url = f"https://github.com/{repo}/commit/{sha}"
            lines.append(f"- {subject}（[{sha[:7]}]({url})）")
        lines.append("")

    if base:
        compare = f"https://github.com/{repo}/compare/{base}...{tag}"
        lines.append(f"**完整对比**：[{base}...{tag}]({compare})")
        lines.append("")
    return lines


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--tag", required=True, help="当前发布 tag，如 v0.6.6")
    parser.add_argument("--android-base", default="", help="Android 端上一次发布 tag")
    parser.add_argument(
        "--desktop-base",
        "--windows-base",
        dest="desktop_base",
        default="",
        help="桌面端（Windows / Linux）上一次发布 tag；--windows-base 为旧别名",
    )
    parser.add_argument("--repo", default="chuncui24/ghostrun", help="owner/repo")
    parser.add_argument(
        "--output",
        default=str(ROOT / "RELEASE_NOTES.md"),
        help="输出文件，默认仓库根目录的 RELEASE_NOTES.md",
    )
    args = parser.parse_args()

    version = args.tag[1:] if args.tag.startswith("v") else args.tag

    android_items: list[tuple[str, str]] = []
    desktop_items: list[tuple[str, str]] = []
    for sha, subject in commits_in_range(args.android_base, args.tag):
        if is_user_facing(subject) and classify(changed_files(sha))[0]:
            android_items.append((sha, subject))
    for sha, subject in commits_in_range(args.desktop_base, args.tag):
        if is_user_facing(subject) and classify(changed_files(sha))[1]:
            desktop_items.append((sha, subject))

    lines: list[str] = []
    lines.append(
        f"同一个 GitHub Release：Android APK（`GhostRun-{version}-arm64-v8a.apk`）、"
        f"Windows x64 / ARM64 编辑器（`GhostRunEditor-{version}-win-x64.zip`、"
        f"`GhostRunEditor-{version}-win-arm64.zip`）"
        f"与 Linux 编辑器（`GhostRunEditor-{version}-linux-x64.tar.gz`）。"
    )
    lines.append("")
    if not android_items and not desktop_items:
        if args.android_base or args.desktop_base:
            lines.append("> 本版只包含文档或构建流程调整，没有用户可见的代码改动。")
            lines.append("")

    lines.extend(
        render_section(
            "Android 更新日志",
            android_items,
            args.android_base,
            args.tag,
            args.repo,
        )
    )
    lines.extend(
        render_section(
            "桌面端更新日志（Windows / Linux）",
            desktop_items,
            args.desktop_base,
            args.tag,
            args.repo,
        )
    )

    out_path = Path(args.output)
    out_path.write_text("\n".join(lines).rstrip() + "\n", encoding="utf-8")
    print(f"更新日志已写入 {out_path}（Android {len(android_items)} 项 / 桌面端 {len(desktop_items)} 项）")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
