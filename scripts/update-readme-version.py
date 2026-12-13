#!/usr/bin/env python3
"""把 README 的版本号同步成指定 Release 版本。

release.yml 的 publish job 在发版成功后调用；本机也可以手动跑：

    python scripts/update-readme-version.py 0.6.5

README 顶部徽章现在使用动态徽章
`![version](https://img.shields.io/github/v/release/chuncui24/ghostrun?...)`，
正文写「当前版本以 Releases 为准」，因此日常发版无需回写。检测到动态徽章时
本脚本直接跳过并退出 0；只有 README 仍是旧静态格式时才执行回写：

  1. 顶部版本徽章  ![version](https://img.shields.io/badge/version-X.Y.Z-blue)
  2. 「当前版本 `X.Y.Z`（versionCode N）」一行

静态格式下两处都必须恰好命中一次；找不到或命中多次直接报错退出，避免
README 改版后静默漏更新。有改动时退出码 0 并打印新版本，无改动也退出 0。
"""

from __future__ import annotations

import argparse
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent

BADGE_RE = re.compile(
    r"(?P<prefix>!\[version\]\(https://img\.shields\.io/badge/version-)"
    r"(?P<version>\d+\.\d+\.\d+)"
    r"(?P<suffix>-blue\))"
)
DYNAMIC_BADGE_RE = re.compile(
    r"!\[version\]\(https://img\.shields\.io/github/v/release/[^)\s]+\)"
)
CURRENT_RE = re.compile(
    r"(?P<prefix>当前版本 `)"
    r"(?P<version>\d+\.\d+\.\d+)"
    r"(?P<mid>`（versionCode )"
    r"(?P<code>\d+)"
    r"(?P<suffix>）)"
)


def version_code(core: str) -> int:
    major, minor, patch = (int(part) for part in core.split("."))
    return major * 10000 + minor * 100 + patch


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("version", help="发布版本，X.Y.Z 或 X.Y.Z-beta.1")
    parser.add_argument(
        "--readme",
        default=str(ROOT / "README.md"),
        help="README 路径，默认仓库根目录的 README.md",
    )
    args = parser.parse_args()

    core = args.version.split("-", 1)[0]
    if not re.fullmatch(r"\d+\.\d+\.\d+", core):
        print(f"版本格式不对：{args.version}", file=sys.stderr)
        return 2

    readme = Path(args.readme)
    old_text = readme.read_text(encoding="utf-8")

    if DYNAMIC_BADGE_RE.search(old_text):
        print(f"README 使用动态版本徽章（github/v/release），无需回写 {core}")
        return 0

    text, badge_count = BADGE_RE.subn(
        lambda m: f"{m.group('prefix')}{core}{m.group('suffix')}", old_text
    )
    text, current_count = CURRENT_RE.subn(
        lambda m: (
            f"{m.group('prefix')}{core}"
            f"{m.group('mid')}{version_code(core)}{m.group('suffix')}"
        ),
        text,
    )

    if badge_count != 1:
        print(
            f"README 版本徽章命中 {badge_count} 次（应为 1）：检查第 9 行附近的 "
            "![version](https://img.shields.io/badge/version-X.Y.Z-blue)",
            file=sys.stderr,
        )
        return 2
    if current_count != 1:
        print(
            f"README「当前版本」行命中 {current_count} 次（应为 1）：检查"
            "「当前版本 `X.Y.Z`（versionCode N）」这一行",
            file=sys.stderr,
        )
        return 2

    if text == old_text:
        print(f"README 已是 {core}（versionCode {version_code(core)}），无需修改")
        return 0

    readme.write_text(text, encoding="utf-8")
    print(f"README 版本号已更新为 {core}（versionCode {version_code(core)}）")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
