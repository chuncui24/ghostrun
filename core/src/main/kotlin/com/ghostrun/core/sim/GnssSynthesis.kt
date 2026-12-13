package com.ghostrun.core.sim

/**
 * 一颗合成卫星的观测值，字段语义与 `android.location.GnssStatus` 一一对应。
 *
 * 为什么不直接返回 `GnssStatus`：core 是纯 JVM 模块（editor 也依赖），
 * 不能引 Android 类。由 app 侧的 Xposed 钩子把这里的模型翻译成 GnssStatus / NMEA。
 */
data class SyntheticSatellite(
    val svid: Int,
    /** 星座类型：与 GnssStatus.CONSTELLATION_* 相同。 */
    val constellationType: Int,
    val cn0DbHz: Float,
    val elevationDeg: Float,
    val azimuthDeg: Float,
    /** 是否参与定位解算。 */
    val usedInFix: Boolean,
    val hasAlmanacData: Boolean,
    val hasEphemerisData: Boolean,
    val carrierFrequencyHz: Float,
) {
    /** NMEA talker：GP / BD / GA / GL。 */
    val talker: String get() = GnssSynthesis.talkerFor(constellationType)
}

object GnssSynthesis {

    /** 与 android.location.GnssStatus 的常量保持同值（core 不能引 Android 类）。 */
    const val CONSTELLATION_GPS = 1
    const val CONSTELLATION_GLONASS = 3
    const val CONSTELLATION_QZSS = 4
    const val CONSTELLATION_BEIDOU = 5
    const val CONSTELLATION_GALILEO = 6

    private data class Constellation(
        val type: Int,
        val talker: String,
        val firstSvid: Int,
        val svidCount: Int,
        val carrierFrequencyHz: Float,
    )

    private val CONSTELLATIONS = listOf(
        Constellation(CONSTELLATION_GPS, "GP", 1, 32, 1575.42e6f),
        Constellation(CONSTELLATION_BEIDOU, "BD", 201, 30, 1561.098e6f),
        Constellation(CONSTELLATION_GALILEO, "GA", 301, 24, 1575.42e6f),
        Constellation(CONSTELLATION_QZSS, "QZ", 193, 10, 1575.42e6f),
        Constellation(CONSTELLATION_GLONASS, "GL", 65, 24, 1602.0e6f),
    )

    fun talkerFor(constellationType: Int): String = when (constellationType) {
        CONSTELLATION_BEIDOU -> "BD"
        CONSTELLATION_GALILEO -> "GA"
        CONSTELLATION_QZSS -> "QZ"
        CONSTELLATION_GLONASS -> "GL"
        else -> "GP"
    }

    /**
     * 按「卫星数 + 信号质量 + 当前航向 + 已运行秒数」合成一组卫星观测。
     *
     * 真实 GNSS 的几何不是随机噪声：卫星方位角相对航向缓慢变化（人转向时整片星空跟着转），
     * 高度角与信噪比正相关，低高度角卫星明显更弱。这里用确定性哈希 + 慢漂移模拟，
     * 同一组输入总是得到同一片星空，便于单测。
     *
     * @param count 可见卫星数（0 表示未锁定，返回空列表）
     * @param signalQuality 0~3，越低整片星空信噪比越差
     * @param bearingDeg 当前航向（0=正北，顺时针）
     * @param elapsedSeconds 模拟已运行秒数，用于让卫星缓慢移动
     */
    fun satellites(
        count: Int,
        signalQuality: Int,
        bearingDeg: Double,
        elapsedSeconds: Double,
        seed: Long = 0L,
    ): List<SyntheticSatellite> {
        val total = count.coerceIn(0, 32)
        if (total == 0) return emptyList()
        val quality = signalQuality.coerceIn(0, 3)
        val result = ArrayList<SyntheticSatellite>(total)
        for (index in 0 until total) {
            val c = constellationFor(index, total)
            val rng = java.util.Random(seed * 31L + index.toLong() * 2654435761L)
            val elevation = 8.0 + rng.nextDouble() * 76.0          // 8.0~83.99
            val azimuthOffset = rng.nextDouble() * 360.0             // 0~359.99
            // 慢漂移：每颗卫星 ±0.03~0.21 度/秒，方向由哈希决定
            val driftPerSec = ((rng.nextInt(15) - 7) / 100.0) * 0.3
            val azimuth = normalizeDegrees(bearingDeg + azimuthOffset + driftPerSec * elapsedSeconds)
            val elevationPenalty = if (elevation < 20.0) 5.0 else 0.0
            val baseCn0 = when (quality) {
                3 -> 41.0
                2 -> 34.0
                1 -> 27.0
                else -> 16.0
            }
            val cn0 = (baseCn0 + rng.nextDouble() * 7.0 - elevationPenalty)
                .coerceIn(5.0, 48.0)
            val svid = c.firstSvid + (index % c.svidCount)
            result.add(
                SyntheticSatellite(
                    svid = svid,
                    constellationType = c.type,
                    cn0DbHz = round1(cn0),
                    elevationDeg = round1(elevation),
                    azimuthDeg = round1(azimuth),
                    usedInFix = index < total - 1,
                    hasAlmanacData = true,
                    hasEphemerisData = true,
                    carrierFrequencyHz = c.carrierFrequencyHz,
                ),
            )
        }
        return result
    }

    /**
     * 按卫星数分配星座：GPS 约五成，北斗两成，Galileo 一成，QZSS 一成，GLONASS 兜底。
     *
     * 中国地区真实手机经常能收到 1~3 颗 QZSS（日本准天顶），补上它以后
     * 多星座 GSA / GSV 才和真实接收机一致。
     */
    private fun constellationFor(index: Int, total: Int): Constellation {
        val ratio = (index + 1).toDouble() / total.toDouble()
        return when {
            ratio <= 0.50 -> CONSTELLATIONS[0]
            ratio <= 0.72 -> CONSTELLATIONS[1]
            ratio <= 0.84 -> CONSTELLATIONS[2]
            ratio <= 0.94 -> CONSTELLATIONS[3]
            else -> CONSTELLATIONS[4]
        }
    }

    private fun round1(v: Double): Float = (Math.round(v * 10.0) / 10.0).toFloat()

    private fun normalizeDegrees(v: Double): Double {
        var d = v % 360.0
        if (d < 0.0) d += 360.0
        return d
    }
}
