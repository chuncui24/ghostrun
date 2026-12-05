package com.ghostrun.editor.map

/**
 * 编辑器底图页面。
 *
 * 用 JavaFX WebView 加载高德 JS API。Kotlin 和 JS 之间通过
 * window.ghostrun 桥接对象通信：
 *
 * - JS → Kotlin：window.ghostrun.onMapClick(lat, lng)
 * - Kotlin → JS：window.ghostrunApi.setTrack(json)
 * - Kotlin → JS：window.ghostrunApi.setView(lat, lng, zoom)
 *
 * 页面自身是纯静态 HTML，Key 和安全密钥由 Kotlin 在运行时注入。
 */
object MapPageHtml {

    /**
     * 生成完整 HTML。
     *
     * @param key 高德 Web Key
     * @param securityJsCode 高德安全密钥
     * @param bridgeName 注入到 window 上的 Kotlin 桥接对象名
     */
    fun render(key: String, securityJsCode: String, bridgeName: String = "ghostrun"): String {
        // 诊断：把 key 长度打出来，方便确认注入成功（不打印完整值）
        val keyTail = if (key.length > 8) key.takeLast(4) else "??"
        val secLen = securityJsCode.length
        println("[MapPage] key=***$keyTail (len=${key.length}), securityCode len=$secLen")

        // Key 和安全码直接拼进 HTML。它们只存在于运行时内存里，
        // 不写入磁盘，也不会进版本库。
        return """
<!DOCTYPE html>
<html lang="zh-CN">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>GhostRun 地图</title>
<style>
  html, body, #map { margin: 0; padding: 0; width: 100%; height: 100%; background: #eceff1; }
  #hud {
    position: fixed; top: 10px; left: 10px; z-index: 999;
    background: rgba(0,0,0,.6); color: #fff;
    padding: 6px 12px; border-radius: 6px;
    font: 13px/1.5 "Segoe UI","Microsoft YaHei",sans-serif;
    pointer-events: none;
  }
  #hud b { color: #64b5f6; }
  #err {
    position: fixed; inset: 0; display: none;
    align-items: center; justify-content: center;
    background: #fff5f5; color: #c62828;
    font: 15px/1.8 "Segoe UI","Microsoft YaHei",sans-serif;
    text-align: center; padding: 24px; z-index: 1000;
  }
  #log {
    position: fixed; bottom: 10px; left: 10px; right: 10px; z-index: 998;
    background: rgba(0,0,0,.75); color: #a5d6a7;
    padding: 6px 10px; border-radius: 6px;
    font: 11px/1.6 Consolas,monospace;
    max-height: 140px; overflow-y: auto;
    white-space: pre-wrap; word-break: break-all;
    display: none;
  }
</style>
</head>
<body>
<div id="map"></div>
<div id="hud">正在加载地图…</div>
<div id="err"></div>
<div id="log"></div>

<script>
// 诊断日志：同时写到页面元素和 console（JavaFX 的 setOnAlert 能收到 console.log）
window.__log = function (m) {
  var el = document.getElementById('log');
  if (el) {
    el.style.display = 'block';
    el.textContent += m + "\n";
    el.scrollTop = el.scrollHeight;
  }
  try { console.log("[GhostRun] " + m); } catch (e) {}
};
window.__log("[init] page loaded, key=***$keyTail secLen=$secLen");
</script>

<script>
// 安全密钥必须在加载 loader.js 之前设置，否则鉴权失败
window._AMapSecurityConfig = {
  securityJsCode: '${securityJsCode.replace("'", "\\'")}'
};
window.__log("[init] security config set");
</script>

<script>
// 记录 loader.js 加载结果
window.__amapLoadState = 'pending';
window.__amapLoadError = null;
</script>

<script src="https://webapi.amap.com/loader.js"
        onload="window.__amapLoadState='loaded'; window.__log('[loader] loaded');"
        onerror="window.__amapLoadState='failed'; window.__amapLoadError='script error'; window.__log('[loader] FAILED');"></script>

<script>
(function () {
  var HUD = document.getElementById('hud');
  var ERR = document.getElementById('err');
  var map = null;
  var trackLine = null;
  var trackPoints = [];
  var markerStart = null;
  var markerEnd = null;

  function hud(html) { HUD.innerHTML = html; }
  function fail(msg) {
    ERR.style.display = 'flex';
    ERR.textContent = msg;
    HUD.style.display = 'none';
    window.__log("[fail] " + msg);
  }

  // ---- Kotlin 桥接 ----
  function bridge() {
    return window['$bridgeName'] || null;
  }

  window.ghostrunApi = {
    setTrack: function (json) {
      try {
        var data = typeof json === 'string' ? JSON.parse(json) : json;
        drawTrack(data);
      } catch (e) { hud('轨迹解析失败: ' + e.message); }
    },
    setView: function (lat, lng, zoom) {
      if (!map) return;
      map.setZoomAndCenter(zoom || map.getZoom(), [lng, lat], false);
    },
    setMode: function (mode) {
      document.body.style.cursor = (mode === 'pan') ? 'grab' : 'crosshair';
    },
    clearTrack: function () {
      trackPoints = [];
      if (trackLine) { map.remove(trackLine); trackLine = null; }
      if (markerStart) { map.remove(markerStart); markerStart = null; }
      if (markerEnd) { map.remove(markerEnd); markerEnd = null; }
    },
    getView: function () {
      if (!map) return null;
      var c = map.getCenter();
      return JSON.stringify({ lat: c.getLat(), lng: c.getLng(), zoom: map.getZoom() });
    }
  };

  function drawTrack(data) {
    if (!map) { window.__log("[draw] map not ready yet"); return; }
    window.ghostrunApi.clearTrack();
    var pts = (data && data.points) || [];
    if (pts.length === 0) { window.__log("[draw] empty track"); return; }

    trackPoints = pts.map(function (p) { return [p.lng, p.lat]; });

    trackLine = new AMap.Polyline({
      map: map,
      path: trackPoints,
      strokeColor: '#3888ff',
      strokeWeight: 5,
      strokeOpacity: 0.9,
      lineJoin: 'round',
      showDir: true
    });

    markerStart = new AMap.Marker({
      map: map, position: trackPoints[0],
      label: { content: '<div style="background:#2ecc71;color:#fff;padding:1px 6px;border-radius:3px;font-size:12px">起</div>', direction: 'top' }
    });
    markerEnd = new AMap.Marker({
      map: map, position: trackPoints[trackPoints.length - 1],
      label: { content: '<div style="background:#e74c3c;color:#fff;padding:1px 6px;border-radius:3px;font-size:12px">终</div>', direction: 'top' }
    });

    map.setFitView(null, false, [60, 60, 60, 60]);
    hud('轨迹 <b>' + pts.length + '</b> 点');
    window.__log("[draw] " + pts.length + " points");
  }

  // ---- 初始化 ----
  // 高德 v2.0 的 loader.js 只导出 AMapLoader，必须显式调 load() 才会创建 AMap。
  function init() {
    window.__log("[init] AMapLoader=" + (typeof window.AMapLoader) + " AMap=" + (typeof AMap));

    if (typeof window.AMapLoader === 'undefined') {
      fail('高德 loader.js 未加载。检查网络，或确认 AMAP_WEB_KEY / AMAP_WEB_SECURITY_CODE 已配置。');
      return;
    }

    window.AMapLoader.load({
      key: '$key',              // 申请的Web端(JS API)Key
      version: '2.0',
      plugins: ['AMap.Scale', 'AMap.ToolBar', 'AMap.ControlBar']
    }).then(function (AMap) {
      window.__log("[init] AMapLoader.load resolved, AMap=" + (typeof AMap));
      createMap(AMap);
    }).catch(function (e) {
      window.__log("[init] AMapLoader.load FAILED: " + (e && e.message ? e.message : e));
      fail('地图初始化失败：' + (e && e.message ? e.message : e));
    });
  }

  function createMap(AMap) {
    try {
      map = new AMap.Map('map', {
        zoom: 16,
        viewMode: '2D',
        center: [116.397428, 39.90923],
        resizeEnable: true
      });
      window.__log("[map] Map constructed");
    } catch (e) {
      window.__log("[map] construct FAILED: " + e.message);
      fail('地图构造失败：' + e.message);
      return;
    }

    map.on('click', function (e) {
      var b = bridge();
      if (b && b.onMapClick) b.onMapClick(e.lnglat.getLat(), e.lnglat.getLng());
    });

    map.on('complete', function () {
      hud('地图就绪 · 点击添加点，滚轮缩放，右键拖动平移');
      window.__log("[map] complete");
      var b = bridge();
      if (b && b.onMapReady) b.onMapReady();
    });

    map.on('error', function (e) {
      window.__log("[map] error: " + (e && e.error ? JSON.stringify(e.error) : 'unknown'));
    });

    map.on('moveend', function () {
      var b = bridge();
      if (b && b.onViewChanged) {
        var c = map.getCenter();
        b.onViewChanged(c.getLat(), c.getLng(), map.getZoom());
      }
    });
  }

  // 轮询等 AMapLoader 出现（loader.js 是异步加载的）
  var tries = 0;
  var timer = setInterval(function () {
    tries++;
    if (typeof window.AMapLoader !== 'undefined') {
      clearInterval(timer);
      init();
    } else if (tries > 80) {   // 20 秒超时
      clearInterval(timer);
      var st = window.__amapLoadState;
      var extra = st === 'failed' ? '（loader.js 加载失败）'
                : st === 'pending' ? '（loader.js 还没加载完）' : '';
      fail('地图脚本加载超时' + extra + '。检查网络，或确认 Key 配置正确。');
    }
  }, 250);
})();
</script>
</body>
</html>
        """.trimIndent()
    }
}
