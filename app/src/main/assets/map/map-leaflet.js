/*
 * GhostRun 免 Key 兜底地图引擎：Leaflet + OpenStreetMap / Esri 瓦片。
 *
 * 由 map-core.js 在「未配置高德 Key」时动态加载（./map-leaflet.js，走
 * appassets 虚拟源，不需要联网），Leaflet 本体与瓦片走运行时 CDN。
 *
 * 坐标约定（硬约束）：
 *   - map-core.js / 桥协议一侧永远是 GCJ-02 的 [lat, lng]；
 *   - OSM / Esri 瓦片是 WGS-84，所以本引擎在渲染层内部做 GCJ-02 ↔ WGS-84 转换；
 *   - 转换只发生在渲染层：路线数据（state.track.points）保持 GCJ-02 原样，不回写；
 *   - 点击回传前把 Leaflet 的 WGS-84 转回 GCJ-02，Kotlin 侧仍按 GCJ-02 处理。
 *   下面这套算法与 core.geo.CoordTransform 逐行对应（同一组常量、境外跳过、
 *   反向 3 轮迭代），只是用 JS 重写了一份，因为 WebView 里拿不到 Kotlin 的 core。
 */
(function () {
  'use strict';

  var LEAFLET_VERSION = '1.9.4';
  var CDN_BASES = [
    'https://unpkg.com/leaflet@' + LEAFLET_VERSION + '/dist/',
    'https://cdn.jsdelivr.net/npm/leaflet@' + LEAFLET_VERSION + '/dist/'
  ];
  var LOAD_TIMEOUT_MS = 8000;

  var OSM_TILES = 'https://tile.openstreetmap.org/{z}/{x}/{y}.png';
  var ESRI_TILES =
    'https://server.arcgisonline.com/ArcGIS/rest/services/World_Imagery/MapServer/tile/{z}/{y}/{x}';
  var OSM_ATTRIBUTION =
    '&copy; <a href="https://www.openstreetmap.org/copyright">OpenStreetMap</a> contributors';
  var ESRI_ATTRIBUTION =
    'Tiles &copy; Esri &mdash; Source: Esri, Maxar, Earthstar Geographics, and the GIS User Community';

  var NOMINATIM_ENDPOINT = 'https://nominatim.openstreetmap.org/search';
  // 浏览器不允许覆盖 User-Agent（fetch 会静默丢弃），这里尽力设置；
  // 实际生效的是 WebView 默认 UA + Referer=appassets 主机，详见交付说明的已知限制。
  var NOMINATIM_UA = 'GhostRun-MapFallback/1.0 (Android WebView; no-key fallback)';
  var NOMINATIM_MIN_INTERVAL_MS = 1100;
  var NOMINATIM_CACHE_LIMIT = 16;

  // ---------- GCJ-02 ↔ WGS-84（与 core.geo.CoordTransform 逐行对应） ----------

  var PI = Math.PI;
  var KRASOVSKY_A = 6378245.0;
  var KRASOVSKY_EE = 0.00669342162296594323;

  function isOutOfChina(lat, lng) {
    // 巴黎 (48.8566, 2.3522) 会被 lng>72 这条判成"在中国"，所以先排除欧洲范围。
    // 中国经度约 73~135，纬度约 3~54。
    if (lng < 72.004 || lng > 137.8347) return true;
    if (lat < 3.0 || lat > 54.0) return true;
    return false;
  }

  function transformLat(x, y) {
    var ret = -100.0 + 2.0 * x + 3.0 * y + 0.2 * y * y + 0.1 * x * y + 0.2 * Math.sqrt(Math.abs(x));
    ret += (20.0 * Math.sin(6.0 * x * PI) + 20.0 * Math.sin(2.0 * x * PI)) * 2.0 / 3.0;
    ret += (20.0 * Math.sin(y * PI) + 40.0 * Math.sin(y / 3.0 * PI)) * 2.0 / 3.0;
    ret += (160.0 * Math.sin(y / 12.0 * PI) + 320 * Math.sin(y * PI / 30.0)) * 2.0 / 3.0;
    return ret;
  }

  function transformLng(x, y) {
    var ret = 300.0 + x + 2.0 * y + 0.1 * x * x + 0.1 * x * y + 0.1 * Math.sqrt(Math.abs(x));
    ret += (20.0 * Math.sin(6.0 * x * PI) + 20.0 * Math.sin(2.0 * x * PI)) * 2.0 / 3.0;
    ret += (20.0 * Math.sin(x * PI) + 40.0 * Math.sin(x / 3.0 * PI)) * 2.0 / 3.0;
    ret += (150.0 * Math.sin(x / 12.0 * PI) + 300.0 * Math.sin(x / 30.0 * PI)) * 2.0 / 3.0;
    return ret;
  }

  function wgs84ToGcj02(lat, lng) {
    if (isOutOfChina(lat, lng)) return [lat, lng];
    var dLat = transformLat(lng - 105.0, lat - 35.0);
    var dLng = transformLng(lng - 105.0, lat - 35.0);
    var radLat = lat / 180.0 * PI;
    var magic = Math.sin(radLat);
    magic = 1 - KRASOVSKY_EE * magic * magic;
    var sqrtMagic = Math.sqrt(magic);
    var deltaLat = (dLat * 180.0) /
      ((KRASOVSKY_A * (1 - KRASOVSKY_EE)) / (magic * sqrtMagic) * PI);
    var deltaLng = (dLng * 180.0) /
      (KRASOVSKY_A / sqrtMagic * Math.cos(radLat) * PI);
    return [lat + deltaLat, lng + deltaLng];
  }

  function gcj02ToWgs84(lat, lng) {
    if (isOutOfChina(lat, lng)) return [lat, lng];
    // 没有解析解，迭代逼近，3 轮后误差在厘米级（与 Kotlin 侧一致）。
    var guessLat = lat;
    var guessLng = lng;
    for (var i = 0; i < 3; i += 1) {
      var converted = wgs84ToGcj02(guessLat, guessLng);
      guessLat = guessLat + (lat - converted[0]);
      guessLng = guessLng + (lng - converted[1]);
    }
    return [guessLat, guessLng];
  }

  // ---------- CDN 加载（失败必须能给出可读错误，不能白屏） ----------

  function coded(code, message) {
    var err = new Error(message);
    err.code = code;
    return err;
  }

  function injectNode(node, timeoutMs) {
    return new Promise(function (resolve, reject) {
      var settled = false;
      var timer = setTimeout(function () {
        if (settled) return;
        settled = true;
        reject(coded('LEAFLET_CDN_TIMEOUT', 'Leaflet 资源加载超时：' + node.href));
      }, timeoutMs);
      function done(ok, why) {
        if (settled) return;
        settled = true;
        clearTimeout(timer);
        if (ok) {
          resolve();
        } else {
          if (node.parentNode) node.parentNode.removeChild(node);
          reject(coded('LEAFLET_CDN_UNREACHABLE', why + '：' + node.href));
        }
      }
      node.onload = function () { done(true); };
      node.onerror = function () { done(false, 'Leaflet 资源加载失败'); };
      document.head.appendChild(node);
    });
  }

  function loadCss(href) {
    var link = document.createElement('link');
    link.rel = 'stylesheet';
    link.href = href;
    return injectNode(link, LOAD_TIMEOUT_MS);
  }

  function loadScript(src) {
    var el = document.createElement('script');
    el.src = src;
    el.async = false;
    return injectNode(el, LOAD_TIMEOUT_MS);
  }

  function ensureLeaflet() {
    if (window.L && typeof window.L.map === 'function') return Promise.resolve(window.L);
    var index = 0;
    function attempt() {
      if (index >= CDN_BASES.length) {
        return Promise.reject(coded(
          'LEAFLET_CDN_UNREACHABLE',
          '免 Key 兜底地图需要访问 unpkg / jsdelivr，当前网络不可达，请检查网络或配置高德 Key'
        ));
      }
      var base = CDN_BASES[index];
      index += 1;
      return Promise.all([
        loadCss(base + 'leaflet.css'),
        loadScript(base + 'leaflet.js')
      ]).then(function () {
        if (!window.L || typeof window.L.map !== 'function') {
          throw coded('LEAFLET_CDN_BROKEN', 'Leaflet 脚本已下载但未初始化：' + base);
        }
        return window.L;
      }).catch(function (err) {
        console.warn('[GhostRun] leaflet cdn failed:', base, err && err.message);
        return attempt();
      });
    }
    return attempt();
  }

  function injectStyles() {
    if (document.getElementById('gr-leaflet-style')) return;
    var css = [
      '.leaflet-container { background: #eef1f5;',
      '  font: 400 12px/1.4 -apple-system, "PingFang SC", "Microsoft YaHei", sans-serif; }',
      // 深色只作用于 OSM 底图瓦片层：标记与路线颜色保持不变（与高德 dark 样式语义一致）。
      '.gr-dark .gr-base-tiles { filter: invert(100%) hue-rotate(180deg) brightness(96%) contrast(92%); }',
      '.leaflet-div-icon.gr-marker { background: transparent; border: 0; }',
      '.gr-fallback-badge { position: fixed; left: 8px; bottom: 8px; z-index: 5;',
      '  padding: 2px 6px; border-radius: 4px; background: rgba(255, 255, 255, 0.72);',
      '  color: #6b7280; font: 500 10px/1.4 -apple-system, "PingFang SC", "Microsoft YaHei", sans-serif;',
      '  pointer-events: none; display: none; }'
    ].join('\n');
    var style = document.createElement('style');
    style.id = 'gr-leaflet-style';
    style.textContent = css;
    document.head.appendChild(style);
  }

  function showBadge() {
    var badge = document.getElementById('fallback-badge');
    if (badge) badge.style.display = 'block';
  }

  // ---------- Nominatim 搜索（免 Key 兜底） ----------

  function createSearch() {
    var cache = {};
    var cacheKeys = [];
    var lastAt = 0;
    var inflight = null;

    function remember(key, rows) {
      cache[key] = rows;
      cacheKeys.push(key);
      if (cacheKeys.length > NOMINATIM_CACHE_LIMIT) {
        delete cache[cacheKeys.shift()];
      }
    }

    function request(query, limit) {
      var q = String(query || '').trim();
      if (!q) return Promise.reject(new Error('搜索关键词为空'));
      if (typeof window.fetch !== 'function') {
        return Promise.reject(new Error('当前 WebView 不支持 fetch，无法使用免 Key 搜索'));
      }
      var key = limit + '|' + q;
      if (cache[key]) return Promise.resolve(cache[key]);

      // 不批量：同一时刻只允许一个 Nominatim 请求，且两次请求至少间隔 ~1s。
      if (inflight) {
        try { inflight.abort(); } catch (e) { /* ignore */ }
        inflight = null;
      }
      var wait = Math.max(0, NOMINATIM_MIN_INTERVAL_MS - (Date.now() - lastAt));

      return new Promise(function (resolve, reject) {
        setTimeout(function () {
          var controller = typeof AbortController === 'function' ? new AbortController() : null;
          inflight = controller;
          lastAt = Date.now();
          var url = NOMINATIM_ENDPOINT +
            '?format=jsonv2' +
            '&limit=' + limit +
            '&accept-language=zh-CN' +
            '&q=' + encodeURIComponent(q);
          var init = {
            method: 'GET',
            headers: { 'Accept': 'application/json', 'User-Agent': NOMINATIM_UA },
            cache: 'no-store'
          };
          if (controller) init.signal = controller.signal;
          window.fetch(url, init).then(function (res) {
            if (!res || !res.ok) {
              throw new Error('Nominatim HTTP ' + (res ? res.status : '?'));
            }
            return res.json();
          }).then(function (rows) {
            if (!Array.isArray(rows)) throw new Error('Nominatim 返回格式异常');
            var out = [];
            for (var i = 0; i < rows.length; i += 1) {
              var row = rows[i];
              var lat = Number(row && row.lat);
              var lng = Number(row && row.lon);
              if (!isFinite(lat) || !isFinite(lng)) continue;
              out.push({
                name: (row.name || String(row.display_name || '').split(',')[0] || '未命名地点'),
                address: row.display_name || '',
                wgsLat: lat,
                wgsLng: lng
              });
            }
            remember(key, out);
            resolve(out);
          }).catch(function (err) {
            if (err && err.name === 'AbortError') {
              reject(new Error('搜索已取消'));
              return;
            }
            reject(new Error('免 Key 搜索失败（Nominatim）：' +
              ((err && err.message) ? err.message : '网络错误')));
          });
        }, wait);
      });
    }

    return { request: request };
  }

  // ---------- 引擎 ----------

  function createEngine() {
    var L = null;
    var map = null;
    var baseLayer = null;
    var satLayer = null;
    var listeners = {};
    var programmaticUntil = 0;
    var tiles = { loads: 0, errors: 0, reported: false };
    var search = createSearch();

    function emit(name, payload) {
      var list = listeners[name] || [];
      list.forEach(function (fn) {
        try { fn(payload); } catch (e) { console.warn('leaflet engine listener failed:', name, e); }
      });
    }

    function markProgrammatic(ms) {
      programmaticUntil = Date.now() + ms;
    }

    function isProgrammatic() {
      return Date.now() < programmaticUntil;
    }

    function toWgs(point) {
      return gcj02ToWgs84(point[0], point[1]);
    }

    // 底部面板避让由 core 统一折算（core 用引擎 view() 实测的米/像素），
    // 这里不再各算一份，避免两套公式在高德/Leaflet 上给出不同结果。

    function toGcj(latlng) {
      return wgs84ToGcj02(latlng.lat, latlng.lng);
    }

    function maybeReportTileFailure() {
      if (tiles.reported) return;
      if (tiles.loads > 0 || tiles.errors < 3) return;
      tiles.reported = true;
      emit('fatal', {
        code: 'LEAFLET_TILE_FAILED',
        message: '免 Key 兜底底图（OpenStreetMap）瓦片加载失败，请检查网络或配置高德 Key'
      });
    }

    function createSatelliteLayer() {
      var layer = L.tileLayer(ESRI_TILES, {
        maxZoom: 19,
        maxNativeZoom: 18,
        className: 'gr-sat-tiles',
        attribution: ESRI_ATTRIBUTION
      });
      layer.on('load', function () { emit('tilesloaded'); });
      return layer;
    }

    return {
      id: 'leaflet',

      on: function (name, fn) {
        (listeners[name] = listeners[name] || []).push(fn);
      },

      init: function (payload) {
        return ensureLeaflet().then(function (lib) {
          L = lib;
          injectStyles();
          showBadge();

          var payloadCenter = payload && payload.center ? payload.center : null;
          var centerGcj = null;
          if (payloadCenter && payloadCenter.length >= 2) {
            var lat = Number(payloadCenter[0]);
            var lng = Number(payloadCenter[1]);
            if (isFinite(lat) && isFinite(lng)) centerGcj = [lat, lng];
          }
          var zoom = Number(payload && payload.zoom);
          if (!isFinite(zoom) || zoom <= 0) zoom = 16;
          // 没有初始中心时给世界视图，绝不写死任何"默认城市坐标"。
          // Kotlin 侧随后会用 camera.move / camera.fit 把镜头带到路线上。
          var startCenter = centerGcj ? toWgs(centerGcj) : [0, 0];
          var startZoom = centerGcj ? zoom : 2;

          map = L.map('map', {
            center: startCenter,
            zoom: startZoom,
            minZoom: 2,
            maxZoom: 19,
            zoomControl: false,
            attributionControl: true,
            preferCanvas: true,
            worldCopyJump: false
          });

          baseLayer = L.tileLayer(OSM_TILES, {
            maxZoom: 19,
            maxNativeZoom: 19,
            className: 'gr-base-tiles',
            attribution: OSM_ATTRIBUTION
          }).addTo(map);

          baseLayer.on('tileload', function () { tiles.loads += 1; });
          baseLayer.on('tileerror', function () {
            tiles.errors += 1;
            maybeReportTileFailure();
          });
          baseLayer.on('load', function () { emit('tilesloaded'); });

          map.on('movestart', function () {
            emit('movestart', { programmatic: isProgrammatic() });
          });
          map.on('zoomstart', function () {
            emit('zoomstart', { programmatic: isProgrammatic() });
          });
          map.on('moveend', function () { emit('moveend'); });
          map.on('zoomend', function () { emit('zoomend'); });
          map.on('click', function (e) {
            if (!e || !e.latlng) return;
            var gcj = toGcj(e.latlng);
            emit('click', { lat: gcj[0], lng: gcj[1] });
          });

          // 高德侧是 map.on('touchstart' / 'mousedown')；Leaflet 没有这两个地图事件，
          // 直接挂在容器上，语义等价（用户手指/鼠标真正按到地图上）。
          var container = map.getContainer();
          ['touchstart', 'mousedown'].forEach(function (type) {
            container.addEventListener(type, function () { emit('userstart'); },
              { capture: true, passive: true });
          });

          map.invalidateSize(false);
          emit('ready', { version: L.version || LEAFLET_VERSION });
        });
      },

      createLine: function (points) {
        var line = L.polyline(points.map(toWgs), {
          color: '#4F8CFF',
          weight: 8,
          opacity: 0.95,
          lineJoin: 'round',
          lineCap: 'round',
          interactive: false
        });
        line.addTo(map);
        return line;
      },

      setLinePath: function (line, points) {
        line.setLatLngs(points.map(toWgs));
      },

      createMarker: function (kind, point, spec) {
        var size = spec.size;
        var icon = L.divIcon({
          className: 'gr-marker',
          html: spec.html,
          iconSize: [size, size],
          iconAnchor: [size / 2, size / 2]
        });
        // interactive: true + 默认 bubblingMouseEvents:false ≈ 高德 marker 的 bubble:false：
        // 点在标记上不会冒泡成地图点击。
        var marker = L.marker(toWgs(point), {
          icon: icon,
          interactive: true,
          keyboard: false,
          draggable: !!spec.draggable,
          zIndexOffset: spec.zIndex
        });
        if (spec.draggable) {
          // Leaflet 的坐标是 WGS-84；桥协议统一 GCJ-02，回传前转换。
          marker.on('dragend', function () {
            var latlng = marker.getLatLng();
            var gcj = toGcj(latlng);
            emit('markerdragend', { kind: kind, lat: gcj[0], lng: gcj[1] });
          });
        }
        marker.addTo(map);
        return marker;
      },

      setMarkerPosition: function (marker, point) {
        marker.setLatLng(toWgs(point));
      },

      setDraggingEnabled: function (enabled) {
        if (!map || !map.dragging) return;
        if (enabled) map.dragging.enable(); else map.dragging.disable();
      },

      containerPointToLatLng: function (x, y) {
        if (!map) return null;
        var latlng = map.containerPointToLatLng([x, y]);
        if (!latlng) return null;
        return toGcj(latlng);
      },

      removeOverlay: function (overlay) {
        if (map && overlay) map.removeLayer(overlay);
      },

      moveCamera: function (options) {
        if (!map) return;
        // 底部面板的避让由 core 折进 center，这里只负责落点。
        var center = toWgs(options.center);
        markProgrammatic(Math.max(150, Number(options.duration || 0) + 150));
        var opts = {
          animate: !!options.animate,
          duration: Number(options.duration || 300) / 1000
        };
        if (options.zoom !== null && options.zoom !== undefined && isFinite(options.zoom)) {
          map.setView(center, options.zoom, opts);
        } else {
          map.panTo(center, opts);
        }
      },

      // 引擎无关的全览取景（core 的 fitCamera）只向引擎要容器尺寸，缩放与中心在 core 里算，
      // 两个引擎的 padding 口径就不会打架。
      size: function () {
        if (!map) return null;
        var s = map.getSize();
        if (!s) return null;
        return { width: s.x, height: s.y };
      },

      // 当前 zoom + 实测分辨率（米/CSS px）：取容器中心与下方 1px 的投影距离。
      // Leaflet 的 zoom 是标准 Web Mercator，但统一走实测，和 core 里高德那条路一个口径。
      view: function () {
        if (!map) return null;
        var s = map.getSize();
        if (!s) return null;
        var a = map.containerPointToLatLng([s.x / 2, s.y / 2]);
        var b = map.containerPointToLatLng([s.x / 2, s.y / 2 + 1]);
        if (!a || !b || typeof a.distanceTo !== 'function') return null;
        var res = a.distanceTo(b);
        if (!isFinite(res) || res <= 0) return null;
        return { zoom: Number(map.getZoom()), resolution: res };
      },

      zoomBy: function (delta) {
        if (!map) return;
        markProgrammatic(300);
        map.setZoom(map.getZoom() + delta, { animate: true });
      },

      resize: function () {
        if (map) map.invalidateSize({ animate: false, pan: false });
      },

      setSatellite: function (enabled) {
        if (!map) return;
        if (enabled) {
          if (!satLayer) satLayer = createSatelliteLayer();
          if (map.hasLayer(baseLayer)) map.removeLayer(baseLayer);
          if (!map.hasLayer(satLayer)) satLayer.addTo(map);
          return;
        }
        if (satLayer && map.hasLayer(satLayer)) map.removeLayer(satLayer);
        if (baseLayer && !map.hasLayer(baseLayer)) baseLayer.addTo(map);
      },

      setStyle: function (style) {
        if (!map) return;
        var container = map.getContainer();
        if (/dark/i.test(String(style || ''))) {
          container.classList.add('gr-dark');
        } else {
          container.classList.remove('gr-dark');
        }
      },

      geocode: function (address) {
        return search.request(address, 1).then(function (rows) {
          if (!rows.length) throw new Error('未找到相关地点');
          var first = rows[0];
          var gcj = wgs84ToGcj02(first.wgsLat, first.wgsLng);
          return { lat: gcj[0], lng: gcj[1], address: first.address || first.name || '' };
        });
      },

      searchPlaces: function (query) {
        return search.request(query, 8).then(function (rows) {
          return rows.map(function (row) {
            var gcj = wgs84ToGcj02(row.wgsLat, row.wgsLng);
            return {
              name: row.name,
              address: row.address,
              lat: gcj[0],
              lng: gcj[1]
            };
          });
        });
      }
    };
  }

  window.GhostRunLeaflet = {
    version: LEAFLET_VERSION,
    createEngine: createEngine,
    // 暴露给单测/诊断：与 core.geo.CoordTransform 逐行对应的同一套算法。
    wgs84ToGcj02: wgs84ToGcj02,
    gcj02ToWgs84: gcj02ToWgs84
  };
})();
