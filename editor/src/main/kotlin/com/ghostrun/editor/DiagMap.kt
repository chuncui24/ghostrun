package com.ghostrun.editor

import com.ghostrun.editor.map.AmapBridge
import com.ghostrun.editor.map.AmapWebConfig
import javafx.application.Application
import javafx.application.Platform
import javafx.scene.Scene
import javafx.scene.layout.StackPane
import javafx.stage.Stage

/**
 * 地图加载诊断：只加载高德页面，打印所有状态，不启动完整编辑器。
 * 用法：gradle :editor:diagMap
 */
class DiagMapApp : Application() {
    override fun start(stage: Stage) {
        val cfg = AmapWebConfig.fromLocalProperties(java.io.File("."))
        println("[diag] config complete=${cfg.isComplete()} keyLen=${cfg.key.length} secLen=${cfg.securityJsCode.length}")

        val bridge = AmapBridge(
            config = cfg,
            onMapClick = { lat, lng -> println("[diag] click lat=$lat lng=$lng") },
            onViewChanged = { lat, lng, z -> println("[diag] view lat=$lat lng=$lng z=$z") },
            onMapReady = { println("[diag] MAP READY") },
        )

        val view = bridge.createWebView(900.0, 600.0)
        val root = StackPane(view)
        stage.scene = Scene(root, 900.0, 600.0)
        stage.title = "GhostRun 地图诊断"
        stage.show()

        // 25 秒后自动关闭并打印最终状态
        javafx.animation.PauseTransition(javafx.util.Duration.seconds(25.0)).apply {
            setOnFinished {
                println("[diag] --- 25s elapsed, final probe ---")
                try {
                    val eng = view.engine
                    fun q(expr: String): String = try {
                        eng.executeScript(expr)?.toString() ?: "null"
                    } catch (t: Throwable) {
                        "ERR:${t.message}"
                    }
                    println("[diag] location          = ${eng.location}")
                    println("[diag] state             = ${eng.loadWorker.state}")
                    val err = eng.loadWorker.exception
                    if (err != null) println("[diag] exception         = ${err.message}")
                    println("[diag] typeof AMap       = ${q("typeof AMap")}")
                    println("[diag] typeof AMapLoader = ${q("typeof window.AMapLoader")}")
                    println("[diag] globals           = ${q("Object.keys(window).filter(function(k){return /amap|AMap/i.test(k)}).join(',')")}")
                    println("[diag] page log          = <<${q("(document.getElementById('log')||{textContent:''}).textContent")}>>")
                    println("[diag] page err          = <<${q("(document.getElementById('err')||{textContent:''}).textContent")}>>")
                    println("[diag] hud               = <<${q("(document.getElementById('hud')||{textContent:''}).textContent")}>>")
                } catch (t:Throwable) {
                    println("[diag] final probe failed: ${t.message}")
                }
                Platform.exit()
            }
        }.play()
    }
}

fun main() {
    Application.launch(DiagMapApp::class.java)
}
