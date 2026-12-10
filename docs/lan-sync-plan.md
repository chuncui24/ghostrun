# 编辑器 ↔ App 联动方案（WLAN 同步 + 参数解耦 + GPX/TCX 导入）

> 状态：**方案文档**，尚未实施。实施拆为 PR-A / PR-B / PR-C 三步，各自独立 agent 执行。
> 现状盘点基于 2026-12-07 main（`64506fe`）实测。

## 1. 目标

- **编辑器 → App**：下发路线与模拟参数（PC 画图更舒服，手机执行）
- **App → 编辑器**：上传手机录制的路线、导出日志
- 前提：同一 WLAN，**广播发现 + PIN 配对**

### 明确不做

- ❌ **远程控制**（从 PC 启停模拟、改权限、执行命令）—— 攻击面过大，易成「GhostRun2shell」类漏洞
- ❌ **跨网络同步**（需中继服务器，违背轻量原则）
- ❌ **路线库批量同步**（校内路线数量有限，需求低）

## 2. 现状盘点（2026-12-07 实测）

### 2.1 数据结构

`core/route/Track.kt`：`id` / `name` / `points` / `loop` / `createdAt`，**无任何模拟参数**。

`core/sim/SimulationConfig.kt` 相关字段：`loopCount`、`pathJitterMeters`、`pathJitterSide`、
`altitudeJitterMeters`、`gnssSatelliteJitterRatio`、`cadenceJitterRatio`、`heartRateJitterScale`。

**问题**：这些参数是 `SettingsStore` 的**全局设置**（`KEY_LOOPS`、`KEY_PATH_JITTER`、
`KEY_GNSS_JITTER`、`KEY_ALT_JITTER`、`KEY_PATH_JITTER_SIDE`、`KEY_HR_JITTER_SCALE`），
不随路线走。编辑器下发路线时，圈数/抖动不会跟着过来。

### 2.2 GPX / TCX

- `core` 与 `app` **均无** GPX/TCX 解析实现；
- 编辑器 `EditorState.kt` 有相关提及，未形成导入能力。

### 2.3 通信基础设施

- 编辑器：`HttpMode` 已在 127.0.0.1:8787(API) / 8788(静态) 跑通；
- App：**无**局域网服务端；
- 序列化：`TrackJsonCodec` 成熟。

## 3. 参数解耦设计（PR-A）

### 3.1 设计

```kotlin
data class Track(
    val id: String,
    val name: String,
    val points: List<TrackPoint>,
    val loop: Boolean = true,
    val createdAt: Long = 0L,
    // 新增：可选的模拟参数快照。null = 使用全局设置（向下兼容旧数据）
    val profile: TrackProfile? = null,
)

/** 路线级模拟参数子集，与 SimulationConfig 解耦。字段可空 = 逐项回退全局。 */
data class TrackProfile(
    val loopCount: Int? = null,
    val pathJitterMeters: Double? = null,
    val pathJitterSide: PathJitterSide? = null,
    val altitudeJitterMeters: Double? = null,
    val gnssSatelliteJitterRatio: Double? = null,
)
```

**要点**：
1. 字段**全部可空** —— 逐项回退，不是全有或全无；
2. `null` = 用全局 —— 旧 JSON 无此字段时行为完全不变；
3. **不改 `SimulationConfig`** —— 它仍是运行时配置，`TrackProfile` 只是「建议值」；
4. 提供 `TrackProfile.applyTo(config: SimulationConfig): SimulationConfig` 合并函数。

### 3.2 编解码

`TrackJsonCodec`：
- `encodeObject`：`profile != null` 时写 `"profile": {...}`，否则不写；
- `decodeObject`：无 `profile` 字段 → `null`（**不报错**，兼容旧数据）；
- 字段缺失/类型异常 → 该字段回退 `null`（参考现有 `optStringOrNull` 的防御风格）。
- `TrackLibrary` 编解码同步支持。

### 3.3 App 侧接入

- `SettingsStore` 全局值作为 fallback；
- 启动模拟时：`track.profile?.applyTo(globalConfig) ?: globalConfig`；
- 设置页对有 `profile` 的路线提示「本路线自带参数」。

### 3.4 验收

- [ ] 旧 JSON（无 `profile`）解码后 `profile == null`，行为不变；
- [ ] 新 JSON 往返编解码一致；
- [ ] 部分字段为 null 时正确回退；
- [ ] 新测试已登记到 `:core:manualTest` 的 `args(...)`；
- [ ] `build.cmd check` 绿。

## 4. GPX / TCX 导入（PR-B）

### 4.1 设计

- `core/io/GpxCodec.kt`：解析 `<trkpt lat lon>` + `<ele>` + `<time>` → `Track`；
- `core/io/TcxCodec.kt`：解析 `<Trackpoint>` → `Track`；
- 统一入口 `TrackImport.parse(text, format)`，按扩展名/内容嗅探。

### 4.2 坐标系（关键）

- **GPX/TCX 一律视为 WGS-84**（国际标准）；
- 导入**不做转换**，直接存 WGS-84（符合 §3.1「磁盘存储 = WGS-84」）；
- 编辑器展示时才转 GCJ-02；
- ⚠️ **禁止自行写转换公式**，只用 `core.geo.CoordTransform`。

### 4.3 边界

- 空轨迹 / 单点 / 无 `ele` → 默认值或跳过无效点；
- 非法坐标（NaN、越界）按现有 `isValidCoordinate()` 同款规则剔除；
- 大文件（>10MB）需限制或流式处理。

### 4.4 App 侧

- 路线列表增加「导入 GPX/TCX」入口（`OpenDocument`）；
- 导入后可选择写入默认 `profile`。

## 5. WLAN 同步（PR-C）

### 5.1 发现与配对

```
App：NsdManager 注册 _ghostrun._tcp，附带设备名 + 端口
编辑器：扫描发现 → 列表展示 → 用户选择
配对：App 生成一次性 6 位 PIN → 编辑器输入 → 交换长期 token
之后：HTTP + Header 带 token，无需再配对
```

- **降级**：mDNS 不可用（AP 隔离）时，提供手工输入 IP + PIN；
- **安全**：PIN 一次性、限时 5 分钟、失败 3 次锁定；token 不落明文日志。

### 5.2 传输内容

| 方向 | 内容 |
|---|---|
| 编辑器 → App | 单条路线 JSON（含 `profile`）、模拟参数 |
| App → 编辑器 | 手机录制的路线、日志导出（文本） |

### 5.3 接口草案

```
GET  /api/info              → {name, version, hasRoute}
POST /api/pair              → {pin} → {token}
POST /api/track             → 下发路线（需 token）
GET  /api/track/recorded    → 拉取录制路线（需 token）
GET  /api/logs              → 导出日志（需 token）
```

### 5.4 验收

- [ ] 同一 WLAN 下能发现设备；
- [ ] PIN 错误 3 次后锁定；
- [ ] 路线双向传输成功且坐标系正确（存 WGS-84）；
- [ ] 断开网络后编辑器不崩溃。

## 6. 实施顺序与归属

| 阶段 | 内容 | 目录归属（§2.2.1） |
|---|---|---|
| **PR-A** | 参数解耦（`Track.profile` + 编解码 + app 接入） | `core/**` + `app/data/**` |
| **PR-B** | GPX/TCX 导入 | `core/io/**` + `app/ui/**` |
| **PR-C** | WLAN 同步 | `app/service/**` + `editor/**` |

**依赖**：B 与 C 都依赖 A（profile 随路线传输）。**A 必须先合。**

## 7. 风险

- **兼容性**：`profile` 为可空字段，旧数据无感；但需确认 `TrackLibrary` 序列化也兼容。
- **坐标系**：部分国内工具导出的 GPX 实为 GCJ-02，会偏移 —— 文档需注明「仅支持标准 WGS-84」。
- **mDNS 兼容**：部分校园 AP 隔离客户端，必须保留手工 IP 兜底。

## 8. 实现记录：PR-C1 配对通道（2026-12-10）

PR-C1 只做「通道 + 配对 + 鉴权」，路线与参数的 pull/push 留给 PR-C2。落地时和 §5 草案有两处有意偏差：

1. **服务端放在电脑，不在手机。** 编辑器已有 HTTP 服务与数据目录；手机端当服务端要额外处理前台服务、Doze 与 IP 变化。手机当客户端只需要一次 PIN 交换 + `HttpURLConnection`。
2. **独立端口 8790，不复用主 API（8787）。** 主 API 暴露到局域网等于把整个路线库交出去；同步服务只挂 `/api/info`、`/api/pair`、`/api/sync/state`，未配对时唯一可访问的是 `/api/info`。

| 端 | 文件 | 作用 |
|---|---|---|
| editor | `editor/.../sync/SyncPairing.kt` | 6 位 PIN（5 分钟、错 3 次关闭）+ 令牌签发 / 校验 / 持久化（`paired-devices.properties`） |
| editor | `editor/.../sync/SyncServer.kt` | 0.0.0.0:8790；拒绝带 `Origin` 的浏览器请求；令牌头 `X-GhostRun-Token` |
| editor | `editor/.../sync/LanAddress.kt` | 枚举局域网 IPv4，私有网段优先、虚拟网卡后置 |
| editor | `LauncherController` / `LauncherUi` | 「手机连接」页面：地址、配对码倒计时、已配对设备、解除 |
| app | `app/.../data/SyncStore.kt` | 保存 host / port / token / 设备 id |
| app | `app/.../data/SyncClient.kt` | `/api/info`、`/api/pair`、`/api/sync/state` |
| app | `app/.../ui/settings/PairingState.kt` | 三套主题共用的配对状态机 |
| app | Miuix / MD3E / COUI 设置页 | 各自 stage 12 / 16 / 16 的「与电脑连接」 |

协议常量：`apiVersion = 1`、`schema = 1`。手机发现 `apiVersion` 不一致时直接提示升级，不做兼容猜测。

明文 HTTP：`app/src/main/res/xml/network_security_config.xml` 放开明文，原因写在文件头；范围收敛在「用户自己配对的内网地址 + 5 分钟配对窗口」。要更严格可换自签 TLS + 配对时固定证书指纹，协议不用改。

Android 17（API 37）的「本地网络保护」：没授 `ACCESS_LOCAL_NETWORK` 时，应用发往 192.168/10.x/172.16 的 socket 会被系统静默丢弃，表现和「两端不在同一 Wi-Fi」一样是 3 秒超时；`adb shell curl` 不受这条限制，拿着 shell 能通就断定网络没问题会误判。清单里已声明该权限，配对页在真正发请求前用 `rememberPairingGate` 申请，拒绝时给明确提示。老系统不认识这条权限，`required()` 直接返回 false，行为不变。

Windows 侧还有一层独立的坑：jpackage 打出来的程序没有防火墙规则，WLAN 被判定为「公用网络」时 8790 的入站会被整段丢弃。排查时先看 `Get-NetTCPConnection -LocalPort 8790` 是否在听，再从手机 `curl http://<ip>:8790/api/info` 验证，两步都通才轮到 PIN。

风险更新：mDNS 暂未接入（§7 的 AP 隔离结论没变），C1 先用「手输 IP + PORT」跑通；C2 再评估 mDNS / 热点兜底的优先级。
