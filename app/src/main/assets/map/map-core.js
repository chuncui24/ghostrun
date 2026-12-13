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
    start: { html: '<div class="gr-badge gr-start">起</div>', size: 10, zIndex: 100 },
    end: { html: '<div class="gr-badge gr-end">终</div>', size: 10, zIndex: 100 },
    waypoint: { html: '<div class="gr-waypoint"></div>', size: 6, zIndex: 80 },
    current: { html: '<div class="gr-current"></div>', size: 14, zIndex: 200 }
  };

  var state = {
    engine: null,
    engineId: null,
    ready: false,
    initStarted: false,
    queue: [],
    track: { id: null, points: [], loop: true },
    overlays: {
      line: null,
      start: null,
      end: null,
      current: null,
      waypoints: []
    },
    satellite: false,
    clickEnabled: false,
    programmaticCamera: false,
    settleTimer: null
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
    state.overlays.line = null;
    state.overlays.start = null;
    state.overlays.end = null;
    state.overlays.waypoints = [];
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
      // size 必须与 .gr-badge 的 CSS 尺寸（10x10px）一致：传 30 会让高德按 30x30
      // 的包围盒居中，实际 10px 的图标就整体偏到左上方 10px。
      state.overlays.end = state.engine.createMarker('end', position, MARKER_SPECS.end);
    } else {
      state.engine.setMarkerPosition(state.overlays.end, position);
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
    if (points.length === 0) return;

    addStartMarker();
    if (points.length >= 2) createLine();
    rebuildWaypoints();
    updateEndMarker();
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

  function updateCurrentPosition(point) {
    if (!state.engine) return;
    var p = normalizePoint(point);
    if (!p) {
      clearOverlay(state.overlays.current);
      state.overlays.current = null;
      return;
    }
    if (!state.overlays.current) {
      state.overlays.current = state.engine.createMarker('current', p, MARKER_SPECS.current);
    } else {
      state.engine.setMarkerPosition(state.overlays.current, p);
    }
  }

  // ---------- 相机 / 图层 ----------

  function setProgrammaticCamera() {
    state.programmaticCamera = true;
    window.setTimeout(function () {
      state.programmaticCamera = false;
    }, 80);
  }

  function isProgrammatic(event) {
    return state.programmaticCamera || !!(event && event.programmatic === true);
  }

  function moveCamera(payload) {
    if (!state.engine) return;
    var center = normalizePoint(payload.center);
    if (!center) return;
    setProgrammaticCamera();
    var zoom = Number(payload.zoom);
    var hasZoom = payload.zoom !== undefined && payload.zoom !== null && isFinite(zoom);
    state.engine.moveCamera({
      center: center,
      zoom: hasZoom ? zoom : null,
      animate: payload.animate === true,
      duration: Number(payload.duration || 300)
    });
  }

  function fitCamera(payload) {
    if (!state.engine) return;
    if (state.track.points.length === 0) return;
    setProgrammaticCamera();
    state.engine.fitCamera({
      // handles：引擎自己的叠加物句柄（高德用 setFitView）；points：兜底视野点。
      handles: [state.overlays.line, state.overlays.start, state.overlays.end].filter(Boolean),
      points: linePoints(),
      padding: payload.padding || [48, 48, 48, 48]
    });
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
    setTimeout(function () {
      if (state.engine) state.engine.resize();
    }, 120);
  }

  function attachEngine(engine) {
    state.engine = engine;
    state.engineId = engine.id;

    engine.on('movestart', function (event) {
      if (!isProgrammatic(event)) markMapBusy(true);
    });
    engine.on('zoomstart', function (event) {
      if (!isProgrammatic(event)) markMapBusy(true);
    });
    engine.on('moveend', function () {
      scheduleSettle();
      refreshMapSize();
    });
    engine.on('zoomend', function () {
      scheduleSettle();
      refreshMapSize();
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
    engine.on('keyinvalid', function (info) {
      var detail = (info && info.info) ? String(info.info) : 'INVALID_USER_KEY';
      showError('INVALID_KEY', '高德 Web Key 无效或未授权当前域名：' + detail);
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

          map.on('movestart', function () { emit('movestart', { programmatic: false }); });
          map.on('zoomstart', function () { emit('zoomstart', { programmatic: false }); });
          map.on('moveend', function () { emit('moveend'); });
          map.on('zoomend', function () { emit('zoomend'); });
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
          bubble: false
        });
        map.add(marker);
        return marker;
      },

      setMarkerPosition: function (marker, point) {
        marker.setPosition(toLngLat(point));
      },

      removeOverlay: function (overlay) {
        map.remove(overlay);
      },

      moveCamera: function (options) {
        var lngLat = toLngLat(options.center);
        if (options.zoom !== null && options.zoom !== undefined && isFinite(options.zoom)) {
          map.setZoomAndCenter(options.zoom, lngLat, !options.animate, options.duration);
          return;
        }
        map.setCenter(lngLat, !options.animate, options.duration);
      },

      fitCamera: function (options) {
        var overlays = options.handles.slice();
        var tempOverlays = [];
        if (overlays.length === 0) {
          // 没有可见 overlay 时用隐形 Marker 撑出视野，用完必须删掉，
          // 否则每次 fitCamera 都在地图上堆积一批不可见 Marker（内存泄漏）。
          tempOverlays = options.points.map(function (p) {
            return new AMapRef.Marker({ position: toLngLat(p), visible: false });
          });
          overlays = tempOverlays;
          map.add(tempOverlays);
        }
        if (overlays.length === 0) return;
        map.setFitView(overlays, false, options.padding, 18);
        if (tempOverlays.length > 0) {
          map.remove(tempOverlays);
        }
      },

      zoomBy: function (delta) {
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
            if (status === 'complete') return;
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
          setProgrammaticCamera();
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
