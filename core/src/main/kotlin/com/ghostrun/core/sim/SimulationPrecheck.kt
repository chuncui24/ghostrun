package com.ghostrun.core.sim

import com.ghostrun.core.env.EnvPlayback
import com.ghostrun.core.env.EnvSpoofMode
import com.ghostrun.core.route.Track
import com.ghostrun.core.route.TrackValidationReport
import com.ghostrun.core.route.TrackValidator
import java.util.Locale

enum class PrecheckSeverity {
    ERROR,
    WARNING,
}

data class PrecheckIssue(
    val severity: PrecheckSeverity,
    val title: String,
    val detail: String,
)

data class SimulationPrecheckReport(
    val trackReport: TrackValidationReport,
    val issues: List<PrecheckIssue>,
) {
    val hasBlockingErrors: Boolean
        get() = issues.any { it.severity == PrecheckSeverity.ERROR }

    val hasWarnings: Boolean
        get() = issues.any { it.severity == PrecheckSeverity.WARNING }

    val isClean: Boolean
        get() = issues.isEmpty()
}

/**
 * 模拟启动前联合检查：同时校验路线质量（[TrackValidator]）与 [SimulationConfig] 合法性。
 */
object SimulationPrecheck {

    fun inspect(
        track: Track,
        config: SimulationConfig,
        envSpoofMode: EnvSpoofMode = EnvSpoofMode.BLIND,
    ): SimulationPrecheckReport {
        val trackReport = TrackValidator.inspect(track)
        val issues = mutableListOf<PrecheckIssue>()

        if (!track.isUsable() || trackReport.pointCount < 2 || trackReport.lengthMeters <= 0.0) {
            issues += PrecheckIssue(
                severity = PrecheckSeverity.ERROR,
                title = "路线不可用",
                detail = "至少需要 2 个有效且不重合的坐标点（当前 ${trackReport.pointCount} 点，总长 ${fmt1(trackReport.lengthMeters)} m）。",
            )
        } else {
            if (trackReport.zeroOriginCount > 0) {
                issues += PrecheckIssue(
                    severity = PrecheckSeverity.WARNING,
                    title = "路线包含无效坐标点",
                    detail = "检测到 ${trackReport.zeroOriginCount} 个位于地球原点的异常坐标，请检查或重新绘制。",
                )
            }
            if (trackReport.outOfChinaCount > 0) {
                issues += PrecheckIssue(
                    severity = PrecheckSeverity.WARNING,
                    title = "包含境外坐标",
                    detail = "检测到 ${trackReport.outOfChinaCount} 个位于中国大陆边界之外的坐标点。",
                )
            }
            if (trackReport.jumpSegmentCount > 0) {
                issues += PrecheckIssue(
                    severity = PrecheckSeverity.WARNING,
                    title = "相邻点跳变过大",
                    detail = "有 ${trackReport.jumpSegmentCount} 段间距超过 ${TrackValidator.MAX_SEGMENT_METERS.toInt()} m（最大 ${fmt1(trackReport.maxJumpMeters)} m）。",
                )
            }
            if (trackReport.duplicateCount > 0) {
                issues += PrecheckIssue(
                    severity = PrecheckSeverity.WARNING,
                    title = "存在连续重复点",
                    detail = "有 ${trackReport.duplicateCount} 个相邻点间距小于 ${TrackValidator.DUPLICATE_TOLERANCE_METERS} m。",
                )
            }
        }

        // LINKED 模式下步频由运行期外部源决定，静态步频/速度告警没有意义，整体跳过
        if (config.pacingMode != PacingMode.LINKED) {
            val resolvedCadence = config.resolvedBaseCadence()
            val nominalSpeed = config.speedForCadence(resolvedCadence)

            if (config.hasMaxSpeed() && nominalSpeed > config.maxSpeedMps + 0.05) {
                issues += PrecheckIssue(
                    severity = PrecheckSeverity.WARNING,
                    title = "目标速度超出全局上限",
                    detail = "当前推导速度 ${fmt2(nominalSpeed)} m/s 高于全局上限 ${fmt2(config.maxSpeedMps)} m/s，运行时会被限速截断。",
                )
            } else if (!config.hasMaxSpeed() && nominalSpeed > 5.0) {
                issues += PrecheckIssue(
                    severity = PrecheckSeverity.WARNING,
                    title = "未开启全局限速且配速偏高",
                    detail = "当前速度 ${fmt2(nominalSpeed)} m/s（${fmt1(nominalSpeed * 3.6)} km/h），高速移动容易触发异常检测。",
                )
            } else if (nominalSpeed > 6.5) {
                issues += PrecheckIssue(
                    severity = PrecheckSeverity.WARNING,
                    title = "配速超出常规跑步区间",
                    detail = "当前速度 ${fmt2(nominalSpeed)} m/s（${fmt1(nominalSpeed * 3.6)} km/h），请确认是否符合预期。",
                )
            }

            val range = config.plausibleCadenceRange(nominalSpeed)
            val lo = range.start * 0.92
            val hi = range.endInclusive * 1.08
            if (resolvedCadence < lo || resolvedCadence > hi || resolvedCadence !in 30.0..260.0) {
                issues += PrecheckIssue(
                    severity = PrecheckSeverity.WARNING,
                    title = "步频与速度不匹配",
                    detail = "按当前速度 ${fmt2(nominalSpeed)} m/s 合理步频约 ${fmt1(lo)}~${fmt1(hi)} 步/分（含慢走），当前等效步频 ${fmt0(resolvedCadence)} 步/分。",
                )
            }
        }

        if (config.strideMeters < 0.45 || config.strideMeters > 1.45) {
            issues += PrecheckIssue(
                severity = PrecheckSeverity.WARNING,
                title = "步幅超出常见跑步范围",
                detail = "当前步幅 ${fmt2(config.strideMeters)} m，常见跑步区间为 0.45~1.45 m。",
            )
        }

        if (config.gnssSatelliteJitterRatio <= 0.0 && config.pathJitterMeters <= 0.0) {
            issues += PrecheckIssue(
                severity = PrecheckSeverity.WARNING,
                title = "定位拟真抖动已关闭",
                detail = "当前未开启卫星信号和轨迹微幅偏移，跑出的路线会像尺子画的一样笔直，建议适当开启。",
            )
        }

        // issue #161：回放模式依赖路线上的实采环境锚点。无锚点路线绝不凭空伪造
        // BSSID / CellIdentity，保持回退「清空致盲」，并在预检里明确引导。
        if (envSpoofMode == EnvSpoofMode.PLAYBACK &&
            track.isUsable() &&
            !EnvPlayback.hasAnchors(track)
        ) {
            issues += PrecheckIssue(
                severity = PrecheckSeverity.WARNING,
                title = "暂无实采环境锚点",
                detail = "当前路线没有采集到的 Wi-Fi / 基站环境锚点，回放模式将回退为「清空致盲」；" +
                    "如需回放，请在开启「录制时采集环境锚点」后实地录制一次该路线。",
            )
        }

        return SimulationPrecheckReport(
            trackReport = trackReport,
            issues = issues,
        )
    }

    private fun fmt0(v: Double): String = String.format(Locale.US, "%.0f", v)
    private fun fmt1(v: Double): String = String.format(Locale.US, "%.1f", v)
    private fun fmt2(v: Double): String = String.format(Locale.US, "%.2f", v)
}
