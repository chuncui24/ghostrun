package com.ghostrun.editor

import com.ghostrun.core.route.Track
import com.ghostrun.core.io.TrackJsonCodec
import com.ghostrun.editor.model.EditMode
import com.ghostrun.editor.model.EditorState
import com.ghostrun.editor.model.Viewport
import com.ghostrun.editor.ui.TrackPainter
import javafx.application.Application
import javafx.application.Platform
import javafx.geometry.Insets
import javafx.geometry.Pos
import javafx.scene.Scene
import javafx.scene.canvas.Canvas
import javafx.scene.control.Button
import javafx.scene.control.Label
import javafx.scene.control.Separator
import javafx.scene.control.TextField
import javafx.scene.control.ToggleButton
import javafx.scene.control.ToggleGroup
import javafx.scene.input.KeyCode
import javafx.scene.input.MouseButton
import javafx.scene.input.ScrollEvent
import javafx.scene.layout.BorderPane
import javafx.scene.layout.HBox
import javafx.scene.layout.Priority
import javafx.scene.layout.VBox
import javafx.scene.paint.Color
import javafx.scene.text.Font
import javafx.stage.FileChooser
import javafx.stage.Stage

/**
 * GhostRun 路线编辑器。
 *
 * 设计取向：地图渲染用纯 JavaFX Canvas，不依赖任何在线瓦片服务，
 * 这样离线可用、不泄露坐标、也不会因为服务挂掉而打不开。
 * 后续要接真实底图时，把 [TrackPainter] 换成一个瓦片图层即可。
 */
class EditorApp : Application() {

    private lateinit var stage: Stage
    private lateinit var canvas: Canvas
    private lateinit var statusLabel: Label
    private lateinit var statsLabel: Label

    private var state = EditorState()

    /** 拖拽中的顶点下标，-1 表示没在拖。 */
    private var draggingVertex = -1

    /** 上一次鼠标位置，用于平移。 */
    private var lastMouseX = 0.0
    private var lastMouseY = 0.0
    private var panning = false

    /** 地图桥接，未配置 Web Key 时为 null（降级为纯 Canvas 模式）。 */
    private var amapBridge: com.ghostrun.editor.map.AmapBridge? = null

    /** 地图容器，叠在 Canvas 下面。 */
    private var mapHolder: javafx.scene.layout.StackPane? = null

    override fun start(primaryStage: Stage) {
        stage = primaryStage
        stage.title = "GhostRun 路线编辑器"
        stage.minWidth = 900.0
        stage.minHeight = 600.0

        canvas = Canvas(1100.0, 720.0)
        canvas.isMouseTransparent = true   // 鼠标事件交给地图层
        statusLabel = Label("就绪")
        statsLabel = Label()

        val root = BorderPane()
        root.top = buildToolbar()
        root.center = buildCenter()
        root.bottom = buildStatusBar()

        val scene = Scene(root, 1200.0, 800.0)
        stage.scene = scene
        stage.show()

        // 打开时把默认示例路线画出来，避免空白界面不知所措
        loadDemoTrack()
        redraw()
    }

    /**
     * 中间区域：地图底图 + 轨迹 Canvas 叠放。
     *
     * 有 Web Key 就用高德底图，没有就只有 Canvas（离线可用）。
     */
    private fun buildCenter(): javafx.scene.Node {
        val holder = javafx.scene.layout.StackPane()
        mapHolder = holder

        val webConfig = com.ghostrun.editor.map.AmapWebConfig.fromLocalProperties(
            java.io.File("."),
        )

        if (webConfig.isComplete()) {
            val bridge = com.ghostrun.editor.map.AmapBridge(
                config = webConfig,
                onMapClick = { lat, lng -> onMapClick(lat, lng) },
                onViewChanged = { lat, lng, zoom -> onMapViewChanged(lat, lng, zoom) },
                onMapReady = { onMapReady() },
            )
            amapBridge = bridge
            val webView = bridge.createWebView(1100.0, 720.0)
            holder.children.add(webView)
            setStatus("地图加载中…")
        } else {
            holder.style = "-fx-background-color: #eceff1;"
            setStatus("未配置高德 Web Key，使用离线模式（local.properties 里填 AMAP_WEB_KEY）")
        }

        // Canvas 叠在地图上面，只画轨迹和顶点
        holder.children.add(canvas)
        javafx.scene.layout.StackPane.setAlignment(canvas, javafx.geometry.Pos.TOP_LEFT)

        // 事件绑定到 holder，这样地图和 Canvas 都能收到
        bindCanvasEvents(holder)
        return holder
    }

    // ---------- 工具栏 ----------

    private fun buildToolbar(): HBox {
        val modeGroup = ToggleGroup()

        fun modeButton(text: String, mode: EditMode, selected: Boolean): ToggleButton {
            val b = ToggleButton(text)
            b.toggleGroup = modeGroup
            b.isSelected = selected
            b.setOnAction {
                state = state.copy(mode = mode)
                setStatus("模式：$text")
                redraw()
            }
            return b
        }

        val drawBtn = modeButton("绘制", EditMode.DRAW, true)
        val moveBtn = modeButton("移动", EditMode.MOVE, false)
        val eraseBtn = modeButton("删除", EditMode.ERASE, false)
        val panBtn = modeButton("平移", EditMode.PAN, false)

        val newBtn = Button("新建")
        newBtn.setOnAction { newTrack() }

        val openBtn = Button("打开")
        openBtn.setOnAction { openTrack() }

        val saveBtn = Button("保存")
        saveBtn.setOnAction { saveTrack() }

        val saveAsBtn = Button("另存为")
        saveAsBtn.setOnAction { saveTrackAs() }

        val fitBtn = Button("适应窗口")
        fitBtn.setOnAction { fitToTrack() }

        val loopBtn = ToggleButton("闭环")
        loopBtn.isSelected = state.track.loop
        loopBtn.setOnAction {
            state = state.copy(track = state.track.copy(loop = loopBtn.isSelected), dirty = true)
            setStatus(if (loopBtn.isSelected) "已设为闭环" else "已设为开放路线")
            redraw()
        }

        val nameField = TextField(state.track.name)
        nameField.prefWidth = 160.0
        nameField.setOnAction {
            state = state.copy(track = state.track.copy(name = nameField.text), dirty = true)
            setStatus("名称已改为 ${nameField.text}")
        }

        val bar = HBox(
            8.0,
            Label("模式:"),
            drawBtn, moveBtn, eraseBtn, panBtn,
            Separator(),
            newBtn, openBtn, saveBtn, saveAsBtn,
            Separator(),
            fitBtn, loopBtn,
            Separator(),
            Label("名称:"), nameField,
        )
        bar.alignment = Pos.CENTER_LEFT
        bar.padding = Insets(8.0)
        bar.style = "-fx-background-color: #f5f5f5;"
        HBox.setHgrow(nameField, Priority.ALWAYS)
        return bar
    }

    private fun buildStatusBar(): HBox {
        val box = HBox(16.0, statusLabel, statsLabel)
        box.alignment = Pos.CENTER_LEFT
        box.padding = Insets(6.0, 12.0, 6.0, 12.0)
        box.style = "-fx-background-color: #eceff1;"
        HBox.setHgrow(statsLabel, Priority.ALWAYS)
        statsLabel.style = "-fx-text-alignment: right;"
        return box
    }

    // ---------- 画布交互 ----------

    private fun bindCanvasEvents(target: javafx.scene.Node) {
        target.setOnMousePressed { e ->
            val w = canvas.width
            val h = canvas.height

            if (e.button == MouseButton.PRIMARY) {
                when (state.mode) {
                    EditMode.DRAW -> addPointAt(e.x, e.y, w, h)
                    EditMode.MOVE -> {
                        val idx = TrackPainter.hitTestVertex(state, e.x, e.y, w, h)
                        if (idx >= 0) {
                            draggingVertex = idx
                            state = state.copy(selectedPointIndex = idx)
                            setStatus("正在拖动第 ${idx + 1} 个点")
                        }
                    }
                    EditMode.ERASE -> erasePointAt(e.x, e.y, w, h)
                    EditMode.PAN -> {
                        panning = true
                        lastMouseX = e.x
                        lastMouseY = e.y
                    }
                }
            } else if (e.button == MouseButton.SECONDARY) {
                // 右键平移，任何模式下都可用
                panning = true
                lastMouseX = e.x
                lastMouseY = e.y
            }
            redraw()
        }

        target.setOnMouseDragged { e ->
            val w = canvas.width
            val h = canvas.height

            if (panning) {
                val dx = e.x - lastMouseX
                val dy = e.y - lastMouseY
                state = state.copy(viewport = state.viewport.panByPixels(-dx, -dy))
                lastMouseX = e.x
                lastMouseY = e.y
                redraw()
                return@setOnMouseDragged
            }

            if (draggingVertex >= 0 && state.mode == EditMode.MOVE) {
                val geo = state.viewport.fromScreen(e.x, e.y, w, h)
                val pts = state.track.points.toMutableList()
                if (draggingVertex in pts.indices) {
                    val old = pts[draggingVertex]
                    pts[draggingVertex] = old.copy(lat = geo.lat, lng = geo.lng)
                    state = state.copy(track = state.track.copy(points = pts), dirty = true)
                    redraw()
                }
            }
        }

        target.setOnMouseReleased {
            draggingVertex = -1
            panning = false
        }

        target.addEventFilter(ScrollEvent.SCROLL) { e ->
            // 有地图时让地图自己处理缩放，避免两层都缩放
            if (amapBridge == null) {
                val factor = if (e.deltaY > 0) 0.25 else -0.25
                state = state.copy(
                    viewport = state.viewport.zoomAt(factor, e.x, e.y, canvas.width, canvas.height),
                )
                redraw()
            }
            e.consume()
        }

        target.setOnMouseMoved { e ->
            val geo = state.viewport.fromScreen(e.x, e.y, canvas.width, canvas.height)
            statsLabel.text = "%.6f, %.6f".format(geo.lat, geo.lng)
        }
    }

    // ---------- 地图回调 ----------

    /** 地图点击：把 GCJ-02 坐标加进轨迹。 */
    private fun onMapClick(lat: Double, lng: Double) {
        if (state.mode != EditMode.DRAW) return
        val pts = state.track.points.toMutableList()
        pts.add(com.ghostrun.core.route.TrackPoint(lat, lng, 0.0))
        state = state.copy(
            track = state.track.copy(points = pts),
            selectedPointIndex = pts.size - 1,
            dirty = true,
        )
        setStatus("已添加第 ${pts.size} 个点")
        redraw()
        pushTrackToMap()
    }

    /** 地图视图变化：同步到 Canvas 的视口。 */
    private fun onMapViewChanged(lat: Double, lng: Double, zoom: Double) {
        state = state.copy(viewport = state.viewport.copy(centerLat = lat, centerLng = lng, zoom = zoom))
        redraw()
    }

    /** 地图就绪：把当前轨迹推过去。 */
    private fun onMapReady() {
        setStatus("地图就绪")
        pushTrackToMap()
    }

    /** 把轨迹推给地图层画线。 */
    private fun pushTrackToMap() {
        amapBridge?.pushTrack(state.track)
    }

    /** 把视图推给地图层。 */
    private fun pushViewToMap() {
        val vp = state.viewport
        amapBridge?.setView(vp.centerLat, vp.centerLng, vp.zoom)
    }

    // ---------- 编辑操作 ----------

    private fun addPointAt(x: Double, y: Double, w: Double, h: Double) {
        val geo = state.viewport.fromScreen(x, y, w, h)
        val pts = state.track.points.toMutableList()
        pts.add(
            com.ghostrun.core.route.TrackPoint(geo.lat, geo.lng, 0.0),
        )
        state = state.copy(
            track = state.track.copy(points = pts),
            selectedPointIndex = pts.size - 1,
            dirty = true,
        )
        setStatus("已添加第 ${pts.size} 个点")
    }

    private fun erasePointAt(x: Double, y: Double, w: Double, h: Double) {
        val idx = TrackPainter.hitTestVertex(state, x, y, w, h)
        if (idx < 0) {
            setStatus("没有点可以删除")
            return
        }
        val pts = state.track.points.toMutableList()
        pts.removeAt(idx)
        state = state.copy(
            track = state.track.copy(points = pts),
            selectedPointIndex = -1,
            dirty = true,
        )
        setStatus("已删除第 ${idx + 1} 个点")
    }

    private fun newTrack() {
        state = EditorState(
            track = Track(
                id = Track.defaultId(),
                name = "未命名路线",
                points = emptyList(),
                loop = true,
                createdAt = System.currentTimeMillis(),
            ),
            viewport = state.viewport,
        )
        setStatus("已新建空白路线")
        redraw()
    }

    private fun loadDemoTrack() {
        // core 的闭环生成器输出 WGS-84，编辑器显示要用 GCJ-02
        val center = com.ghostrun.core.geo.CoordTransform.wgs84ToGcj02(state.viewport.center())
        val demo = Track.loopAround(
            name = "示例跑道",
            center = center,
            radiusMeters = 200.0,
        )
        state = state.copy(track = demo, dirty = false, filePath = null)
        fitToTrack()
        pushTrackToMap()
        setStatus("已载入示例路线")
    }

    private fun fitToTrack() {
        if (state.track.points.isEmpty()) {
            setStatus("没有路线可以适应窗口")
            return
        }
        state = state.copy(
            viewport = state.viewport.fitTo(state.track, canvas.width, canvas.height),
        )
        setStatus("已适应窗口")
        redraw()
    }

    // ---------- 文件 ----------

    private fun openTrack() {
        val chooser = FileChooser()
        chooser.title = "打开路线"
        chooser.extensionFilters.add(
            FileChooser.ExtensionFilter("路线文件 (*.json)", "*.json"),
        )
        chooser.extensionFilters.add(FileChooser.ExtensionFilter("所有文件", "*.*"))
        val file = chooser.showOpenDialog(stage) ?: return
        try {
            val loaded = TrackJsonCodec.decodeFile(file)
            // 文件里存的是 WGS-84，编辑器（高德地图）显示要用 GCJ-02
            val displayPoints = loaded.points.map { p ->
                val gcj = com.ghostrun.core.geo.CoordTransform.wgs84ToGcj02(
                    com.ghostrun.core.geo.GeoPoint(p.lat, p.lng, p.alt),
                )
                com.ghostrun.core.route.TrackPoint(gcj.lat, gcj.lng, gcj.alt)
            }
            val track = loaded.copy(points = displayPoints)
            state = state.copy(
                track = track,
                filePath = file.absolutePath,
                dirty = false,
                selectedPointIndex = -1,
            )
            fitToTrack()
            pushTrackToMap()
            setStatus("已打开 ${file.name}（${track.points.size} 个点）")
        } catch (ex: Exception) {
            setStatus("打开失败：${ex.message}")
        }
    }

    private fun saveTrack() {
        val path = state.filePath
        if (path == null) {
            saveTrackAs()
            return
        }
        writeTo(java.io.File(path))
    }

    private fun saveTrackAs() {
        val chooser = FileChooser()
        chooser.title = "保存路线"
        chooser.initialFileName = state.track.name.ifBlank { "route" } + ".json"
        chooser.extensionFilters.add(
            FileChooser.ExtensionFilter("路线文件 (*.json)", "*.json"),
        )
        val file = chooser.showSaveDialog(stage) ?: return
        state = state.copy(filePath = file.absolutePath)
        writeTo(file)
    }

    private fun writeTo(file: java.io.File) {
        try {
            // 保存前做两件事：
            // 1. 剔除非法坐标，避免把录制 bug 写进文件
            // 2. GCJ-02 → WGS-84：地图上编辑的是高德坐标，
            //    但注入系统定位必须用 WGS-84，否则位置会偏几百米
            val sanitized = state.track.points.filter {
                TrackJsonCodec.isValidCoordinate(it.lat, it.lng)
            }
            if (sanitized.size != state.track.points.size) {
                setStatus("已剔除 ${state.track.points.size - sanitized.size} 个非法坐标点")
            }

            val converted = sanitized.map { p ->
                val wgs = com.ghostrun.core.geo.CoordTransform.gcj02ToWgs84(
                    com.ghostrun.core.geo.GeoPoint(p.lat, p.lng, p.alt),
                )
                com.ghostrun.core.route.TrackPoint(wgs.lat, wgs.lng, wgs.alt)
            }

            val toSave = state.track.copy(points = converted)
            TrackJsonCodec.encodeToFile(toSave, file)

            // 编辑器内部继续用 GCJ-02（地图坐标），只是存盘时转了一次
            state = state.copy(dirty = false)
            setStatus("已保存到 ${file.name}（${converted.size} 点，坐标已转 WGS-84）")
        } catch (ex: Exception) {
            setStatus("保存失败：${ex.message}")
        }
    }

    // ---------- 工具 ----------

    private fun setStatus(msg: String) {
        state = state.copy(statusMessage = msg)
        statusLabel.text = msg
    }

    private fun redraw() {
        TrackPainter.paint(canvas, state)
    }

    companion object {
        @JvmStatic
        fun main(args: Array<String>) {
            launch(EditorApp::class.java, *args)
        }
    }
}

fun main(args: Array<String>) {
    Application.launch(EditorApp::class.java, *args)
}
