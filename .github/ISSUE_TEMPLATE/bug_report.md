---
name: Bug / 任务（GhostRun 格式）
about: 按 AGENTS.md §8 的格式记录一个 bug 或任务（证据优先）
title: ""
labels: ""
assignees: ""
---

<!-- 格式规范见 AGENTS.md §8。结论必须附「文件:行」或命令输出，别只写现象。 -->

## 现象

<一句话说清发生了什么>

## 复现步骤

1. 
2. 

（可复现才写；偶发就写"偶发，约 N 次中 1 次" + 触发条件）

## 归因（附证据：文件:行 / 命令输出）

<定位到哪个模块/文件。确定性错误还是环境/依赖问题？贴关键报错原文>

## 影响范围

<是否阻塞 main / 其他 PR；能否绕过>

## 建议修复

1. 
2. 

## Logs

```
<粘关键日志：只贴相关行，别整段刷屏>
```

## 备注 / 日志获取方式

- **Android（App/Xposed）**：
  - 命令：`adb logcat -d | grep -E "<正则>"`（或 `adb logcat -d -s <TAG>`）
  - **LogFox**（`com.f0x1d.logfox`）按正则筛选，常用：`GhostRunXposed|Synced via`（注入）、
    `TestProvider|removeTestProvider|MockLocation`（mock 注册/注销）、`ghostrun_sim_state`（步频状态）
- **桌面编辑器 / 构建**：Windows 用 `build.cmd check`，Linux 用 `./gradlew check -Dorg.gradle.java.home="$JAVA_HOME"`；
  只留 `BUILD SUCCESSFUL/FAILED` + 失败前 30 行；
  CI 用 `gh run view <run-id> --log-failed` 或 Actions 页面日志。
- **CI/环境类**：贴 Actions 报错原文（如 `Could not find ...`）+ run 链接。
- 桌面端问题请注明系统（Windows / Linux）与版本；关联：PR #x / Issue #y。
