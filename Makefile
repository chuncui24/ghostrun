# GhostRun —— 跨平台 Makefile（主要给 Linux / macOS 用；Windows 请用 build.cmd）
#
# 为什么有它：CI 不再生产 Linux 桌面编辑器包（省 CI 配额），Linux 用户靠本文件本地编译/打包。
# 这里只是把 build.cmd 的常用动作翻译成 make 目标，底层仍调 ./gradlew，不引入任何新依赖。
#
# 用法：
#   make                 # 打印帮助
#   make check           # 等价 build.cmd：编译 + core/editor 全部单测
#   make apk             # Debug APK（两个 ABI）
#   make apk-v8a         # Debug APK，arm64-v8a
#   make release-v8a     # Release APK，arm64-v8a（R8 + 资源裁剪）
#   make editor-linux    # 打 Linux 桌面编辑器 app-image（只能在 Linux 上跑）
#   make editor-win      # 打 Windows 桌面 app-image（只能在 Windows + JDK 上用；有 WiX 才能出安装包）
#   make editor          # 本地起编辑器网页（浏览器访问 127.0.0.1:8788）
#   make clean           # 清理构建产物
#
# 前置：JDK 21。JAVA_HOME 未设时本 Makefile 会报错并提示你设置。
#       Linux 上 gradle.properties 钉死了维护者的 Windows JDK 路径，所以必须用 -D 覆盖，本文件已处理。
# 注意：非 ASCII 路径下 jpackage 会报「目标目录不可写」，用 JPACKAGE_DEST 指向 ASCII 目录。

SHELL := /bin/sh
GRADLE := ./gradlew
GRADLE_FLAGS := --console=plain

# 构建时间戳（对齐 build.cmd，供 app/build.gradle.kts 使用；缺失不影响编译）
BUILD_STAMP := $(shell date '+%Y%m%d-%H%M' 2>/dev/null)
BUILD_TIME  := $(shell date '+%Y-%m-%d %H:%M:%S' 2>/dev/null)
STAMP_ARGS  := -Pghostrun.buildStamp=$(BUILD_STAMP) -Pghostrun.buildTime='$(BUILD_TIME)'

# jpackage 输出目录覆盖（非 ASCII 路径下用 make ... JPACKAGE_DEST=/tmp/foo）
ifdef JPACKAGE_DEST
JPACKAGE_ARGS := -Dghostrun.jpackage.dest=$(JPACKAGE_DEST)
endif

.DEFAULT_GOAL := help
.PHONY: help check core-test editor-test apk apk-v8a apk-v7a release release-v8a editor editor-win editor-linux clean

# 统一调用宏：先校验 JAVA_HOME（独立一行，失败即退出），再 echo 说明，再调 gradlew。
define run
	@if [ -z "$(JAVA_HOME)" ]; then echo "ERROR: JAVA_HOME 未设置。请先 export JAVA_HOME=<你的 JDK 21>"; exit 1; fi
	@echo ">>> $(1)"
	$(GRADLE) $(2) $(GRADLE_FLAGS) $(STAMP_ARGS) -Dorg.gradle.java.home="$(JAVA_HOME)" $(3)
endef

help:
	@echo "GhostRun Makefile（Linux / macOS；Windows 用 build.cmd）"
	@echo ""
	@echo "  make check         编译 + core/editor 全部单测（等价 build.cmd）"
	@echo "  make core-test     只跑 core 单测"
	@echo "  make editor-test   只跑 editor 单测"
	@echo "  make apk           Debug APK（两个 ABI）"
	@echo "  make apk-v8a       Debug APK，arm64-v8a"
	@echo "  make apk-v7a       Debug APK，armeabi-v7a"
	@echo "  make release       Release APK（两个 ABI，R8 + 资源裁剪）"
	@echo "  make release-v8a   Release APK，arm64-v8a"
	@echo "  make editor        本地起编辑器网页（127.0.0.1:8788）"
	@echo "  make editor-win    打 Windows 桌面 app-image（仅 Windows）"
	@echo "  make editor-linux  打 Linux 桌面 app-image（仅 Linux）"
	@echo "  make clean         清理构建产物"
	@echo ""
	@echo "前置：export JAVA_HOME=<JDK 21>"

check:
	$(call run,编译 + 全部单测,check,)

core-test:
	$(call run,core 单测,:core:manualTest,)

editor-test:
	$(call run,editor 单测,:editor:manualTest,)

apk:
	$(call run,构建 Debug APK（两个 ABI）,:app:assembleDebug,)

apk-v8a:
	$(call run,构建 Debug APK（arm64-v8a）,:app:assembleDebug,-Pghostrun.abi=arm64-v8a)

apk-v7a:
	$(call run,构建 Debug APK（armeabi-v7a）,:app:assembleDebug,-Pghostrun.abi=armeabi-v7a)

release:
	$(call run,构建 Release APK（两个 ABI）,:app:assembleRelease,)

release-v8a:
	$(call run,构建 Release APK（arm64-v8a）,:app:assembleRelease,-Pghostrun.abi=arm64-v8a)

editor:
	$(call run,启动编辑器网页（127.0.0.1:8788）,:editor:runHttp,)

editor-win:
	$(call run,打 Windows 桌面 app-image,:editor:packageEditor,$(JPACKAGE_ARGS))

editor-linux:
	$(call run,打 Linux 桌面 app-image,:editor:packageEditorLinux,$(JPACKAGE_ARGS))

clean:
	@if [ -z "$(JAVA_HOME)" ]; then echo "ERROR: JAVA_HOME 未设置。请先 export JAVA_HOME=<你的 JDK 21>"; exit 1; fi
	@echo ">>> 清理构建产物"
	$(GRADLE) clean $(GRADLE_FLAGS) -Dorg.gradle.java.home="$(JAVA_HOME)"
