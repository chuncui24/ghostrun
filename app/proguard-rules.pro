# GhostRun R8 / ProGuard 保活规则
#
# R8 只在 release 开启（app/build.gradle.kts → buildTypes.release）。
# 这里的规则只保活「被反射 / 被框架按名字加载 / 依赖字段名或构造函数」的入口，
# 其余类交给 R8 摇树，避免把 Compose / Miuix / 高德的整个 dex 都留在包里。

# ---------------------------------------------------------------------------
# 通用反射元信息
# ---------------------------------------------------------------------------
-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod
-keepattributes SourceFile, LineNumberTable
-keepattributes RuntimeVisibleAnnotations, RuntimeInvisibleAnnotations

# 保留被反射调用的枚举方法：SettingsStore / Service 用 valueOf(name) 读 SharedPreferences。
-keepclassmembers enum * {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# 保留 native 方法名：高德 SDK / androidx.graphics.path 靠 JNI 符号匹配。
-keepclasseswithmembernames class * {
    native <methods>;
}

# WebView JS Bridge（编辑器 WebView 若引入 JS 接口，方法名不能被混淆）。
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}

# ---------------------------------------------------------------------------
# LSPosed / libxposed modern API 102
# ---------------------------------------------------------------------------
# 框架按 assets/xposed_init 与 META-INF/xposed/java_init.list 里的字符串实例化入口类。
-keep class com.ghostrun.app.xposed.GhostRunModule { *; }
-keep class com.ghostrun.app.xposed.** { *; }
-keep class io.github.libxposed.** { *; }
-keep interface io.github.libxposed.** { *; }

# Hooker 多为匿名内部类， implements 关系必须保留，否则 intercept() 反射分发失败。
-keep class * implements io.github.libxposed.api.XposedInterface$Hooker { *; }
-keep class * extends io.github.libxposed.api.XposedModule { *; }

# ---------------------------------------------------------------------------
# 高德 SDK（按类名反射 + JNI 回调 + assets 资源索引）
# ---------------------------------------------------------------------------
-keep class com.amap.api.** { *; }
-keep class com.autonavi.** { *; }
-keep class com.loc.** { *; }
-keep class com.aps.** { *; }

# ---------------------------------------------------------------------------
# 本项目：JSON 编解码 / 序列化 / 跨进程状态协议
# ---------------------------------------------------------------------------
# TrackJsonCodec 手写 JSON，依赖 data class 的字段名与全参构造函数。
-keep class com.ghostrun.core.io.** { *; }
-keep class com.ghostrun.core.route.** { *; }
-keep class com.ghostrun.core.sim.** { *; }
-keep class com.ghostrun.core.geo.** { *; }
-keep class com.ghostrun.app.data.** { *; }

# StepProvider 通过 ContentProvider.call(methodName, ...) 暴露跨进程状态。
-keep class com.ghostrun.app.provider.StepProvider { *; }

# Android 组件由系统按 Manifest 类名实例化（aapt 已 keep，这里显式兜底）。
-keep class com.ghostrun.app.GhostRunApp { *; }
-keep class com.ghostrun.app.MainActivity { *; }
-keep class com.ghostrun.app.service.** { *; }

# ---------------------------------------------------------------------------
# 高德合包可选依赖：这两个类不在 3dmap-location-search 里，运行时走降级路径。
# R8 生成的建议见 app/build/outputs/mapping/release/missing_rules.txt。
# 只精确豁免这两个类，不要扩大到整个 com.amap.** / net.jafama.**。
# ---------------------------------------------------------------------------
-dontwarn com.amap.ams.gnss.GnssSoftLocator
-dontwarn net.jafama.FastMath
