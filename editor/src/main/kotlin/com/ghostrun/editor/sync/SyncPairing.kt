package com.ghostrun.editor.sync

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Properties

/**
 * 局域网配对会话与长期令牌存储（docs/lan-sync-plan.md §5.1，PR-C1）。
 *
 * 安全边界：
 * - 配对窗口只由用户在启动器里显式打开，5 分钟过期，输错 3 次立即关闭（要重新生成 PIN）；
 * - 令牌只在配对成功时签发一次，之后所有同步接口都要求它；
 * - 令牌不写日志、不回传给编辑器前端，只落在用户数据目录的 `paired-devices.properties`，
 *   在 POSIX 上顺手收紧成 600。
 *
 * 线程模型：HTTP 线程与 Compose UI 线程都会读，全部方法 `@Synchronized`。
 */
class SyncPairing(
    private val storeFile: File,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    data class Device(
        val id: String,
        val name: String,
        val token: String,
        val pairedAt: Long,
        val lastSeenAt: Long,
    )

    sealed interface PairResult {
        data class Ok(val device: Device) : PairResult

        /** [reason] 直接进响应体：`pin_invalid` / `pairing_closed`。 */
        data class Rejected(val reason: String, val remainingAttempts: Int) : PairResult
    }

    private val random = SecureRandom()
    private val devices = LinkedHashMap<String, Device>()

    private var pin: String = ""
    private var pinExpiresAt: Long = 0L
    private var failedAttempts: Int = 0

    /** lastSeenAt 每次请求都变，但没必要每次都落盘；最多一分钟写一次。 */
    private var lastSeenPersistedAt: Long = 0L

    init {
        runCatching { load() }
    }

    /** 生成一份新的 6 位 PIN，重置错误计数并重新计时。 */
    @Synchronized
    fun openPairing(): String {
        pin = "%06d".format(random.nextInt(1_000_000))
        pinExpiresAt = clock() + WINDOW_MS
        failedAttempts = 0
        return pin
    }

    @Synchronized
    fun closePairing() {
        pin = ""
        pinExpiresAt = 0L
        failedAttempts = 0
    }

    @Synchronized
    fun pairingOpen(): Boolean =
        pin.isNotEmpty() && clock() < pinExpiresAt && failedAttempts < MAX_ATTEMPTS

    /** 配对窗口内返回当前 PIN；过期或已关闭返回 null，UI 不再显示旧码。 */
    @Synchronized
    fun activePin(): String? = if (pairingOpen()) pin else null

    /** 配对窗口关闭（成功 / 过期 / 锁定）后统一返回 0，调用方不用再区分状态。 */
    @Synchronized
    fun remainingAttempts(): Int =
        if (pairingOpen()) (MAX_ATTEMPTS - failedAttempts).coerceAtLeast(0) else 0

    /** 配对窗口剩余毫秒；窗口已关闭返回 0。 */
    @Synchronized
    fun remainingMs(): Long = if (pairingOpen()) (pinExpiresAt - clock()).coerceAtLeast(0L) else 0L

    /**
     * 校验 PIN 并签发令牌。成功后配对窗口立即关闭，同一张 PIN 不能再用第二次。
     */
    @Synchronized
    fun pair(inputPin: String, deviceId: String, deviceName: String): PairResult {
        if (!pairingOpen()) {
            closePairing()
            return PairResult.Rejected("pairing_closed", 0)
        }
        if (inputPin.trim() != pin) {
            failedAttempts++
            val left = remainingAttempts()
            if (failedAttempts >= MAX_ATTEMPTS) closePairing()
            return PairResult.Rejected("pin_invalid", left)
        }

        val now = clock()
        val device = Device(
            id = deviceId,
            name = deviceName.trim().ifBlank { "Android" }.take(MAX_DEVICE_NAME),
            token = newToken(),
            pairedAt = now,
            lastSeenAt = now,
        )
        devices[deviceId] = device
        persist()
        closePairing()
        return PairResult.Ok(device)
    }

    /** 令牌 → 设备；顺带刷新 lastSeenAt。比较用常量时间，避免按字节短路。 */
    @Synchronized
    fun verify(token: String?): Device? {
        if (token.isNullOrBlank()) return null
        val given = token.toByteArray(Charsets.UTF_8)
        val found = devices.values.firstOrNull {
            MessageDigest.isEqual(given, it.token.toByteArray(Charsets.UTF_8))
        } ?: return null

        val touched = found.copy(lastSeenAt = clock())
        devices[touched.id] = touched
        // 手机每 25 秒长轮询一次；每次都写盘既没必要也增加掉电写坏的风险。
        if (touched.lastSeenAt - lastSeenPersistedAt >= LAST_SEEN_PERSIST_MS) {
            lastSeenPersistedAt = touched.lastSeenAt
            persist()
        }
        return touched
    }

    @Synchronized
    fun devices(): List<Device> = devices.values.toList()

    @Synchronized
    fun revoke(deviceId: String) {
        if (devices.remove(deviceId) != null) persist()
    }

    @Synchronized
    fun revokeAll() {
        if (devices.isEmpty()) return
        devices.clear()
        persist()
    }

    /** 32 字节随机数 → 64 位十六进制。 */
    private fun newToken(): String {
        val bytes = ByteArray(TOKEN_BYTES)
        random.nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it.toInt() and 0xFF) }
    }

    private fun load() {
        if (!storeFile.isFile) return
        val p = Properties()
        storeFile.inputStream().use { p.load(it) }
        val count = p.getProperty("count")?.toIntOrNull() ?: 0
        for (i in 0 until count) {
            val id = p.getProperty("d$i.id")?.takeIf { it.isNotBlank() } ?: continue
            val token = p.getProperty("d$i.token")?.takeIf { it.isNotBlank() } ?: continue
            devices[id] = Device(
                id = id,
                name = p.getProperty("d$i.name").orEmpty(),
                token = token,
                pairedAt = p.getProperty("d$i.pairedAt")?.toLongOrNull() ?: 0L,
                lastSeenAt = p.getProperty("d$i.lastSeenAt")?.toLongOrNull() ?: 0L,
            )
        }
    }

    /**
     * 配对记录落盘：先写同目录临时文件，再原子替换。
     *
     * 直接 `outputStream()` 覆盖时，进程在写到一半被强杀/断电会留下半截文件，
     * 下次启动解析不出设备——「配过一次就永久保存」就断在这里。
     */
    private fun persist() {
        runCatching {
            storeFile.parentFile?.mkdirs()
            val p = Properties()
            p.setProperty("count", devices.size.toString())
            devices.values.forEachIndexed { i, d ->
                p.setProperty("d$i.id", d.id)
                p.setProperty("d$i.name", d.name)
                p.setProperty("d$i.token", d.token)
                p.setProperty("d$i.pairedAt", d.pairedAt.toString())
                p.setProperty("d$i.lastSeenAt", d.lastSeenAt.toString())
            }
            val tmp = File(storeFile.parentFile, storeFile.name + ".tmp")
            tmp.outputStream().use { out ->
                p.store(out, "GhostRun paired devices")
                out.flush()
            }
            try {
                Files.move(
                    tmp.toPath(),
                    storeFile.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE,
                )
            } catch (_: Throwable) {
                // 个别文件系统不支持 ATOMIC_MOVE；退回普通替换，至少内容已经写完整
                Files.move(tmp.toPath(), storeFile.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
            restrictPermissions()
        }
    }

    /** Windows 上 setPosixFilePermissions 会抛 UnsupportedOperationException，忽略即可。 */
    private fun restrictPermissions() {
        runCatching {
            Files.setPosixFilePermissions(
                storeFile.toPath(),
                java.nio.file.attribute.PosixFilePermissions.fromString("rw-------"),
            )
        }
    }

    companion object {
        /** 配对窗口时长：5 分钟。 */
        const val WINDOW_MS = 5 * 60 * 1000L

        /** 输错 3 次关闭配对窗口。 */
        const val MAX_ATTEMPTS = 3

        private const val TOKEN_BYTES = 32
        private const val MAX_DEVICE_NAME = 48

        /** 长轮询会不断刷新 lastSeenAt；最多一分钟落一次盘。 */
        private const val LAST_SEEN_PERSIST_MS = 60_000L
    }
}
