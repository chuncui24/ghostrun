/*
 * GhostRun Android WebView map core.
 *
 * 只做渲染与交互，不拥有路线数据：
 *   Compose/Kotlin 持有 Track / 撤销栈 / 录制状态；
 *   JS 只接收 GCJ-02 显示坐标，绝不回写路线 JSON。
 *
 * 桥接协议见 docs/amap-webview-migration-assessment.md 第 4.1 节。
 */
(function () {
  'use strict';

  var state = {
    map: null,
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
    satelliteLayer: null,
    satellite: false,
    clickEnabled: false,
    geocoder: null,
    placeSearch: null,
    programmaticCamera: false,
    searchSeq: 0,
    searchPending: {}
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

  function clearOverlay(overlay) {
    if (!overlay || !state.map) return;
    try { state.map.remove(overlay); } catch (e) { /* ignore */ }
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

  function linePath() {
    var points = state.track.points;
    if (points.length < 2) return points.map(toLngLat);
    if (state.track.loop && !samePoint(points[0], points[points.length - 1])) {
      return points.concat([points[0]]).map(toLngLat);
    }
    return points.map(toLngLat);
  }

  function createLine() {
    if (!state.map || state.track.points.length < 2) return;
    state.overlays.line = new AMap.Polyline({
      path: linePath(),
      strokeColor: '#4F8CFF',
      strokeWeight: 8,
      strokeOpacity: 0.95,
      lineJoin: 'round',
      lineCap: 'round',
      zIndex: 20
    });
    state.map.add(state.overlays.line);
  }

  function updateLine() {
    if (!state.overlays.line) {
      createLine();
      return;
    }
    state.overlays.line.setPath(linePath());
  }

  function markerOffset(size) {
    var half = size / 2;
    return new AMap.Pixel(-half, -half);
  }

  function marker(positionLngLat, content, size, zIndex) {
    return new AMap.Marker({
      position: positionLngLat,
      content: content,
      offset: markerOffset(size),
      zIndex: zIndex,
      bubble: false
    });
  }

  function addStartMarker() {
    if (!state.map || state.track.points.length === 0) return;
    state.overlays.start = marker(
      toLngLat(state.track.points[0]),
      '<div class="gr-badge gr-start">起</div>',
      10,
      100
    );
    state.map.add(state.overlays.start);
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
    var position = toLngLat(points[points.length - 1]);
    if (!state.overlays.end) {
      // size 必须与 .gr-badge 的 CSS 尺寸（10x10px）一致：传 30 会让高德按 30x30
      // 的包围盒居中，实际 10px 的图标就整体偏到左上方 10px。
      state.overlays.end = marker(
        position,
        '<div class="gr-badge gr-end">终</div>',
        10,
        100
      );
      state.map.add(state.overlays.end);
    } else {
      state.overlays.end.setPosition(position);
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
    if (!state.map || index <= 0 || index > maxIndex) return;
    // 闭环且末点与首点重合（闭合段），跳过：否则和起点 marker 叠在一起。
    if (state.track.loop && index === points.length - 1 && samePoint(points[0], points[index])) {
      return;
    }
    var m = marker(
      toLngLat(points[index]),
      '<div class="gr-waypoint"></div>',
      6,
      80
    );
    state.overlays.waypoints.push(m);
    state.map.add(m);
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
    if (!state.map) return;
    clearTrackOverlays();
    var points = state.track.points;
    if (points.length === 0) return;

    addStartMarker();
    if (points.length >= 2) createLine();
    rebuildWaypoints();
    updateEndMarker();
  }

  function appendTrackPoint(point, loop) {
    if (!state.map) return;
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
    if (!state.map) return;
    var p = normalizePoint(point);
    if (!p) {
      clearOverlay(state.overlays.current);
      state.overlays.current = null;
      return;
    }
    var position = toLngLat(p);
    if (!state.overlays.current) {
      state.overlays.current = marker(
        position,
        '<div class="gr-current"></div>',
        14,
        200
      );
      state.map.add(state.overlays.current);
    } else {
      state.overlays.current.setPosition(position);
    }
  }

  function setProgrammaticCamera() {
    state.programmaticCamera = true;
    window.setTimeout(function () {
      state.programmaticCamera = false;
    }, 80);
  }

  function moveCamera(payload) {
    if (!state.map) return;
    var center = normalizePoint(payload.center);
    if (!center) return;
    setProgrammaticCamera();
    var lngLat = toLngLat(center);
    var animate = payload.animate === true;
    var duration = Number(payload.duration || 300);
    if (payload.zoom !== undefined && payload.zoom !== null) {
      var zoom = Number(payload.zoom);
      if (isFinite(zoom)) {
        state.map.setZoomAndCenter(zoom, lngLat, !animate, duration);
        return;
      }
    }
    state.map.setCenter(lngLat, !animate, duration);
  }

  function fitCamera(payload) {
    if (!state.map) return;
    var overlays = [];
    var tempOverlays = [];
    if (state.overlays.line) overlays.push(state.overlays.line);
    if (state.overlays.start) overlays.push(state.overlays.start);
    if (state.overlays.end) overlays.push(state.overlays.end);
    if (overlays.length === 0 && state.track.points.length > 0) {
      // 没有可见 overlay 时用隐形 Marker 撑出视野，用完必须删掉，
      // 否则每次 fitCamera 都在地图上堆积一批不可见 Marker（内存泄漏）。
      tempOverlays = state.track.points.map(function (p) {
        return new AMap.Marker({ position: toLngLat(p), visible: false });
      });
      overlays = tempOverlays;
      state.map.add(tempOverlays);
    }
    if (overlays.length === 0) return;
    setProgrammaticCamera();
    var padding = payload.padding || [48, 48, 48, 48];
    state.map.setFitView(overlays, false, padding, 18);
    if (tempOverlays.length > 0) {
      state.map.remove(tempOverlays);
    }
  }

  function setSatellite(enabled) {
    if (!state.map) return;
    state.satellite = !!enabled;
    if (state.satellite) {
      if (!state.satelliteLayer) {
        state.satelliteLayer = new AMap.TileLayer.Satellite({ zIndex: 5 });
      }
      state.map.add(state.satelliteLayer);
    } else if (state.satelliteLayer) {
      state.map.remove(state.satelliteLayer);
    }
  }

  function geocode(requestId, address) {
    if (!state.geocoder) {
      bridgeCall('onSearchResult', requestId, 0, 0, '', '地图尚未初始化');
      return;
    }
    state.geocoder.getLocation(address, function (status, result) {
      if (status === 'complete' && result && result.geocodes && result.geocodes.length > 0) {
        var first = result.geocodes[0];
        var location = first.location;
        bridgeCall(
          'onSearchResult',
          requestId,
          location.getLat(),
          location.getLng(),
          first.formattedAddress || first.address || '',
          ''
        );
      } else {
        bridgeCall(
          'onSearchResult',
          requestId,
          0,
          0,
          '',
          result && result.info ? result.info : '未找到相关地点'
        );
      }
    });
  }

  function searchPlaces(requestId, query) {
    if (!state.placeSearch) {
      bridgeCall('onSearchResults', requestId, '[]', '地点搜索尚未初始化');
      return;
    }
    state.placeSearch.search(query, function (status, result) {
      if (status !== 'complete') {
        bridgeCall(
          'onSearchResults',
          requestId,
          '[]',
          (result && result.info) ? result.info : '地点搜索失败'
        );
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
      bridgeCall('onSearchResults', requestId, JSON.stringify(items), '');
    });
  }


  function validateKey() {
    if (!state.geocoder) return;
    // JS API 1.4 的底图瓦片对无效 Key 很宽松，仍会渲染地图；这里用一次地理编码
    // 请求做真实校验，只有 Key/域名/安全密钥相关的错误才判为无效，网络错误不误伤。
    try {
      state.geocoder.getLocation('北京市', function (status, result) {
        if (status === 'complete') return;
        var info = (result && result.info) ? String(result.info) : '';
        if (/INVALID|USER_KEY|USER_SCODE|USER_DOMAIN|DOMAIN|SCODE/i.test(info)) {
          showError('INVALID_KEY', '高德 Web Key 无效或未授权当前域名：' + (info || 'INVALID_USER_KEY'));
        }
      });
    } catch (e) { /* ignore */ }
  }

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
        if (state.map) {
          setProgrammaticCamera();
          state.map.setZoom(state.map.getZoom() + Number(payload.delta || 0), false, 200);
        }
        break;
      case 'map.resize':
        if (state.map && typeof state.map.resize === 'function') state.map.resize();
        break;
      case 'layer.set':
        setSatellite(payload.satellite);
        break;
      case 'theme.set':
        if (state.map) state.map.setMapStyle(payload.style || 'amap://styles/normal');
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

  function initMap(payload) {
    if (state.initStarted) return;
    state.initStarted = true;

    var key = window.__GHOSTRUN_AMAP_KEY__;
    if (!key || key.indexOf('__AMAP') === 0) {
      showError('NO_KEY', '未配置高德 Web 端 Key');
      return;
    }
    if (!window.AMapLoader || typeof window.AMapLoader.load !== 'function') {
      // 1.4 的 maps 脚本已经同步注入 AMap，这时不需要 Loader。
      if (!window.AMap || !window.AMap.Map) {
        showError('NO_LOADER', '高德 JS API 加载失败，请检查网络');
        return;
      }
    }

    // 优先用 JSAPI 1.4（Canvas2D）：2.0 的矢量渲染强依赖 WebGL，而 HyperOS 4 +
    // WebView 160 的 Vulkan/WebGL 路径在部分机型上会白屏甚至触发 SIGTRAP。
    // 1.4 走 Canvas2D，兼容性更好；路线编辑/模拟需要的 Polyline/Marker/Geocoder 都有。
    var loadPromise;
    if (window.AMap && window.AMap.Map) {
      loadPromise = Promise.resolve(window.AMap);
    } else {
      loadPromise = AMapLoader.load({
        key: key,
        version: '2.0',
        plugins: ['AMap.Geocoder', 'AMap.PlaceSearch']
      });
    }

    loadPromise.then(function (AMap) {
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
      state.map = new AMap.Map('map', {
        viewMode: wants3d && canWebgl ? '3D' : '2D',
        zoom: Number(payload.zoom || 16),
        center: center,
        resizeEnable: true,
        showBuildingBlock: true,
        mapStyle: payload.style || 'amap://styles/normal',
        features: ['bg', 'road', 'building', 'point']
      });
      state.geocoder = new AMap.Geocoder({ city: '全国' });
      try {
        state.placeSearch = new AMap.PlaceSearch({ city: '全国', pageSize: 12, pageIndex: 1 });
      } catch (e) {
        state.placeSearch = null;
      }

      var settleTimer = null;
      function markMapBusy(busy) {
        if (busy && settleTimer) {
          clearTimeout(settleTimer);
          settleTimer = null;
        }
        bridgeCall('onMapBusy', busy ? 1 : 0);
      }
      function scheduleSettle() {
        if (settleTimer) clearTimeout(settleTimer);
        // `complete` 正常会在瓦片加载完后触发；这里只是断网/瓦片缺失时的兜底。
        settleTimer = setTimeout(function () {
          settleTimer = null;
          markMapBusy(false);
        }, 3000);
      }
      state.map.on('movestart', function () {
        if (!state.programmaticCamera) markMapBusy(true);
      });
      state.map.on('zoomstart', function () {
        if (!state.programmaticCamera) markMapBusy(true);
      });
      function refreshMapSize() {
        // HyperOS WebView 上拖动后瓦片层偶尔只画出一部分，触发一次 resize 让
        // 高德重新按当前容器尺寸计算瓦片覆盖范围。
        setTimeout(function () {
          if (state.map && typeof state.map.resize === 'function') state.map.resize();
        }, 120);
      }
      state.map.on('moveend', function () {
        scheduleSettle();
        refreshMapSize();
      });
      state.map.on('zoomend', function () {
        scheduleSettle();
        refreshMapSize();
      });

      state.map.on('click', function (e) {
        if (!state.clickEnabled || !e || !e.lnglat) return;
        bridgeCall('onMapClick', e.lnglat.getLat(), e.lnglat.getLng());
      });
      state.map.on('touchstart', function () {
        if (!state.programmaticCamera) bridgeCall('onUserInteract');
      });
      state.map.on('mousedown', function () {
        if (!state.programmaticCamera) bridgeCall('onUserInteract');
      });
      state.map.on('complete', function () {
        markMapBusy(false);
        if (state.ready) return;
        state.ready = true;
        flushQueue();
        bridgeCall('onReady', JSON.stringify({ version: (AMap && AMap.VERSION) || '2.0' }));
        validateKey();
      });
    }).catch(function (e) {
      showError('LOAD_FAILED', (e && e.message) || '高德 JS API 初始化失败');
    });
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

  // WebView 尺寸变化（分屏/旋转/首帧延迟布局）后，高德地图不会自己重算画布。
  window.addEventListener('resize', function () {
    fitViewport();
    if (state.map && typeof state.map.resize === 'function') state.map.resize();
  });
})();
