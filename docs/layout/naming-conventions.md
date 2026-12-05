# 变量命名规范（给 sub-agent 的）

> 背景：2026-11-21 用户反馈——sub-agent 的代码里出现一堆 `a1`、`a2`、`p3`、`w5` 这种标识符，看着很害怕。
> 原因：我在 `run_code` 的 REPL 里连续声明变量，REPL 不允许重复声明，我就图省事加数字后缀。
> 这是**我的问题**，不是 sub-agent 的。已定规矩如下。

---

## 1. 硬规矩

| 规矩 | 说明 |
|---|---|
| **禁止单字母+数字后缀** | `a1`、`b2`、`c3`、`p4`、`w5` 一律禁止 |
| **禁止用后缀区分同名** | 不要 `track2`、`config3` 来表示「另一个 track/config」 |
| **禁止 `tmp`、`temp`、`x`、`y`、`i`、`j` 作为最终变量名** | 临时变量可以，但循环变量之外不要留到函数末尾 |

---

## 2. 正确做法：用语义化的名字

**要表达「这是第几次」，用语义，不用序号。**

| 场景 | ❌ 错误 | ✅ 正确 |
|---|---|---|
| 第一次读文件 | `const r = await read(...)` | `const firstRead = await read(...)` |
| 第二次读同一文件 | `const r2 = await read(...)` | `const refreshedRead = await read(...)` |
| 编译结果 | `const b = await bash(...)` | `const compileResult = await bash(...)` |
| 第二次编译 | `const b2 = await bash(...)` | `const recompileResult = await bash(...)` |
| 写文件 | `const w = await write(...)` | `const writtenFile = await write(...)` |
| 文档内容 | `const md = ...` | `const handoffMarkdown = ...` |
| 循环里的项 | `const it = ...` | `const track = ...` / `const route = ...` |

---

## 3. REPL 里重复声明怎么办

**不要加后缀，改用不同的语义名。**

```kotlin
// ❌ 图省事
const r = await read("a.md");
const r2 = await read("a.md");   // 第二次读
const r3 = await read("a.md");   // 第三次读

// ✅ 用语义区分
const initialRead = await read("a.md");
const afterEdit = await read("a.md");
const finalRead = await read("a.md");

// ✅ 或者干脆复用同一个变量（REPL 里可以重新赋值）
let currentRead = await read("a.md");
currentRead = await read("a.md");   // 刷新，不重复声明
```

> **`let` 重新赋值不报「已声明」错误**，这是最省事的办法。
> 只有 `const` 不能重复声明，所以循环外的「读-改-读」模式用 `let`。

---

## 4. sub-agent 该怎么做

你是 sub-agent 时，**不要管 lead 的 REPL 有没有重复声明**——那是 lead 的事。
你自己的代码里：

1. 用语义化名字，见第 2 节
2. 需要「同一个东西的不同状态」时，用 `let` 重新赋值，不要加序号
3. 临时变量用完就 `const`，不要留在函数末尾
4. 如果你不确定该叫什么，**问 lead，不要自己编一个 `x1`**

---

## 5. 给 lead 自己的检查清单

每次写完一段 `run_code`，自问：

- [ ] 有没有 `a1`/`b2`/`c3` 这种名字？
- [ ] 有没有 `r`/`r2`/`r3` 这种？
- [ ] 有没有 `w`/`w2`/`w3`？
- [ ] 同一个东西被声明了三次，能不能用 `let` 重新赋值？
- [ ] 临时变量有没有留到函数末尾？

> **用户说「看着很害怕」——这是信号，说明可读性已经影响到信任了。**
> 命名不是小事。
