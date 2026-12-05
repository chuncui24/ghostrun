# Health Connect 心率逆向、生理动力学拟合模型与智能拦截研究笔记

> 日期：2026-11-24  
> 关联模块：GhostRun Xposed 核心 (`GhostRunModule.kt`)、模拟服务 (`MockLocationService.kt`)  
> 目标场景：高校体育打卡 App（如云职体育 `com.yunzhi.tiyu`）强依赖 Health Connect 读取手环/手表心率，防止“高配速 + 静息心率”生理倒挂风控。

---

## 1. 现象与技术背景

### 1.1 核心矛盾
在实机（Xiaomi 15 / HyperOS）测试中发现：
1. **目标 App 强制要求心率**：在清单中声明了 `android.permission.health.READ_HEART_RATE`，并向用户强索 Health Connect 授权；
2. **米环实际数据流向**：实测确认「小米运动健康」（`com.mi.health`）持有 `WRITE_HEART_RATE`、`WRITE_STEPS`、`WRITE_DISTANCE` 等系统 Health Connect 写入权限（flags=`USER_SET`），米环通过 BLE GATT 将 PPG 测得的心率同步进系统 Health Connect；
3. **风控倒挂陷阱**：若用户手机连接米环且静止在桌面上使用 GhostRun 模拟跑步：
   - 模拟器输出配速：$4'30'' \sim 5'30''$（高运动强度，时速 $11 \sim 13.5\text{ km/h}$）；
   - 米环写入 HC 心率：$60 \sim 72\text{ bpm}$（静息心率）；
   - **后果**：高校运动后台风控算法秒级识别“生理指标与配速严重不符”，判定为作弊（电瓶车/骑车代跑/外挂）。

---

## 2. 智能探测与双向拦截架构（方案 2）

相比于伪造 Provider 壳应用（容易被 App 的白名单数据源 `dataOrigin` 过滤），在 LSPosed 作用域内拦截目标 App 对 Health Connect 的查询最为隐蔽、安全。

```
目标 App (com.yunzhi.tiyu)
       │
       ▼ 调用 readRecords(ReadRecordsRequest<HeartRateRecord>)
LSPosed 拦截器 (GhostRunModule)
       │
       ├─► 1. 先透传原调用: chain.proceed() 获取真实 Health Connect 返回结果
       │
       ▼
检查原始返回列表
       │
       ├─────────────────────────────────────────┐
       ▼                                         ▼
【有真实心率记录】                          【无心率记录】 (未戴/未连手环)
(米环正在向 HC 写入 65 bpm 静息心率)                │
       │                                         ▼
       ├─► 提取原始 dataOrigin (`com.mi.health`)  根据 GhostRun 配置决策：
       ├─► 提取真实时间戳与采样批次 ID              ├─► [智能自适应 (默认)]:
       ├─► 原地改写 beatsPerMinute:                  │   保持为空透传，避免无外设却有心率
       │   $HR_{real}(t) \rightarrow HR_{model}(t, v, c)$    └─► [强校验模式 (按需)]:
       │   (替换为 145~165 bpm 跑步动力学生理曲线)        虚构 `com.mi.health` 记录注入
       ▼                                         ▼
把加工后的心率列表交还给目标 App ────────────────────────┴───────────────────────►
```

---

## 3. 跑步心率动力学生理拟合模型 (Physiological Model)

真实人体在跑步过程中的心率受到**运动强度（配速/步频）**、**心血管惯性（起跑滞后）**、**心血管漂移（体温与疲劳）**以及**自主神经系统微扰（呼吸窦性心律不齐）**四个维度的综合决定。

### 3.1 稳态目标心率公式（配速与步频映射）
设配速速度为 $v$（$\text{m/s}$），步频为 $c$（$\text{spm}$）：
$$HR_{steady}(v, c) = HR_{base} + \alpha \cdot (v - v_0) + \beta \cdot (c - c_0)$$

典型参数标定（针对健康青年大学生）：
- 基准速度 $v_0 = 2.5\text{ m/s}$（6分整配速），基准步频 $c_0 = 160\text{ spm}$，基准心率 $HR_{base} = 142\text{ bpm}$；
- 速度增益系数 $\alpha \approx 18\text{ bpm / (m/s)}$；
- 步频增益系数 $\beta \approx 0.15\text{ bpm / spm}$；
- 边界截断：$HR_{steady} \in [120, 185]\text{ bpm}$。

*示例*：
- 配速 $5'00''$（$v = 3.33\text{ m/s}$），步频 $174\text{ spm}$：
  $$HR_{steady} = 142 + 18 \times (3.33 - 2.5) + 0.15 \times (174 - 160) = 142 + 15.0 + 2.1 \approx 159\text{ bpm}$$
  完全符合中等偏强有氧跑生理区间。

### 3.2 起跑心率爬升滞后（Cardiac Lag Phase）
人体刚起跑时，副交感神经撤退与交感神经兴奋需要时间，心率呈现典型的一阶惯性响应：
$$HR_{transient}(t) = HR_{rest} + (HR_{steady} - HR_{rest}) \cdot \left(1 - e^{-\frac{t}{\tau_{rise}}}\right)$$
- 静息心率 $HR_{rest} \approx 65 \sim 72\text{ bpm}$；
- 时间常数 $\tau_{rise} \approx 50\text{ s}$（起跑约 $2 \sim 3$ 分钟达到稳态值的 95%）。

### 3.3 心血管漂移（Cardiac Drift / Thermal Drift）
长时间恒速跑步（超过 8~10 分钟）后，由于核心体温升高、脱水及外周血管扩张，每搏输出量下降，心率会出现线性微升：
$$HR_{drift}(t) = k_{drift} \cdot \max(0, t - t_{drift\_start})$$
- 漂移启动时间 $t_{drift\_start} \approx 480\text{ s}$（8 分钟）；
- 漂移速率 $k_{drift} \approx 0.004\text{ bpm/s}$（每 10 分钟上升约 $2.4\text{ bpm}$），上限不超过 $12\text{ bpm}$。

### 3.4 呼吸性窦性心律不齐与高斯扰动（RSA & Biological Noise）
手环 PPG 连续采样时不会是恒定平整的整数，必须叠加生理噪声：
$$HR_{noise}(t) = A_{rsa} \cdot \sin\left(\frac{2\pi t}{T_{resp}}\right) + \xi(t)$$
- 跑步呼吸周期 $T_{resp} \approx 3.2\text{ s}$（约两步一吸、两步一呼），幅度 $A_{rsa} \approx 1.5\text{ bpm}$；
- 生理微扰 $\xi(t) \sim \mathcal{N}(0, \sigma^2)$，$\sigma = 1.0\text{ bpm}$；
- 最终输出：$\text{round}(HR_{transient}(t) + HR_{drift}(t) + HR_{noise}(t))$。

### 3.5 停止跑步回落（Recovery Phase）
跑步结束停止模拟后，若手环依然在测：
$$HR_{recov}(t) = HR_{rest} + (HR_{end} - HR_{rest}) \cdot e^{-\frac{t}{\tau_{fall}}}$$
- 恢复时间常数 $\tau_{fall} \approx 60\text{ s}$（1~2 分钟内快速回落至 100 bpm 以下）。

---

## 4. 前置环境探测策略

为了支撑上层决策，GhostRun 可进行如下无感感知：
1. **低功耗蓝牙（BLE）GATT 穿戴设备探测**：
   - 使用 `BluetoothManager.getConnectedDevices(BluetoothProfile.GATT)` 枚举当前处于连接状态的设备；
   - 过滤 `BluetoothClass.Device.Major.WEARABLE` 或心率服务 UUID `0000180D-0000-1000-8000-00805F9B34FB`；
2. **小米运动健康等 App 进程状态与权限**：
   - 检查 `com.mi.health` 是否拥有 `WRITE_HEART_RATE` 权限且被授予；
3. **GhostRun UI 参数与策略联动**：
   - 模拟页面提供心率仿真选项：`[智能防护 (推荐)]` / `[强制注入]` / `[关闭]`；
   - 自动将当前速度、步频与仿真时长通过 `Settings.Global` 或跨进程通道共享给 Xposed 模块。

---

## 5. 后续落地实施计划 (Roadmap)

1. **Phase 1**：在 `core` 模块中编写 `HeartRateModel.kt`，实现基于速度、步频与时长的生理心率函数及单元测试（覆盖起跑爬升、漂移与恢复）；
2. **Phase 2**：在 `GhostRunModule.kt` 中适配 Android 14/15 的 Health Connect 客户端调用链 Hook（拦截 `HealthConnectClient` 或 `IHealthConnectService` 的 Binder 调用）；
3. **Phase 3**：打通 `Settings.Global` 状态同步与 `dataOrigin` 真实指纹克隆。
