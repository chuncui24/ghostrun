package com.ghostrun.editor.ui

import com.ghostrun.editor.model.EditorState
import com.ghostrun.editor.model.Viewport
import javafx.scene.canvas.Canvas
import javafx.scene.paint.Color
import javafx.scene.text.Font

/**
 * 把路线画到 Canvas 上。
 *
 * 分层绘制：
 * 1. 轨迹主线（半透明光晕 + 实线，方便在杂乱底图上分辨）
 * 2. 顶点（选中态高亮）
 * 3. 起终点标记
 * 4. 里程标注
 *
 * 注意：所有辅助函数都接收 Canvas 而不是 GraphicsContext。
 * 这是因为 OpenJFX 以 JPMS 模块发布，Kotlin 编译器在部分场景下
 * 无法直接解析 javafx.scene.canvas.GraphicsContext 的类名，
 * 但能通过 canvas.graphicsContext2D 的返回类型推断出它。
 */
object TrackPainter {

    private const val GLOW_WIDTH = 14.0
    private const val LINE_WIDTH = 4.0
    private const val VERTEX_RADIUS = 5.0
    private const val VERTEX_RADIUS_SELECTED = 8.0

    fun paint(canvas: Canvas, state: EditorState) {
        val gc = canvas.graphicsContext2D
        val w = canvas.width
        val h = canvas.height

        gc.clearRect(0.0, 0.0, w, h)
        drawGrid(canvas, state.viewport)

        val points = state.track.points
        if (points.isEmpty()) {
            gc.setFill(Color.rgb(140, 140, 140))
            gc.setFont(Font.font(15.0))
            gc.fillText("点击地图添加起点", w / 2.0 - 60.0, h / 2.0)
            return
        }

        val screen = points.map { p ->
            state.viewport.toScreen(p.lat, p.lng, w, h)
        }

        // 轨迹光晕
        gc.setLineWidth(GLOW_WIDTH)
        gc.setStroke(Color.rgb(56, 132, 255, 0.18))
        strokeLine(canvas, screen)

        // 轨迹主线
        gc.setLineWidth(LINE_WIDTH)
        gc.setStroke(Color.rgb(56, 132, 255, 0.95))
        strokeLine(canvas, screen)

        // 闭环：补一条首尾连线
        if (state.track.loop && screen.size >= 3) {
            gc.setLineWidth(LINE_WIDTH)
            gc.setStroke(Color.rgb(56, 132, 255, 0.35))
            gc.strokeLine(
                screen.last().first, screen.last().second,
                screen.first().first, screen.first().second,
            )
        }

        // 顶点
        for ((i, pt) in screen.withIndex()) {
            val selected = i == state.selectedPointIndex
            gc.setFill(if (selected) Color.rgb(255, 196, 0) else Color.WHITE)
            gc.setStroke(Color.rgb(30, 30, 30, 0.8))
            gc.setLineWidth(2.0)
            val r = if (selected) VERTEX_RADIUS_SELECTED else VERTEX_RADIUS
            gc.fillOval(pt.first - r, pt.second - r, r * 2, r * 2)
            gc.strokeOval(pt.first - r, pt.second - r, r * 2, r * 2)
        }

        // 起终点
        if (screen.size >= 2) {
            drawEndpoint(canvas, screen.first(), Color.rgb(46, 204, 113), "起")
            drawEndpoint(canvas, screen.last(), Color.rgb(231, 76, 60), "终")
        }

        drawStats(canvas, state)
    }

    private fun strokeLine(canvas: Canvas, pts: List<Pair<Double, Double>>) {
        if (pts.size < 2) return
        val gc = canvas.graphicsContext2D
        gc.beginPath()
        gc.moveTo(pts[0].first, pts[0].second)
        for (i in 1 until pts.size) {
            gc.lineTo(pts[i].first, pts[i].second)
        }
        gc.stroke()
    }

    private fun drawEndpoint(canvas: Canvas, at: Pair<Double, Double>, color: Color, label: String) {
        val gc = canvas.graphicsContext2D
        val r = 9.0
        gc.setFill(color)
        gc.setStroke(Color.WHITE)
        gc.setLineWidth(2.0)
        gc.fillOval(at.first - r, at.second - r, r * 2, r * 2)
        gc.strokeOval(at.first - r, at.second - r, r * 2, r * 2)

        gc.setFill(Color.WHITE)
        gc.setFont(Font.font(11.0))
        gc.fillText(label, at.first - 4.0, at.second + 4.0)
    }

    private fun drawGrid(canvas: Canvas, vp: Viewport) {
        val gc = canvas.graphicsContext2D
        val w = canvas.width
        val h = canvas.height
        gc.setLineWidth(1.0)
        gc.setStroke(Color.rgb(128, 128, 128, 0.10))
        val step = 100.0
        var x = 0.0
        while (x <= w) {
            gc.strokeLine(x, 0.0, x, h)
            x += step
        }
        var y = 0.0
        while (y <= h) {
            gc.strokeLine(0.0, y, w, y)
            y += step
        }
    }

    private fun drawStats(canvas: Canvas, state: EditorState) {
        val gc = canvas.graphicsContext2D
        val h = canvas.height
        val lines = listOf(
            "点数 " + state.track.points.size,
            "长度 " + String.format(java.util.Locale.US, "%.1f m", state.trackLengthMeters()),
            "缩放 " + String.format(java.util.Locale.US, "%.1f", state.viewport.zoom),
            "中心 " + String.format(java.util.Locale.US, "%.6f, %.6f", state.viewport.centerLat, state.viewport.centerLng),
        )
        val boxHeight = 20.0 * lines.size + 8.0
        val boxTop = h - boxHeight - 8.0
        gc.setFill(Color.rgb(0, 0, 0, 0.55))
        gc.fillRoundRect(8.0, boxTop, 240.0, boxHeight, 8.0, 8.0)
        gc.setFill(Color.WHITE)
        gc.setFont(Font.font(12.0))
        var textY = boxTop + 18.0
        for (l in lines) {
            gc.fillText(l, 16.0, textY)
            textY += 20.0
        }
    }

    /** 命中测试：找距离点击位置最近的顶点，超过阈值返回 -1。 */
    fun hitTestVertex(
        state: EditorState,
        x: Double,
        y: Double,
        widthPx: Double,
        heightPx: Double,
        thresholdPx: Double = 14.0,
    ): Int {
        val pts = state.track.points
        var best = -1
        var bestDist = thresholdPx
        for ((i, p) in pts.withIndex()) {
            val (sx, sy) = state.viewport.toScreen(p.lat, p.lng, widthPx, heightPx)
            val d = Math.hypot(sx - x, sy - y)
            if (d <= bestDist) {
                bestDist = d
                best = i
            }
        }
        return best
    }
}
