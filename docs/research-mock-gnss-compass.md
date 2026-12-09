# 模拟定位下 GNSS 信号为空 / 罗盘不跟随的原因剖析（#75）

> 对应 issue：<https://github.com/chuncui24/ghostrun/issues/75>
> 现象目标：云职运动（`com.yunzhi.tiyu`），开启 GhostRun 模拟后应用内 GNSS 信号为空，
> 关闭模拟后恢复正常；同时应用内罗盘仍指向真实朝向，不跟随模拟轨迹。
>
> 本文只记录现象、原因与修复边界，不含实现代码。代码实现见后续 `fix/` 分支。

## 1. 现象与复现

| 条件 | 目标应用表现 |
| --- | --- |
| 关闭 GhostRun 模拟 | 地图定位正常，GNSS 卫星数/信号条正常，罗盘随手机转动 |
| 开启 GhostRun 模拟 | 位置能落到模拟点、轨迹能跑，但 GNSS 信号为空（0 星 / 无信号条） |
| 开启 GhostRun 模拟 | 地图/轨迹箭头或罗盘仍按真实手机朝向，不按轨迹航向 |

从目标应用的角度看，它同时收到了两组互相矛盾的输入：

- 位置：来自 GhostRun 注入的 TestProvider，坐标在模拟轨迹上；
- 卫星状态：来自系统 GNSS 栈，但真实 GNSS 引擎没有在工作，所以为空；
- 罗盘：来自真实传感器，指向手机实际朝向，和轨迹航向无关。

这不是云职运动独有的问题。任何同时读取「位置 + GNSS 状态」或「位置 + 传感器航向」的应用，
在模拟定位下都会遇到同样的破绽。

## 2. Android 定位栈里发生了什么

### 2.1 TestProvider 顶掉的是 Provider，不是 GNSS 引擎

GhostRun 通过 `LocationManager.addTestProvider("gps", ...)` 注册测试 Provider。
`LocationManagerService` 内部按 Provider 名维护一张表，同名注册会替换原有的 GPS Provider：

```text
请求 requestLocationUpdates("gps")
        │
        ├─ 模拟前：GnssLocationProvider → GNSS HAL → 真实芯片
        └─ 模拟后：TestProvider       → MockLocationInjector → 我们写入的坐标
```

位置能正常返回，是因为请求确实路由到了 TestProvider。但 `GnssStatus` 不走这条链路：

```text
registerGnssStatusCallback(callback)
        │
        └─ GnssStatusProvider → GNSS HAL → 真实芯片的卫星观测
```

TestProvider 被替换后，框架不再向真实 GNSS 引擎发起导航请求；多数设备上的 GNSS HAL
在没有活跃 session 后会停止上报卫星状态。于是：

- 目标应用注册的 `GnssStatus.Callback` 收不到 `onSatelliteStatusChanged`，或收到的状态是 0 星；
- 目标应用注册的 `OnNmeaMessageListener` 同样断流，拿不到 `$GPGGA` / `$GPGSV`。

### 2.2 `Location.extras` 补不了这个洞

GhostRun 注入的 `Location` 里可以带 `satellites`、`hdop` 等 extras，但这条路只对少数
直接读 extras 的应用有效。主流运动/地图 SDK 的取值路径是：

- `LocationManager.registerGnssStatusCallback(...)` → 读 `GnssStatus` 的卫星数与 C/N0；
- `LocationManager.addNmeaListener(...)` → 解析 NMEA 的 GGA/GSV/GSA；
- 部分 SDK 两者都注册，用 NMEA 做原始观测、用 GnssStatus 做信号条。

它们都不会去读 `Location.extras`。因此只补 extras，信号条依然是空的。

### 2.3 为什么「关掉 mock 就正常」

关闭模拟后，TestProvider 被移除，GPS Provider 回到真实的 `GnssLocationProvider`。
真实 GNSS 引擎重新收到导航请求，GnssStatus/NMEA 恢复上报，所以应用内信号条恢复正常。
这反过来印证了问题不在目标应用，而在模拟状态下系统 GNSS 数据源缺位。

## 3. 罗盘为什么是另一个破绽

模拟定位只改了「位置」，没有改「姿态」：

- 目标应用把注入点画在地图上，同时用 `TYPE_ROTATION_VECTOR`、
  `TYPE_GEOMAGNETIC_ROTATION_VECTOR`、`TYPE_ORIENTATION` 或 `TYPE_MAGNETIC_FIELD`
  计算手机朝向；
- 这些传感器仍然来自真实硬件。手机实际朝北、轨迹朝东时，地图箭头会指向北，
  而位置却在向东移动；
- 对风控/反作弊逻辑来说，「位置航向与传感器航向长期不一致」比「位置是 mock」
  更隐蔽，也更像真实用户拿着手机原地转身。

因此修复不能只补 GNSS，还要让罗盘在模拟期间跟随轨迹航向。

## 4. 修复边界与方案选择

### 4.1 只在目标进程内补数据

GhostRun 已经通过 LSPosed 作用域控制生效范围。修复应遵循同样的边界：

- 只在被作用域覆盖的目标进程里 hook；
- 不修改系统全局 GNSS、不向系统注入假 NMEA、不影响未作用域的应用；
- 模拟停止后立即恢复真实回调，不留下全局副作用。

### 4.2 用同一帧模拟数据合成 GNSS 与罗盘

合成数据必须和注入的 `Location` 同源，否则会出现「位置在 A、卫星几何在 B」的新破绽。
当前模拟帧已经包含：

- WGS-84 坐标、海拔、速度、航向；
- 卫星数、信号质量、HDOP、精度、是否锁定；
- 步频、心率等运动状态。

修复把这些字段作为输入，在目标进程内生成：

1. `GnssStatus`：按卫星数合成星座分布、高度角、方位角、C/N0、参与解算标记；
2. NMEA：GGA/RMC/GSA/GSV，和 GnssStatus 使用同一片星空、同一帧时间/坐标/航向；
3. 罗盘：旋转矢量、磁场、方向传感器，以及 `SensorManager.getOrientation` 出口，
   统一改写成当前模拟航向；俯仰/横滚保持真实值，避免把手机「掰平」。

### 4.3 被否决的方案

| 方案 | 否决原因 |
| --- | --- |
| 只补 `Location.extras` | 主流 SDK 不读 extras，信号条仍然为空 |
| 直接向系统注入 NMEA | 需要系统级权限/改 HAL，超出应用权限，且会影响所有应用 |
| 全局伪造传感器 | 会破坏系统 UI、相机防抖、AR 等所有依赖真实姿态的功能 |
| 改目标应用 | 每个目标 App 都要改，无法覆盖未知 SDK，也违背模块化边界 |

## 5. 修复后的预期行为

- 目标应用在模拟期间能收到非空 `GnssStatus`，卫星数/信号条与模拟帧一致；
- 注册 NMEA 的应用能收到校验和正确的 GGA/RMC/GSA/GSV，且与注入位置同帧；
- `Location.isMock()` / `isFromMockProvider()` 在模拟期间返回 false，避免应用先丢弃定位；
- 罗盘航向跟随轨迹 bearing，俯仰/横滚不变；暂停时保持最后航向，停止后恢复真实传感器；
- 未作用域应用完全不受影响。

## 6. 验证方式

代码合入后建议按以下顺序验证（需要真机 + LSPosed 作用域）：

1. `adb logcat -s GhostRunGnss GhostRunGnssHub GhostRunCompass` 确认 hook 安装与合成器启动；
2. 在目标应用内观察卫星数/信号条是否非空，转动手机确认罗盘是否仍指向轨迹航向；
3. 用 NMEA dump 工具确认 `$GPGGA` 的定位质量、卫星数、HDOP、海拔与注入帧一致；
4. 停止模拟，确认目标应用信号条恢复真实状态、罗盘回到真实朝向；
5. 对未加入作用域的 App 做对照，确认无变化。

> 当前开发环境没有连接真机（`adb devices` 为空），本次只能完成编译、单测与代码推理；
> 真机验证需要在配置了 LSPosed 作用域的设备上补做。

## 7. 涉及模块

- `core/sim`：纯 JVM 的合成模型、NMEA 生成、罗盘数学、跨进程序列化协议；
- `app-模拟层`：`MockLocationService` 发布实时帧，`StepProvider` 下发帧字段；
- `app-xposed`：目标进程内的 `GnssStatus` / NMEA / mock 标记 / 罗盘 hook；
- `docs`：本文（原因剖析）。

按仓库 `AGENTS.md` 的目录锁，代码改动集中在 core + app 模拟层 + xposed；
文档单独走 `docs/` 分支，避免和代码 PR 混在一起。
