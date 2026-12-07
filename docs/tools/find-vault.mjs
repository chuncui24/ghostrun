#!/usr/bin/env node
// 定位「本机维护者的 Obsidian vault」——仓库里不随分发的历史交接所在的目录。
//
// 查找顺序（第一个命中即为结果）：
//   1. -v / --vault <路径>
//   2. 环境变量 GHOSTRUN_VAULT
//   3. <仓库根>/.vault-path     （本机私有文件，已 gitignore；里面写 vault 的绝对路径）
//
// 命中后校验该目录下是否存在 00-Inbox/，再只读地列出交接文件
//   HANDOFF-notes.md / HANDOFF-prompt-round3.md / HANDOFF-录制与多路线-*.md
//
// 退出码：0 = 找到；1 = 找到路径但不可用（缺 00-Inbox/）；2 = 三种来源都没有 / 用法错误。
//
// 新协作者：拿不到 vault 是正常的——接手所需的完整信息在 docs/HANDOFF-*.md，
// 以仓库内文档为准，不需要运行本脚本。

import { existsSync, readFileSync, readdirSync, statSync } from "node:fs";
import { dirname, isAbsolute, join, resolve } from "node:path";
import { fileURLToPath } from "node:url";

const REPO_ROOT = resolve(dirname(fileURLToPath(import.meta.url)), "..", "..");
const REQUIRED_DIR = "00-Inbox";

function usage() {
  console.error("用法: node docs/tools/find-vault.mjs [-v|--vault <路径>]");
  console.error("  或设置环境变量 GHOSTRUN_VAULT，或在仓库根写 .vault-path（一行绝对路径）。");
}

function parseArgs(argv) {
  for (let i = 0; i < argv.length; i += 1) {
    const arg = argv[i];
    if (arg === "-h" || arg === "--help") {
      usage();
      process.exit(0);
    }
    if (arg === "-v" || arg === "--vault") {
      const value = argv[i + 1];
      if (!value) {
        console.error("错误: " + arg + " 需要一个路径参数");
        process.exit(2);
      }
      return { source: "参数 " + arg, value };
    }
  }
  return null;
}

function fromEnv() {
  const value = process.env.GHOSTRUN_VAULT;
  return value && value.trim() ? { source: "环境变量 GHOSTRUN_VAULT", value: value.trim() } : null;
}

function fromRepoFile() {
  const file = join(REPO_ROOT, ".vault-path");
  if (!existsSync(file)) return null;
  const value = readFileSync(file, "utf8")
    .split(/\r?\n/)
    .map((s) => s.trim())
    .find((s) => s && !s.startsWith("#"));
  return value ? { source: "仓库根 .vault-path", value } : null;
}

function normalize(value) {
  const expanded = value.replace(/^~(?=$|[\\/])/, process.env.USERPROFILE || process.env.HOME || "~");
  return isAbsolute(expanded) ? expanded : resolve(REPO_ROOT, expanded);
}

function isDirectory(p) {
  try {
    return statSync(p).isDirectory();
  } catch {
    return false;
  }
}

function findHandoffs(inboxDir) {
  const wanted = /^HANDOFF-(notes|prompt-round3)\.md$|^HANDOFF-录制与多路线-.*\.md$/u;
  try {
    return readdirSync(inboxDir).filter((name) => wanted.test(name)).sort();
  } catch {
    return [];
  }
}

const candidates = [parseArgs(process.argv.slice(2)), fromEnv(), fromRepoFile()].filter(Boolean);

if (candidates.length === 0) {
  console.error("未找到 vault 位置：没有 -v/--vault 参数，也没有设置 GHOSTRUN_VAULT，仓库根也没有 .vault-path。");
  console.error("注意：本机维护者的 vault 不随仓库分发；新协作者以仓库内 docs/HANDOFF-*.md 为准，无需运行本脚本。");
  process.exit(2);
}

for (const candidate of candidates) {
  const dir = normalize(candidate.value);
  if (!isDirectory(dir)) {
    console.error("跳过（目录不存在）: " + dir + "  [来源: " + candidate.source + "]");
    continue;
  }
  const inbox = join(dir, REQUIRED_DIR);
  if (!isDirectory(inbox)) {
    console.error("跳过（缺少 " + REQUIRED_DIR + "/）: " + dir + "  [来源: " + candidate.source + "]");
    continue;
  }
  const handoffs = findHandoffs(inbox);
  console.log("vault: " + dir);
  console.log("来源: " + candidate.source);
  console.log("交接目录: " + inbox);
  if (handoffs.length === 0) {
    console.log("交接文件: （未找到 HANDOFF-*.md，vault 可能被移动或尚未同步）");
  } else {
    console.log("交接文件:");
    for (const name of handoffs) console.log("  " + join(inbox, name));
  }
  console.log("");
  console.log("常用查询:");
  console.log('  rg -n "<关键词>" "' + inbox + '"');
  process.exit(0);
}

console.error("以上来源都没有可用的 vault。新协作者请直接看仓库内 docs/HANDOFF-*.md。");
process.exit(1);
