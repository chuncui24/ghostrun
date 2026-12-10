package com.ghostrun.editor.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/**
 * 配对会话：PIN 窗口、错误锁定、令牌持久化。
 *
 * 全部用注入时钟，不 sleep；文件用临时文件，不碰用户数据目录。
 */
class SyncPairingTest {

    private var now: Long = 1_000_000L

    private fun newStore(): File =
        Files.createTempFile("ghostrun-pair", ".properties").toFile().also { it.delete() }

    private fun newPairing(file: File): SyncPairing = SyncPairing(file) { now }

    @Test
    fun `正确 PIN 签发令牌且可校验`() {
        val pairing = newPairing(newStore())
        val pin = pairing.openPairing()
        assertEquals(6, pin.length)

        val result = pairing.pair(pin, "device-aaaaaa", "Xiaomi 15")
        assertTrue(result is SyncPairing.PairResult.Ok)
        val device = (result as SyncPairing.PairResult.Ok).device

        assertNotNull(pairing.verify(device.token))
        assertNull(pairing.verify("deadbeef"))
        assertNull(pairing.verify(null))
    }

    @Test
    fun `输错三次关闭配对窗口`() {
        val pairing = newPairing(newStore())
        val pin = pairing.openPairing()
        val wrong = if (pin == "000000") "000001" else "000000"

        repeat(2) {
            val r = pairing.pair(wrong, "device-aaaaaa", "phone")
            assertTrue(r is SyncPairing.PairResult.Rejected)
            assertEquals(2 - it, (r as SyncPairing.PairResult.Rejected).remainingAttempts)
            assertTrue(pairing.pairingOpen())
        }

        val third = pairing.pair(wrong, "device-aaaaaa", "phone")
        assertEquals("pin_invalid", (third as SyncPairing.PairResult.Rejected).reason)
        assertEquals(0, third.remainingAttempts)
        assertFalse(pairing.pairingOpen())

        // 锁定后连正确 PIN 也不认，必须重新生成。
        val afterLock = pairing.pair(pin, "device-aaaaaa", "phone")
        assertEquals("pairing_closed", (afterLock as SyncPairing.PairResult.Rejected).reason)
    }

    @Test
    fun `PIN 五分钟后过期`() {
        val pairing = newPairing(newStore())
        val pin = pairing.openPairing()
        now += SyncPairing.WINDOW_MS

        assertFalse(pairing.pairingOpen())
        assertNull(pairing.activePin())
        assertEquals(0L, pairing.remainingMs())
        assertTrue(pairing.pair(pin, "device-aaaaaa", "phone") is SyncPairing.PairResult.Rejected)
    }

    @Test
    fun `配对成功后 PIN 立即失效`() {
        val pairing = newPairing(newStore())
        val pin = pairing.openPairing()
        assertTrue(pairing.pair(pin, "device-aaaaaa", "phone") is SyncPairing.PairResult.Ok)

        assertFalse(pairing.pairingOpen())
        assertEquals(0, pairing.remainingAttempts())
    }

    @Test
    fun `令牌写盘后可重新加载`() {
        val file = newStore()
        val first = newPairing(file)
        val token = (first.pair(first.openPairing(), "device-bbbbbb", "Pixel") as SyncPairing.PairResult.Ok)
            .device.token

        val reloaded = newPairing(file)
        val device = reloaded.verify(token)
        assertNotNull(device)
        assertEquals("Pixel", device?.name)
        assertEquals(1, reloaded.devices().size)
    }

    @Test
    fun `解除配对后令牌失效`() {
        val file = newStore()
        val pairing = newPairing(file)
        val token = (pairing.pair(pairing.openPairing(), "device-cccccc", "phone") as SyncPairing.PairResult.Ok)
            .device.token

        pairing.revoke("device-cccccc")
        assertNull(pairing.verify(token))
        assertTrue(pairing.devices().isEmpty())
        // 解除后重新加载也不能再认这个令牌。
        assertNull(newPairing(file).verify(token))
    }

    @Test
    fun `重复配对同一设备只保留一条`() {
        val pairing = newPairing(newStore())
        pairing.pair(pairing.openPairing(), "device-dddddd", "phone-1")
        val second = pairing.pair(pairing.openPairing(), "device-dddddd", "phone-2")

        assertTrue(second is SyncPairing.PairResult.Ok)
        assertEquals(1, pairing.devices().size)
        assertEquals("phone-2", pairing.devices().first().name)
    }
}
