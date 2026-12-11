package com.ghostrun.editor

import com.ghostrun.editor.map.AmapWebConfig

/**
 * 诊断入口：只打印配置读取结果，不启动 GUI。
 * 用法：gradle :editor:diagConfig
 */
fun main() {
    val cfg = AmapWebConfig.fromLocalProperties(java.io.File("."))
    println("=== AMap Web Config ===")
    println("isComplete = ${cfg.isComplete()}")
    println("key        = ${if (cfg.key.isEmpty()) "(empty)" else "***${cfg.key.takeLast(4)} (len=${cfg.key.length})"}")
    println("security   = ${if (cfg.securityJsCode.isEmpty()) "(empty)" else "len=${cfg.securityJsCode.length}"}")
    println("cwd        = ${java.io.File(".").absolutePath}")

    // 顺便看看 local.properties 有哪些键。
    //
    // 只打印键名与长度，绝不打印值：local.properties 里可能有 KEYSTORE_PASSWORD，
    // 旧实现对超过 10 个字符的值打印前 6 位、对更短的值**整个打印出来**，
    // 短口令会原样落到控制台 / 诊断日志里。
    val f = java.io.File("local.properties")
    println("=== local.properties exists=${f.exists()} path=${f.absolutePath} ===")
    if (f.exists()) {
        f.readLines(Charsets.ISO_8859_1).forEach { line ->
            val t = line.trim()
            if (t.startsWith("#") || t.isEmpty()) return@forEach
            val eq = t.indexOf('=')
            if (eq > 0) {
                val k = t.substring(0, eq).trim()
                val v = t.substring(eq + 1).trim()
                println("  $k = (len=${v.length})")
            }
        }
    }
}
