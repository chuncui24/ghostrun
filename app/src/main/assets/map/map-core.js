/*
 * GhostRun Android WebView map core.
 *
 * 只做渲染与交互，不拥有路线数据：
 *   Compose/Kotlin 持有 Track / 撤销栈 / 录制状态；
 *   JS 只接收 GCJ-02 显示坐标，绝不回写路线 JSON。
 *
 * 引擎抽象（免 Key 兜底地图）：
 *   命令集 / 桥协议 / 事件语义与底图引擎无关，全部留在本文件；
 *   底图相关调用全部收敛到 state.engine：
 *     - amapEngine    本文件内实现，配置了 Key + 安全密钥时使用，
 *                     逐条对应重构前的高德 JS API 调用；
 *     - leafletEngine ./map-leaflet.js，未配置 Key 时动态加载
 *                     （Leaflet + OSM / Esri 瓦片，免 Key）。
 *   坐标约定：core 与桥一律是 GCJ-02 的 [lat, lng]；Leaflet 引擎只在渲染层内部
 *   做 GCJ-02 ↔ WGS-84 转换（OSM/Esri 瓦片是 WGS-84），绝不回写路线数据。
 *
 * 桥接协议见 docs/amap-webview-migration-assessment.md 第 4.1 节。
 */
(function () {
  'use strict';

  // 标记样式是渲染层唯一真源：两个引擎共用同一份 HTML/CSS（见 android-map.html）。
  var MARKER_SPECS = {
    // size 必须与 .gr-badge 的 CSS 尺寸（20x20px）一致，否则居中偏移会错位。
    start: { html: '<div class="gr-badge gr-start">起</div>', size: 20, zIndex: 100 },
    end: { html: '<div class="gr-badge gr-end">终</div>', size: 20, zIndex: 100 },
    waypoint: { html: '<div class="gr-waypoint"></div>', size: 6, zIndex: 80 },
    // 方向箭头只给「往哪走」用：压在路线上（zIndex 20）之上、起终点之下。
    // html 随朝向动态生成，见 arrowHtml；size 与 .gr-arrow 的 CSS 尺寸一致。
    arrow: { size: 16, zIndex: 40 },
    // size 必须与 .gr-current 的 CSS 尺寸（24x24px）一致，否则偏移算错、蓝点不居中。
    // zIndex 高于路线（20）与起终点（100）：蓝点压在 8px 宽的路线上也要看得见。
    current: { html: '<div class="gr-current"></div>', size: 24, zIndex: 200 },
    // 跑道参数化用的场地中心手柄：可拖拽，拖动结束回传 GCJ-02 坐标（见 markerdragend）。
    center: {
      html: '<div class="gr-center-handle"></div>',
      size: 28,
      zIndex: 300,
      draggable: true
    }
  };

  var state = {
    engine: null,
    engineId: null,
    ready: false,
    initStarted: false,
    queue: [],
    track: { id: null, points: [], loop: true },
    // 当前位置蓝点的坐标真源（GCJ-02 [lat, lng]）。与 overlays.current 分开存：
    // 路线重绘会重建叠加物，蓝点要能按这里记下的坐标随时补画（见 ensureCurrentMarker）。
    currentPoint: null,
    overlays: {
      line: null,
      start: null,
      end: null,
      current: null,
      center: null,
      waypoints: [],
      arrows: []
    },
    satellite: false,
    clickEnabled: false,
    programmaticCamera: false,
    programmaticTimer: null,
    // 最近一次程序化相机目标（GCJ-02 中心 + 缩放，缩放为 null 表示只平移）。
    lastCameraTarget: null,
    // 本轮移动是否由程序触发（movestart / zoomstart 时判定，moveend / zoomend 时使用）。
    lastMoveProgrammatic: false,
    lastZoomProgrammatic: false,
    resizeTimer: null,
    settleTimer: null
  };

  // 自由手绘：按下 → 拖动采样（约 4m 一个点）→ 抬手一次性回传整条笔画。
  // 只在地图端采样与画临时线，路线数据仍由 Kotlin 持有。
  var freehand = {
    active: false,
    drawing: false,
    points: [],
    line: null,
    savedClick: false
  };

  // HyperOS 4 + WebView 160 上，html/body 的 100% / 100vh 会算成 0，
  // 地图容器高度也变成 0，高德会正常 complete 但整块不可见。
  // 这里直接用 innerHeight/innerWidth 写像素高度，并把容器固定到视口。
  function fitViewport() {
    var h = Number(window.innerHeight) || 0;
    var w = Number(window.innerWidth) || 0;
    if (h > 0) {
      document.documentElement.style.height = h + 'px';
      document.body.style.height = h + 'px';
    }
    var mapEl = document.getElementById('map');
    if (mapEl && h > 0 && w > 0) {
      mapEl.style.position = 'fixed';
      mapEl.style.width = w + 'px';
      mapEl.style.height = h + 'px';
    }
  }

  fitViewport();

  function bridgeCall(name) {
    try {
      var bridge = window.GhostRunBridge;
      if (!bridge || typeof bridge[name] !== 'function') return;
      var args = Array.prototype.slice.call(arguments, 1);
      bridge[name].apply(bridge, args);
    } catch (e) {
      // 桥不可用时不让地图脚本崩掉；Kotlin 侧会看到超时/错误。
      console.warn('GhostRun bridge call failed:', name, e);
    }
  }

  function showError(code, message) {
    var el = document.getElementById('error');
    if (el) {
      el.style.display = 'flex';
      el.textContent = message || ('地图加载失败（' + code + '）');
    }
    bridgeCall('onError', String(code || 'UNKNOWN'), String(message || ''));
  }

  function codedError(code, message) {
    var err = new Error(message);
    err.code = code;
    return err;
  }

  function errorText(err, fallback) {
    if (err && err.message) return String(err.message);
    return fallback;
  }

  /**
   * 高德 Key 错误码 → 可操作的中文指引。
   *
   * 这些码来自 JS API 的真实回包（validateKey 用一次地理编码请求探测）；
   * 不把原始英文码直接甩给用户，否则没人知道该去控制台改哪一项。
   */
  function keyErrorText(code) {
    var c = String(code || '').toUpperCase();
    if (c.indexOf('INVALID_USER_SCODE') >= 0 || c.indexOf('SCODE') >= 0) {
      return '安全密钥（securityJsCode）不正确或与 Key 不匹配：请到高德控制台复制同一个应用的「安全密钥」。';
    }
    if (c.indexOf('PLAT_NOMATCH') >= 0) {
      return 'Key 平台类型不匹配：这里需要「Web 端（JS API）」的 Key，不是 Web 服务/Android 平台的 Key。';
    }
    if (c.indexOf('INVALID_USER_DOMAIN') >= 0 || c.indexOf('USER_DOMAIN') >= 0) {
      return '域名白名单未包含当前页面来源：Key 若是「域名白名单」模式，请把 localhost / 127.0.0.1 或 App 内来源加入白名单。';
    }
    if (c.indexOf('DAILY_QUERY_OVER_LIMIT') >= 0 || c.indexOf('OVER_LIMIT') >= 0) {
      return '今日配额已用尽：请明天再试，或在高德控制台提升配额 / 更换 Key。';
    }
    if (c.indexOf('INVALID_USER_KEY') >= 0 || c.indexOf('USER_KEY') >= 0) {
      return 'Key 不存在或已删除：请到高德控制台确认 Key 是否仍然有效、是否复制完整。';
    }
    if (c.indexOf('SERVICE_NOT_AVAILABLE') >= 0) {
      return '高德服务暂不可用：通常是网络或高德侧波动，请稍后重试。';
    }
    return 'Key 校验失败（' + c + '）：请检查 Key、安全密钥与平台类型。';
  }

  function normalizePoint(point) {
    if (!point || point.length < 2) return null;
    var lat = Number(point[0]);
    var lng = Number(point[1]);
    if (!isFinite(lat) || !isFinite(lng)) return null;
    if (lat < -90 || lat > 90 || lng < -180 || lng > 180) return null;
    return [lat, lng];
  }

  function toLngLat(point) {
    return [point[1], point[0]];
  }

  function samePoint(a, b) {
    return a && b && Math.abs(a[0] - b[0]) < 1e-9 && Math.abs(a[1] - b[1]) < 1e-9;
  }

  // ---------- 引擎无关的叠加物（坐标一律 GCJ-02 [lat, lng]） ----------

  function clearOverlay(overlay) {
    if (!overlay || !state.engine) return;
    try { state.engine.removeOverlay(overlay); } catch (e) { /* ignore */ }
  }

  function clearTrackOverlays() {
    // 不碰 state.overlays.current：当前位置蓝点由 updateCurrentPosition 独立管理，
    // 这里清掉会让重绘后定位点闪一下消失（模拟运行中表现为蓝点反复闪丢）。
    clearOverlay(state.overlays.line);
    clearOverlay(state.overlays.start);
    clearOverlay(state.overlays.end);
    state.overlays.waypoints.forEach(clearOverlay);
    state.overlays.arrows.forEach(clearOverlay);
    state.overlays.line = null;
    state.overlays.start = null;
    state.overlays.end = null;
    state.overlays.waypoints = [];
    state.overlays.arrows = [];
  }

  function linePoints() {
    var points = state.track.points;
    if (points.length < 2) return points.slice();
    // AMap.Polyline / Leaflet polyline 都不自动闭合：闭环要另补 [last, first] 一段。
    if (state.track.loop && !samePoint(points[0], points[points.length - 1])) {
      return points.concat([points[0]]);
    }
    return points.slice();
  }

  function createLine() {
    if (!state.engine || state.track.points.length < 2) return;
    state.overlays.line = state.engine.createLine(linePoints());
  }

  function updateLine() {
    if (!state.overlays.line) {
      createLine();
      return;
    }
    state.engine.setLinePath(state.overlays.line, linePoints());
  }

  function addStartMarker() {
    if (!state.engine || state.track.points.length === 0) return;
    state.overlays.start = state.engine.createMarker('start', state.track.points[0], MARKER_SPECS.start);
  }

  function removeEndMarker() {
    if (state.overlays.end) {
      clearOverlay(state.overlays.end);
      state.overlays.end = null;
    }
  }

  function updateEndMarker() {
    var points = state.track.points;
    if (state.track.loop || points.length < 2) {
      removeEndMarker();
      return;
    }
    var position = points[points.length - 1];
    if (!state.overlays.end) {
      // size 必须与 .gr-badge 的 CSS 尺寸（20x20px）一致：传 30 会让高德按 30x30
      // 的包围盒居中，实际 20px 的图标就整体偏到左上方 10px。
      state.overlays.end = state.engine.createMarker('end', position, MARKER_SPECS.end);
    } else {
      state.engine.setMarkerPosition(state.overlays.end, position);
    }
  }

  // ---------- 方向箭头 ----------

  /** 单段方位角（度，正北 = 0，顺时针为正），用于把箭头转到前进方向。 */
  function bearingDegrees(a, b) {
    var toRad = Math.PI / 180;
    var lat1 = a[0] * toRad;
    var lat2 = b[0] * toRad;
    var dLon = (b[1] - a[1]) * toRad;
    var y = Math.sin(dLon) * Math.cos(lat2);
    var x = Math.cos(lat1) * Math.sin(lat2) - Math.sin(lat1) * Math.cos(lat2) * Math.cos(dLon);
    return Math.atan2(y, x) / toRad;
  }

  /** 箭头 HTML：白色 V 形 + 深色描边，压在地图深色底与路线亮色上都看得清。 */
  function arrowHtml(bearing) {
    return '<div class="gr-arrow" style="transform: rotate(' + bearing.toFixed(1) + 'deg)">' +
      '<svg viewBox="0 0 16 16" width="16" height="16">' +
      '<path d="M4.4 11.4 L8 6.8 L11.6 11.4" fill="none" stroke="#16233d" ' +
      'stroke-width="4" stroke-linecap="round" stroke-linejoin="round"/>' +
      '<path d="M4.4 11.4 L8 6.8 L11.6 11.4" fill="none" stroke="#ffffff" ' +
      'stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round"/>' +
      '</svg></div>';
  }

  function clearArrows() {
    state.overlays.arrows.forEach(clearOverlay);
    state.overlays.arrows = [];
  }

  /**
   * 沿路线按里程等距重绘方向箭头。
   *
   * 采样走 linePoints()（含闭环补的那一段），间距按总长的 1/(n+1) 取，
   * 数量按每 140m 一个估算并夹在 5~10 个：镜头通常 fit 到整条路线，
   * 固定比例的数量才能让屏幕上的箭头疏密稳定，不会长路线糊成虚线、短路线只剩一个。
   * 箭头本身不参与命中，只是视觉提示（往哪走、走了几段）。
   */
  function rebuildDirectionArrows() {
    clearArrows();
    if (!state.engine) return;
    var path = linePoints();
    if (path.length < 2) return;
    var total = 0;
    var i;
    for (i = 1; i < path.length; i++) total += freehandDistanceMeters(path[i - 1], path[i]);
    if (!(total > 0)) return;

    var count = Math.max(5, Math.min(10, Math.round(total / 140)));
    var step = total / (count + 1);
    var target = step;
    var acc = 0;
    for (i = 1; i < path.length && state.overlays.arrows.length < count; i++) {
      var seg = freehandDistanceMeters(path[i - 1], path[i]);
      if (seg <= 0) continue;
      while (acc + seg >= target && state.overlays.arrows.length < count) {
        var t = (target - acc) / seg;
        var position = [
          path[i - 1][0] + (path[i][0] - path[i - 1][0]) * t,
          path[i - 1][1] + (path[i][1] - path[i - 1][1]) * t
        ];
        state.overlays.arrows.push(
          state.engine.createMarker('arrow', position, {
            html: arrowHtml(bearingDegrees(path[i - 1], path[i])),
            size: MARKER_SPECS.arrow.size,
            zIndex: MARKER_SPECS.arrow.zIndex
          })
        );
        target += step;
      }
      acc += seg;
    }
  }

  function clearWaypoints() {
    state.overlays.waypoints.forEach(clearOverlay);
    state.overlays.waypoints = [];
  }

  function addWaypoint(index) {
    var points = state.track.points;
    // 闭环时最后一个顶点也是途经点（起点≠终点时要标出来），否则闭环路线缺一个角。
    // 开环时最后一个顶点由终点 marker 负责，不重复标。
    var maxIndex = state.track.loop ? points.length - 1 : points.length - 2;
    if (!state.engine || index <= 0 || index > maxIndex) return;
    // 闭环且末点与首点重合（闭合段），跳过：否则和起点 marker 叠在一起。
    if (state.track.loop && index === points.length - 1 && samePoint(points[0], points[index])) {
      return;
    }
    state.overlays.waypoints.push(
      state.engine.createMarker('waypoint', points[index], MARKER_SPECS.waypoint)
    );
  }

  function rebuildWaypoints() {
    clearWaypoints();
    if (state.track.points.length <= 80) {
      var lastIntermediateIdx = state.track.loop
        ? state.track.points.length - 1
        : state.track.points.length - 2;
      for (var i = 1; i <= lastIntermediateIdx; i++) addWaypoint(i);
    }
  }

  function renderTrack() {
    if (!state.engine) return;
    clearTrackOverlays();
    var points = state.track.points;
    if (points.length > 0) {
      addStartMarker();
      if (points.length >= 2) {
        createLine();
        rebuildDirectionArrows();
      }
      rebuildWaypoints();
      updateEndMarker();
    }
    // 蓝点不属于路线叠加物，但必须跟着每次重绘补画一次：Kotlin 侧只在位置变化时
    // 才重发 position.update，位置没变时这里不补，蓝点就再也回不来（issue #134）。
    ensureCurrentMarker();
  }

  function appendTrackPoint(point, loop) {
    if (!state.engine) return;
    var p = normalizePoint(point);
    if (!p) return;
    state.track.loop = !!loop;
    state.track.points.push(p);

    if (state.track.points.length === 1) {
      addStartMarker();
      return;
    }

    updateLine();
    rebuildDirectionArrows();
    var points = state.track.points;
    if (points.length <= 80) {
      // 新点成为终点时，把原终点降级为途经点；闭环时新点本身是途经点。
      if (!state.track.loop) {
        var previous = points.length - 2;
        if (previous > 0) addWaypoint(previous);
      } else {
        addWaypoint(points.length - 1);
      }
    } else if (state.overlays.waypoints.length > 0) {
      clearWaypoints();
    }
    updateEndMarker();
  }

  /**
   * 显示 / 移动 / 清除「场地中心」手柄（跑道参数化用）。
   *
   * payload.point 为 null 时清除；坐标由 Kotlin 侧转成 GCJ-02 后传入。
   * 手柄由两个引擎以相同 spec 创建，拖动结束通过 markerdragend 回传 GCJ-02，
   * core 再转回 WGS-84 交给 Kotlin（与点击、搜索的坐标约定一致）。
   */
  function setCenterHandle(payload) {
    if (!state.engine) return;
    var point = payload && payload.point ? normalizePoint(payload.point) : null;
    if (!point) {
      clearOverlay(state.overlays.center);
      state.overlays.center = null;
      return;
    }
    if (!state.overlays.center) {
      state.overlays.center = state.engine.createMarker('center', point, MARKER_SPECS.center);
    } else {
      state.engine.setMarkerPosition(state.overlays.center, point);
    }
  }

  // ---------- 自由手绘 ----------

  /** 两点间距离（米，等距圆柱近似）：手绘 4m 抽稀与方向箭头等距采样共用。 */
  function freehandDistanceMeters(a, b) {
    var midLat = (a[0] + b[0]) / 2 * Math.PI / 180;
    var dy = (b[0] - a[0]) * 111320;
    var dx = (b[1] - a[1]) * 111320 * Math.cos(midLat);
    return Math.sqrt(dx * dx + dy * dy);
  }

  function clearFreehandLine() {
    if (freehand.line) {
      clearOverlay(freehand.line);
      freehand.line = null;
    }
  }

  /** 结束当前笔画：把整条点序列一次性交给 Kotlin，并清掉临时线。 */
  function finishFreehand() {
    var path = freehand.points.slice();
    freehand.points = [];
    freehand.drawing = false;
    clearFreehandLine();
    if (path.length >= 2) {
      bridgeCall('onFreehandPath', JSON.stringify(path));
    }
  }

  /**
   * 开 / 关手绘模式。
   *
   * 开启期间：暂停地图拖动、屏蔽点击加点（否则抬手会被当成一次点击）；
   * 关闭时延迟 120ms 再恢复点击，让最后一次抬手的 click 先走完。
   */
  function setFreehandMode(payload) {
    var enabled = !!(payload && payload.enabled);
    if (enabled === freehand.active) return;
    freehand.active = enabled;
    if (enabled) {
      freehand.savedClick = state.clickEnabled;
      state.clickEnabled = false;
      freehand.points = [];
      freehand.drawing = false;
      clearFreehandLine();
    } else {
      if (freehand.drawing) finishFreehand();
      window.setTimeout(function () {
        if (!freehand.active) state.clickEnabled = !!freehand.savedClick;
      }, 120);
    }
    if (state.engine) state.engine.setDraggingEnabled(!enabled);
  }

  /** 绑定一次指针事件：桌面用 mouse，移动端用 touch，坐标经引擎反算成 GCJ-02。 */
  function setupFreehandInput() {
    var el = document.getElementById('map');
    if (!el || el.__grFreehandBound) return;
    el.__grFreehandBound = true;

    function pointAt(clientX, clientY) {
      if (!state.engine) return null;
      var rect = el.getBoundingClientRect();
      return state.engine.containerPointToLatLng(clientX - rect.left, clientY - rect.top);
    }

    function begin(clientX, clientY) {
      if (!freehand.active) return;
      var p = pointAt(clientX, clientY);
      if (!p) return;
      freehand.drawing = true;
      freehand.points = [p];
      clearFreehandLine();
    }

    function extend(clientX, clientY) {
      if (!freehand.active || !freehand.drawing) return;
      var p = pointAt(clientX, clientY);
      if (!p) return;
      var last = freehand.points[freehand.points.length - 1];
      if (last && freehandDistanceMeters(last, p) < 4) return;
      freehand.points.push(p);
      if (!freehand.line) {
        freehand.line = state.engine.createLine(freehand.points.slice());
      } else {
        state.engine.setLinePath(freehand.line, freehand.points);
      }
    }

    el.addEventListener('mousedown', function (e) {
      if (!freehand.active) return;
      e.preventDefault();
      begin(e.clientX, e.clientY);
    });
    window.addEventListener('mousemove', function (e) {
      if (!freehand.active || !freehand.drawing) return;
      extend(e.clientX, e.clientY);
    });
    window.addEventListener('mouseup', function () {
      if (freehand.active && freehand.drawing) finishFreehand();
    });
    el.addEventListener('touchstart', function (e) {
      if (!freehand.active || !e.touches.length) return;
      e.preventDefault();
      begin(e.touches[0].clientX, e.touches[0].clientY);
    }, { passive: false });
    el.addEventListener('touchmove', function (e) {
      if (!freehand.active || !freehand.drawing || !e.touches.length) return;
      e.preventDefault();
      extend(e.touches[0].clientX, e.touches[0].clientY);
    }, { passive: false });
    el.addEventListener('touchend', function () {
      if (freehand.active && freehand.drawing) finishFreehand();
    });
    el.addEventListener('touchcancel', function () {
      if (freehand.active && freehand.drawing) finishFreehand();
    });
  }

  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', setupFreehandInput);
  } else {
    setupFreehandInput();
  }

  /** 按 state.currentPoint 补画 / 移动蓝点；没有坐标时什么都不做。 */
  function ensureCurrentMarker() {
    if (!state.engine || !state.currentPoint) return;
    if (!state.overlays.current) {
      state.overlays.current = state.engine.createMarker('current', state.currentPoint, MARKER_SPECS.current);
    } else {
      state.engine.setMarkerPosition(state.overlays.current, state.currentPoint);
    }
  }

  function updateCurrentPosition(point) {
    // 先记坐标再画：引擎还没就绪时也不能把这次位置丢掉，之后 renderTrack / 就绪重放都能补上。
    var p = normalizePoint(point);
    state.currentPoint = p;
    if (!state.engine) return;
    if (!p) {
      clearOverlay(state.overlays.current);
      state.overlays.current = null;
      return;
    }
    ensureCurrentMarker();
  }

  // ---------- 相机 / 图层 ----------

  // 程序化相机保护窗口：必须覆盖「下发 → 引擎真正动完」的全过程。
  // 旧实现固定 80ms，比 refreshMapSize() 的延迟还短，moveend / zoomend 早就落在窗口外，
  // 程序化移动会被当成用户交互（issue #133）。
  var PROGRAMMATIC_GUARD_MIN_MS = 200;
  var PROGRAMMATIC_GUARD_EXTRA_MS = 120;

  function setProgrammaticCamera(durationMs) {
    var guard = Math.max(
      PROGRAMMATIC_GUARD_MIN_MS,
      Number(durationMs || 0) + PROGRAMMATIC_GUARD_EXTRA_MS
    );
    state.programmaticCamera = true;
    if (state.programmaticTimer) window.clearTimeout(state.programmaticTimer);
    state.programmaticTimer = window.setTimeout(function () {
      state.programmaticTimer = null;
      state.programmaticCamera = false;
    }, guard);
  }

  function isProgrammatic(event) {
    return state.programmaticCamera || !!(event && event.programmatic === true);
  }

  /**
   * moveend / zoomend 是否属于程序化移动。
   * 优先用引擎在事件里给的标记（高德 / Leaflet 都会给）；引擎没给时退回保护窗口与本轮起点判定。
   */
  function moveWasProgrammatic(event, lastFlag) {
    if (event && typeof event.programmatic === 'boolean') return event.programmatic;
    return state.programmaticCamera || !!lastFlag;
  }

  /** 用户手势 / 其它相机命令之后，作废「上一次程序化目标」备忘。 */
  function invalidateCameraTarget() {
    state.lastCameraTarget = null;
  }

  // 底部面板避让：把相机中心沿南北向平移 offsetPx 个屏幕像素对应的地面距离。
  // 中心南移 ⇒ 该点在画面上抬到竖直中线之上 offsetPx 处（底部面板上沿的可见区）。
  // resolution 是「当前 1 个 CSS px 对应的地面米数」，由引擎实测（见 engines 的 view()）：
  // 高德和 Leaflet 的 zoom 刻度不是同一个比例尺，同一数字可能差一倍，不能拿 zoom 硬折算。
  function shiftCenterForPanel(point, offsetPx, resolution) {
    var lat = Number(point[0]);
    var lng = Number(point[1]);
    var res = Number(resolution);
    if (!isFinite(res) || res <= 0) return [lat, lng];
    return [lat - (res * offsetPx) / 111320, lng];
  }

  // 引擎实测「1 CSS px 多少米」：用容器中心与中心下方 1px 的投影距离反推，
  // 不依赖任何一家的 zoom 刻度、也不依赖 getScale 这类各家口径不同的接口。
  function engineView() {
    if (!state.engine || typeof state.engine.view !== 'function') return null;
    try {
      var v = state.engine.view();
      if (!v || !isFinite(v.zoom) || !isFinite(v.resolution) || v.resolution <= 0) return null;
      return v;
    } catch (e) {
      return null;
    }
  }

  function moveCamera(payload) {
    if (!state.engine) return;
    var center = normalizePoint(payload.center);
    if (!center) return;
    var zoom = Number(payload.zoom);
    var hasZoom = payload.zoom !== undefined && payload.zoom !== null && isFinite(zoom);
    var wantedZoom = hasZoom ? zoom : null;
    // 目标没变（跟随心跳每 ≥1s 会重发同一个点）就不重复下发，
    // 否则每次都会多一轮 movestart / moveend 白白搅动视口与瓦片层。
    var memo = state.lastCameraTarget;
    if (memo && samePoint(memo.center, center) && memo.zoom === wantedZoom) return;
    state.lastCameraTarget = { center: center, zoom: wantedZoom };
    setProgrammaticCamera(Number(payload.duration || 300));
    // 底部面板避让在 core 里落到中心点上，引擎只管「把哪个点放到屏幕中心」。
    // 备忘仍记用户视角的点，避让不改它的语义。
    var offsetPx = Number(payload.offsetPx || 0);
    if (isFinite(offsetPx) && offsetPx > 0) {
      var view = engineView();
      if (view) {
        var res = view.resolution;
        // 本次同时改 zoom 时，位移量要按目标比例尺折算。
        if (hasZoom) res = res * Math.pow(2, view.zoom - zoom);
        center = shiftCenterForPanel(center, offsetPx, res);
      }
    }
    state.engine.moveCamera({
      center: center,
      zoom: wantedZoom,
      animate: payload.animate === true,
      duration: Number(payload.duration || 300)
    });
  }

  // 全览取景：把整条路线装进「顶栏 → 底部面板」之间的可视带，而不是整屏。
  // 不走各引擎的 fitView：高德 setFitView 的 avoid 顺序与 Leaflet 的 paddingTopLeft
  // 口径不一致，同一份 padding 两边会偏；这里按实测分辨率自己算缩放与中心：
  //   - 缩放：横/纵两向都能装下的分辨率；
  //   - 中心：bbox 中心放到可视带正中，即相机中心相对屏幕中心南移 offsetPx。
  function fitCamera(payload) {
    if (!state.engine) return;
    var points = linePoints();
    if (points.length === 0) return;
    var size = state.engine.size ? state.engine.size() : null;
    if (!size || !size.width || !size.height) return;
    // [top, right, bottom, left]，单位 CSS px。Kotlin 侧传的是 dp：WebView 视口
    // width=device-width/initial-scale=1，两者相等；这里再兜一层上限，
    // 万一哪天又混进设备像素，也不会算出负的可用高度把镜头甩到城外。
    var padding = payload.padding || [48, 48, 48, 48];
    function pad(i, limit) {
      var v = Number(padding[i]);
      if (!isFinite(v) || v < 0) return 0;
      return Math.min(v, limit);
    }
    var top = pad(0, size.height * 0.45);
    var right = pad(1, size.width * 0.45);
    var bottom = pad(2, size.height * 0.45);
    var left = pad(3, size.width * 0.45);
    var availW = Math.max(48, size.width - left - right);
    var availH = Math.max(48, size.height - top - bottom);
    var minLat = 90;
    var maxLat = -90;
    var minLng = 180;
    var maxLng = -180;
    points.forEach(function (p) {
      if (p[0] < minLat) minLat = p[0];
      if (p[0] > maxLat) maxLat = p[0];
      if (p[1] < minLng) minLng = p[1];
      if (p[1] > maxLng) maxLng = p[1];
    });
    var midLat = (minLat + maxLat) / 2;
    var midLng = (minLng + maxLng) / 2;
    var metersPerDegLat = 111320;
    var metersPerDegLng = metersPerDegLat * Math.cos(midLat * Math.PI / 180);
    var spanY = Math.max((maxLat - minLat) * metersPerDegLat, 1);
    var spanX = Math.max((maxLng - minLng) * metersPerDegLng, 1);
    var view = engineView();
    var targetZoom;
    var resTarget;
    if (view) {
      // 需要的分辨率（米/CSS px）：横纵两向都能装下的较大值。
      var needRes = Math.max(spanY / availH, spanX / availW);
      var deltaZoom = Math.log(view.resolution / needRes) / Math.LN2;
      targetZoom = Math.floor(view.zoom + deltaZoom);
      targetZoom = Math.max(3, Math.min(19, isFinite(targetZoom) ? targetZoom : view.zoom));
      resTarget = view.resolution * Math.pow(2, view.zoom - targetZoom);
    } else {
      // 兜底：引擎没给出分辨率时按 Web Mercator 的绝对 zoom 估（这个刻度只有 Leaflet 准）。
      var baseRes = 156543.03392804097 * Math.cos(midLat * Math.PI / 180);
      targetZoom = Math.min(
        Math.log(availW * baseRes / spanX) / Math.LN2,
        Math.log(availH * baseRes / spanY) / Math.LN2
      );
      targetZoom = Math.max(3, Math.min(19, isFinite(targetZoom) ? Math.floor(targetZoom) : 16));
      resTarget = baseRes / Math.pow(2, targetZoom);
    }
    var bandCenterY = (top + (size.height - bottom)) / 2;
    var offsetPx = size.height / 2 - bandCenterY;
    var center = [midLat, midLng];
    if (isFinite(offsetPx) && offsetPx > 0) center = shiftCenterForPanel(center, offsetPx, resTarget);
    invalidateCameraTarget();
    setProgrammaticCamera(400);
    state.engine.moveCamera({ center: center, zoom: targetZoom, animate: false, duration: 0 });
  }

  function setSatellite(enabled) {
    state.satellite = !!enabled;
    if (!state.engine) return;
    state.engine.setSatellite(state.satellite);
  }

  // ---------- 搜索（结果坐标一律 GCJ-02） ----------

  function geocode(requestId, address) {
    if (!state.engine) {
      bridgeCall('onSearchResult', requestId, 0, 0, '', '地图尚未初始化');
      return;
    }
    state.engine.geocode(address).then(function (result) {
      bridgeCall('onSearchResult', requestId, result.lat, result.lng, result.address || '', '');
    }).catch(function (err) {
      bridgeCall('onSearchResult', requestId, 0, 0, '', errorText(err, '未找到相关地点'));
    });
  }

  function searchPlaces(requestId, query) {
    if (!state.engine) {
      bridgeCall('onSearchResults', requestId, '[]', '地点搜索尚未初始化');
      return;
    }
    state.engine.searchPlaces(query).then(function (items) {
      bridgeCall('onSearchResults', requestId, JSON.stringify(items || []), '');
    }).catch(function (err) {
      bridgeCall('onSearchResults', requestId, '[]', errorText(err, '地点搜索失败'));
    });
  }

  // ---------- 引擎事件 → 桥（语义与重构前逐条对应） ----------

  function markMapBusy(busy) {
    if (busy && state.settleTimer) {
      clearTimeout(state.settleTimer);
      state.settleTimer = null;
    }
    bridgeCall('onMapBusy', busy ? 1 : 0);
  }

  function scheduleSettle() {
    if (state.settleTimer) clearTimeout(state.settleTimer);
    // `complete` / 瓦片 load 正常会在加载完后触发；这里只是断网/瓦片缺失时的兜底。
    state.settleTimer = setTimeout(function () {
      state.settleTimer = null;
      markMapBusy(false);
    }, 3000);
  }

  function refreshMapSize() {
    // HyperOS WebView 上拖动后瓦片层偶尔只画出一部分，触发一次 resize 让
    // 引擎重新按当前容器尺寸计算瓦片覆盖范围。
    //
    // 只在「用户手势结束」后补这一次：程序化跟随（camera.move）之后不再 resize，
    // 否则模拟运行中每次 setCenter 都会在 120ms 后重算视口，表现为缩放 / 视口抖动
    // （issue #133）。容器尺寸真的变了走 window resize 事件，不依赖这里。
    if (state.resizeTimer) clearTimeout(state.resizeTimer);
    state.resizeTimer = setTimeout(function () {
      state.resizeTimer = null;
      // 延迟期间如果又来了程序化相机，就别再 resize 打断它。
      if (!state.engine || state.programmaticCamera) return;
      state.engine.resize();
    }, 120);
  }

  function attachEngine(engine) {
    state.engine = engine;
    state.engineId = engine.id;
    invalidateCameraTarget();

    engine.on('movestart', function (event) {
      state.lastMoveProgrammatic = isProgrammatic(event);
      if (state.lastMoveProgrammatic) return;
      // 用户开始拖动：之前的程序化目标作废，之后的跟随要重新下发才能拉回来。
      invalidateCameraTarget();
      markMapBusy(true);
    });
    engine.on('zoomstart', function (event) {
      state.lastZoomProgrammatic = isProgrammatic(event);
      if (state.lastZoomProgrammatic) return;
      invalidateCameraTarget();
      markMapBusy(true);
    });
    engine.on('moveend', function (event) {
      scheduleSettle();
      if (!moveWasProgrammatic(event, state.lastMoveProgrammatic)) refreshMapSize();
    });
    engine.on('zoomend', function (event) {
      scheduleSettle();
      if (!moveWasProgrammatic(event, state.lastZoomProgrammatic)) refreshMapSize();
    });
    engine.on('tilesloaded', function () {
      markMapBusy(false);
    });
    engine.on('click', function (point) {
      if (!state.clickEnabled || !point) return;
      bridgeCall('onMapClick', point.lat, point.lng);
    });
    engine.on('userstart', function () {
      if (!state.programmaticCamera) bridgeCall('onUserInteract');
    });
    engine.on('markerdragend', function (info) {
      // 只有「场地中心」手柄需要回传；其它 marker 当前不可拖。
      if (!info || info.kind !== 'center') return;
      var lat = Number(info.lat);
      var lng = Number(info.lng);
      if (!isFinite(lat) || !isFinite(lng)) return;
      bridgeCall('onTrackCenterMoved', lat, lng);
    });
    engine.on('keyinvalid', function (info) {
      var detail = (info && info.info) ? String(info.info) : 'INVALID_USER_KEY';
      showError('INVALID_KEY', keyErrorText(detail));
    });
    engine.on('keyvalid', function () {
      // 真实校验通过：通知 Kotlin 侧给一次「验证通过」反馈。
      bridgeCall('onKeyChecked', true, '高德 Key 验证通过');
    });
    engine.on('fatal', function (info) {
      showError(
        (info && info.code) || 'ENGINE_FAILED',
        (info && info.message) || '地图引擎初始化失败'
      );
    });
    engine.on('ready', function (info) {
      markMapBusy(false);
      if (state.ready) return;
      state.ready = true;
      flushQueue();
      bridgeCall('onReady', JSON.stringify({
        version: (info && info.version) || '',
        engine: engine.id
      }));
      if (typeof engine.validateKey === 'function') engine.validateKey();
    });
  }

  // ---------- 高德引擎（配置了 Key 时） ----------

  function isConfigured(value) {
    return !!value && String(value).indexOf('__AMAP') !== 0;
  }

  function loadAmapApi() {
    var pending = window.__GHOSTRUN_AMAP_LOAD__;
    var base = (pending && typeof pending.then === 'function') ? pending : Promise.resolve();
    return base.then(function () {
      // 1.4 的 maps 脚本已经同步注入 AMap，这时不需要 Loader。
      if (window.AMap && window.AMap.Map) return window.AMap;
      if (window.AMapLoader && typeof window.AMapLoader.load === 'function') {
        return window.AMapLoader.load({
          key: window.__GHOSTRUN_AMAP_KEY__,
          version: '2.0',
          plugins: ['AMap.Geocoder', 'AMap.PlaceSearch']
        });
      }
      throw codedError('NO_LOADER', '高德 JS API 加载失败，请检查网络');
    });
  }

  function createAmapEngine() {
    var AMapRef = null;
    var map = null;
    var geocoder = null;
    var placeSearch = null;
    var satelliteLayer = null;
    var listeners = {};
    // 引擎自己知道「这次移动是我发起的」：比在 map-core 里掐表可靠（与 Leaflet 引擎同一套）。
    var programmaticUntil = 0;
    var lastMoveProgrammatic = false;
    var lastZoomProgrammatic = false;

    function markProgrammatic(ms) {
      programmaticUntil = Date.now() + ms;
    }

    function isProgrammaticNow() {
      return Date.now() < programmaticUntil;
    }

    function emit(name, payload) {
      var list = listeners[name] || [];
      list.forEach(function (fn) {
        try { fn(payload); } catch (e) { console.warn('amap engine listener failed:', name, e); }
      });
    }

    return {
      id: 'amap',

      on: function (name, fn) {
        (listeners[name] = listeners[name] || []).push(fn);
      },

      init: function (payload) {
        return loadAmapApi().then(function (AMap) {
          AMapRef = AMap;
          fitViewport();
          // normalizePoint 对越界 / NaN 坐标返回 null，不能直接喂给 toLngLat
          // （它会读 point[1] → null[1] 抛 TypeError，地图整个白屏）。
          var normalizedCenter = payload.center ? normalizePoint(payload.center) : null;
          var center = normalizedCenter
            ? toLngLat(normalizedCenter)
            : [117.000923, 36.675807];
          var wants3d = String(payload.viewMode || '2D').toUpperCase() === '3D';
          var canWebgl = false;
          try {
            canWebgl = !!document.createElement('canvas').getContext('webgl');
          } catch (e) {
            canWebgl = false;
          }
          // 优先用 JSAPI 1.4（Canvas2D）：2.0 的矢量渲染强依赖 WebGL，而 HyperOS 4 +
          // WebView 160 的 Vulkan/WebGL 路径在部分机型上会白屏甚至触发 SIGTRAP。
          map = new AMap.Map('map', {
            viewMode: wants3d && canWebgl ? '3D' : '2D',
            zoom: Number(payload.zoom || 16),
            center: center,
            resizeEnable: true,
            showBuildingBlock: true,
            mapStyle: payload.style || 'amap://styles/normal',
            features: ['bg', 'road', 'building', 'point']
          });
          geocoder = new AMap.Geocoder({ city: '全国' });
          try {
            placeSearch = new AMap.PlaceSearch({ city: '全国', pageSize: 12, pageIndex: 1 });
          } catch (e) {
            placeSearch = null;
          }

          map.on('movestart', function () {
            lastMoveProgrammatic = isProgrammaticNow();
            emit('movestart', { programmatic: lastMoveProgrammatic });
          });
          map.on('zoomstart', function () {
            lastZoomProgrammatic = isProgrammaticNow();
            emit('zoomstart', { programmatic: lastZoomProgrammatic });
          });
          map.on('moveend', function () { emit('moveend', { programmatic: lastMoveProgrammatic }); });
          map.on('zoomend', function () { emit('zoomend', { programmatic: lastZoomProgrammatic }); });
          map.on('click', function (e) {
            if (!e || !e.lnglat) return;
            emit('click', { lat: e.lnglat.getLat(), lng: e.lnglat.getLng() });
          });
          map.on('touchstart', function () { emit('userstart'); });
          map.on('mousedown', function () { emit('userstart'); });
          map.on('complete', function () {
            emit('tilesloaded');
            emit('ready', { version: (AMap && AMap.VERSION) || '2.0' });
          });
        });
      },

      createLine: function (points) {
        var line = new AMapRef.Polyline({
          path: points.map(toLngLat),
          strokeColor: '#4F8CFF',
          strokeWeight: 8,
          strokeOpacity: 0.95,
          lineJoin: 'round',
          lineCap: 'round',
          zIndex: 20
        });
        map.add(line);
        return line;
      },

      setLinePath: function (line, points) {
        line.setPath(points.map(toLngLat));
      },

      createMarker: function (kind, point, spec) {
        var half = spec.size / 2;
        var marker = new AMapRef.Marker({
          position: toLngLat(point),
          content: spec.html,
          offset: new AMapRef.Pixel(-half, -half),
          zIndex: spec.zIndex,
          bubble: false,
          draggable: !!spec.draggable
        });
        map.add(marker);
        if (spec.draggable) {
          marker.on('dragend', function () {
            var position = marker.getPosition();
            if (!position) return;
            emit('markerdragend', {
              kind: kind,
              lat: position.getLat(),
              lng: position.getLng()
            });
          });
        }
        return marker;
      },

      setMarkerPosition: function (marker, point) {
        marker.setPosition(toLngLat(point));
      },

      setDraggingEnabled: function (enabled) {
        if (map && typeof map.setStatus === 'function') {
          map.setStatus({ dragEnable: !!enabled });
        }
      },

      containerPointToLatLng: function (x, y) {
        if (!map || !AMapRef) return null;
        var lngLat = map.containerToLngLat(new AMapRef.Pixel(x, y));
        if (!lngLat) return null;
        return [lngLat.getLat(), lngLat.getLng()];
      },

      removeOverlay: function (overlay) {
        map.remove(overlay);
      },

      moveCamera: function (options) {
        var lngLat = toLngLat(options.center);
        markProgrammatic(Math.max(150, Number(options.duration || 0) + 150));
        if (options.zoom !== null && options.zoom !== undefined && isFinite(options.zoom)) {
          map.setZoomAndCenter(options.zoom, lngLat, !options.animate, options.duration);
          return;
        }
        map.setCenter(lngLat, !options.animate, options.duration);
      },

      // 引擎无关的取景用到：容器尺寸（CSS px）。fitCamera 自己算缩放，不用引擎 fitView。
      size: function () {
        if (!map || typeof map.getSize !== 'function') return null;
        var s = map.getSize();
        if (!s) return null;
        return { width: s.getWidth(), height: s.getHeight() };
      },

      // 当前 zoom + 实测分辨率（米/CSS px）。高德的 zoom 刻度与 Leaflet 不同，
      // 取景/避让一律用实测分辨率换算，不用绝对 zoom。
      view: function () {
        if (!map || typeof map.containerToLngLat !== 'function' || !AMapRef) return null;
        var s = map.getSize();
        if (!s) return null;
        var cx = s.getWidth() / 2;
        var cy = s.getHeight() / 2;
        var a = map.containerToLngLat(new AMapRef.Pixel(cx, cy));
        var b = map.containerToLngLat(new AMapRef.Pixel(cx, cy + 1));
        if (!a || !b) return null;
        var dy = (b.getLat() - a.getLat()) * 111320;
        var dx = (b.getLng() - a.getLng()) * 111320 * Math.cos(a.getLat() * Math.PI / 180);
        var res = Math.sqrt(dx * dx + dy * dy);
        if (!isFinite(res) || res <= 0) return null;
        return { zoom: Number(map.getZoom()), resolution: res };
      },

      zoomBy: function (delta) {
        markProgrammatic(300);
        map.setZoom(map.getZoom() + delta, false, 200);
      },

      resize: function () {
        if (map && typeof map.resize === 'function') map.resize();
      },

      setSatellite: function (enabled) {
        if (enabled) {
          if (!satelliteLayer) {
            satelliteLayer = new AMapRef.TileLayer.Satellite({ zIndex: 5 });
          }
          map.add(satelliteLayer);
        } else if (satelliteLayer) {
          map.remove(satelliteLayer);
        }
      },

      setStyle: function (style) {
        map.setMapStyle(style || 'amap://styles/normal');
      },

      geocode: function (address) {
        return new Promise(function (resolve, reject) {
          if (!geocoder) {
            reject(new Error('地图尚未初始化'));
            return;
          }
          geocoder.getLocation(address, function (status, result) {
            if (status === 'complete' && result && result.geocodes && result.geocodes.length > 0) {
              var first = result.geocodes[0];
              var location = first.location;
              resolve({
                lat: location.getLat(),
                lng: location.getLng(),
                address: first.formattedAddress || first.address || ''
              });
            } else {
              reject(new Error((result && result.info) ? result.info : '未找到相关地点'));
            }
          });
        });
      },

      searchPlaces: function (query) {
        return new Promise(function (resolve, reject) {
          if (!placeSearch) {
            reject(new Error('地点搜索尚未初始化'));
            return;
          }
          placeSearch.search(query, function (status, result) {
            if (status !== 'complete') {
              reject(new Error((result && result.info) ? result.info : '地点搜索失败'));
              return;
            }
            var pois = (result && result.poiList && result.poiList.pois) || [];
            var items = [];
            for (var i = 0; i < pois.length; i += 1) {
              var poi = pois[i];
              if (!poi || !poi.location) continue;
              items.push({
                name: poi.name || '未命名地点',
                address: poi.address || poi.pname || '',
                lat: poi.location.getLat(),
                lng: poi.location.getLng()
              });
            }
            resolve(items);
          });
        });
      },

      validateKey: function () {
        if (!geocoder) return;
        // JS API 1.4 的底图瓦片对无效 Key 很宽松，仍会渲染地图；这里用一次地理编码
        // 请求做真实校验，只有 Key/域名/安全密钥相关的错误才判为无效，网络错误不误伤。
        try {
          geocoder.getLocation('北京市', function (status, result) {
            if (status === 'complete') {
              emit('keyvalid', {});
              return;
            }
            var info = (result && result.info) ? String(result.info) : '';
            if (/INVALID|USER_KEY|USER_SCODE|USER_DOMAIN|DOMAIN|SCODE/i.test(info)) {
              emit('keyinvalid', { info: info || 'INVALID_USER_KEY' });
            }
          });
        } catch (e) { /* ignore */ }
      }
    };
  }

  // ---------- 免 Key 兜底：Leaflet 引擎（./map-leaflet.js） ----------

  function loadAssetScript(src) {
    return new Promise(function (resolve, reject) {
      var settled = false;
      var el = document.createElement('script');
      var timer = setTimeout(function () {
        if (settled) return;
        settled = true;
        reject(codedError('LEAFLET_ASSET_TIMEOUT', '兜底地图引擎脚本加载超时（' + src + '）'));
      }, 8000);
      el.src = src;
      el.async = false;
      el.onload = function () {
        if (settled) return;
        settled = true;
        clearTimeout(timer);
        resolve();
      };
      el.onerror = function () {
        if (settled) return;
        settled = true;
        clearTimeout(timer);
        reject(codedError('LEAFLET_ASSET_MISSING', '兜底地图引擎脚本缺失（' + src + '）'));
      };
      document.head.appendChild(el);
    });
  }

  function startLeafletEngine(payload) {
    return loadAssetScript('./map-leaflet.js').then(function () {
      var factory = window.GhostRunLeaflet;
      if (!factory || typeof factory.createEngine !== 'function') {
        throw codedError('LEAFLET_ASSET_MISSING', '兜底地图引擎脚本未暴露 createEngine');
      }
      var engine = factory.createEngine();
      attachEngine(engine);
      return engine.init(payload);
    }).catch(function (err) {
      showError(
        (err && err.code) || 'LEAFLET_LOAD_FAILED',
        errorText(err, '免 Key 兜底地图加载失败，请检查网络')
      );
    });
  }

  function initMap(payload) {
    if (state.initStarted) return;
    state.initStarted = true;

    fitViewport();

    var hasAmap = isConfigured(window.__GHOSTRUN_AMAP_KEY__) && isConfigured(window.__GHOSTRUN_AMAP_SEC__);
    if (!hasAmap) {
      // 未配置高德 Key：自动降级到免 Key 的 Leaflet + OSM 兜底地图，
      // 桥协议 / 命令集 / 回调语义完全不变。
      startLeafletEngine(payload);
      return;
    }

    var engine = createAmapEngine();
    attachEngine(engine);
    engine.init(payload).catch(function (err) {
      showError(
        (err && err.code) || 'LOAD_FAILED',
        errorText(err, '高德 JS API 初始化失败')
      );
    });
  }

  // ---------- 命令分发 ----------

  function handle(frame) {
    if (!frame || !frame.cmd) return;
    var payload = frame.payload || {};

    switch (frame.cmd) {
      case 'map.init':
        initMap(payload);
        break;
      case 'track.replace':
        state.track.id = payload.id || null;
        state.track.loop = payload.loop !== false;
        state.track.points = (payload.points || []).map(normalizePoint).filter(Boolean);
        renderTrack();
        break;
      case 'track.append':
        appendTrackPoint(payload.point, payload.loop);
        break;
      case 'track.clear':
        state.track.id = null;
        state.track.points = [];
        state.track.loop = true;
        clearTrackOverlays();
        break;
      case 'track.centerHandle':
        setCenterHandle(payload);
        break;
      case 'draw.mode':
        setFreehandMode(payload);
        break;
      case 'position.update':
        updateCurrentPosition(payload.point);
        break;
      case 'camera.move':
        moveCamera(payload);
        break;
      case 'camera.fit':
        fitCamera(payload);
        break;
      case 'camera.zoom':
        if (state.engine) {
          invalidateCameraTarget();
          setProgrammaticCamera(300);
          state.engine.zoomBy(Number(payload.delta || 0));
        }
        break;
      case 'map.resize':
        if (state.engine) state.engine.resize();
        break;
      case 'layer.set':
        setSatellite(payload.satellite);
        break;
      case 'theme.set':
        if (state.engine) state.engine.setStyle(payload.style || 'amap://styles/normal');
        break;
      case 'interaction.set':
        state.clickEnabled = payload.click === true;
        break;
      case 'search.geocode':
        geocode(payload.requestId, payload.address || '');
        break;
      case 'search.places':
        searchPlaces(payload.requestId, payload.query || '');
        break;
      case 'diagnostics.ping':
        bridgeCall('onDiagnostics', JSON.stringify({
          ready: state.ready,
          engine: state.engineId,
          points: state.track.points.length,
          satellite: state.satellite,
          click: state.clickEnabled,
          webgl: !!document.createElement('canvas').getContext('webgl')
        }));
        break;
      default:
        bridgeCall('onError', 'UNKNOWN_COMMAND', String(frame.cmd));
        break;
    }

    if (frame.seq !== undefined) bridgeCall('onFrameAck', frame.seq);
  }

  function flushQueue() {
    var queue = state.queue.splice(0);
    queue.forEach(handle);
  }

  window.GhostRunMap = {
    dispatch: function (frame) {
      if (typeof frame === 'string') {
        try { frame = JSON.parse(frame); } catch (e) { return; }
      }
      if (!frame || !frame.cmd) return;
      if (!state.ready && frame.cmd !== 'map.init') {
        state.queue.push(frame);
        return;
      }
      handle(frame);
    }
  };

  window.addEventListener('error', function (event) {
    if (event && event.message) bridgeCall('onError', 'JS_ERROR', event.message);
  });

  // WebView 尺寸变化（分屏/旋转/首帧延迟布局）后，引擎不会自己重算画布。
  window.addEventListener('resize', function () {
    fitViewport();
    if (state.engine) state.engine.resize();
  });
})();
