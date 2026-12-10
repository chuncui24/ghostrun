package com.ghostrun.core.sync

import com.ghostrun.core.route.Track
import java.security.MessageDigest

/**
 * 路线内容指纹（PR-C2）。
 *
 * 为什么不用 `TrackJsonCodec.encode()` 的字符串直接哈希：编解码走 `org.json.JSONObject`，
 * 底层是 HashMap，字段顺序在不同 JVM / Android 版本上没有保证，同一份数据可能编出
 * 两种字节序。指纹自己按固定顺序拼串，只关心「内容是否变了」，两端各自计算才能对上。
 *
 * 参与哈希的字段：id、name、loop、createdAt、profile 全部子字段、点序列。
 * 不含 `lengthMeters` / `pointCount` —— 它们由点序列推导，重复纳入只会放大浮点误差。
 */
object TrackFingerprint {

    /** 版本前缀：以后改字段集合时换 v2，老客户端的指纹会自然失配而不是误判成「没变」。 */
    private const val VERSION = "v1"

    fun of(track: Track): String {
        val sb = StringBuilder(96 + track.points.size * 48)
        sb.append(VERSION).append('|')
            .append(track.id).append('|')
            .append(track.name).append('|')
            .append(track.loop).append('|')
            .append(track.createdAt).append('|')
        val profile = track.profile
        if (profile == null) {
            sb.append('-')
        } else {
            sb.append(profile.loopCount).append(',')
                .append(profile.pathJitterMeters).append(',')
                .append(profile.pathJitterSide?.name).append(',')
                .append(profile.altitudeJitterMeters).append(',')
                .append(profile.gnssSatelliteJitterRatio)
        }
        sb.append('|').append(track.points.size)
        for (p in track.points) {
            sb.append('|').append(p.lat).append(',').append(p.lng).append(',').append(p.alt)
        }
        return sha256Hex(sb.toString())
    }

    private fun sha256Hex(text: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
        val out = StringBuilder(digest.size * 2)
        for (b in digest) {
            val v = b.toInt() and 0xFF
            out.append(HEX[v ushr 4]).append(HEX[v and 0x0F])
        }
        return out.toString()
    }

    private val HEX = "0123456789abcdef".toCharArray()
}
