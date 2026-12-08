/**
 * GhostRun 路线编辑器 - 前端逻辑
 *
 * 架构：纯网页，通过 fetch 调 Kotlin 后端的本地 HTTP 服务。
 * 换壳（Tauri / Electron / 浏览器）不用改这里。
 *
 * 坐标系：全部 GCJ-02（高德坐标），和后端 API 约定一致。
 */
(function () {
  'use strict';

  // ---------- 状态 ----------
  const API = window.__ghostrunApiBase || 'http://127.0.0.1:8787/api';

  const state = {
    tracks: [],          // 路线列表（摘要）
    current: null,       // 当前路线完整数据 {id,name,loop,points:[]}
    selected: -1,        // 选中点下标
    mode: 'draw',        // draw | move | erase
    dirty: false,
    mapReady: false,
    // 模拟参数
    sim: { speed: 2.8, maxSpeed: 0, cadence: 172, stride: 0.85, loops: 1 },
    // 轨迹处理参数
    geo: { radius: 6, step: 5 },
  };

  let map = null;        // AMap 实例
  let polyline = null;   // 轨迹线
  let closeLine = null;  // 闭环回程段（半透明虚线）
  let markers = [];      // 顶点标记
  let startMarker = null, endMarker = null;
  let placeSearch = null;    // 高德 POI 搜索插件实例
  let searchMarkers = [];    // 搜索结果标记（独立图层，不干扰轨迹）
  let searchResults = [];    // 最近一次搜索结果

  const $ = (id) => document.getElementById(id);

  // ---------- 工具 ----------
  function msg(text, kind) {
    $('stMsg').textContent = text;
    const hud = $('hud');
    hud.innerHTML = '<b>' + escapeHtml(text) + '</b>';
    hud.className = kind || '';
  }

  function escapeHtml(s) {
    return String(s).replace(/[&<>"']/g, c => ({
      '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;'
    }[c]));
  }

  function setDot(id, ok, text) {
    $(id).className = 'dot ' + (ok ? 'ok' : 'err');
    $(id.replace('dot', 'st')).textContent = text;
  }

  async function api(method, path, body) {
    const opt = { method, headers: {} };
    if (body !== undefined) {
      opt.headers['Content-Type'] = 'application/json';
      opt.body = JSON.stringify(body);
    }
    const res = await fetch(API + path, opt);
    const text = await res.text();
    let data = null;
    try { data = text ? JSON.parse(text) : null; } catch (_) { /* 非 JSON */ }
    if (!res.ok) {
      const err = (data && data.error) || ('HTTP ' + res.status);
      throw new Error(err);
    }
    return data;
  }

  // ---------- 路线列表 ----------
  async function refreshTracks() {
    try {
      const data = await api('GET', '/tracks');
      state.tracks = data.tracks || [];
      renderTrackList();
    } catch (e) {
      $('trackList').innerHTML = '<div class="empty">加载失败：' + escapeHtml(e.message) + '</div>';
    }
  }

  function renderTrackList() {
    const el = $('trackList');
    if (!state.tracks.length) {
      el.innerHTML = '<div class="empty">还没有路线<br>点「新建」或「导入」</div>';
      return;
    }
    el.innerHTML = state.tracks.map(t => {
      const active = state.current && state.current.id === t.id ? ' active' : '';
      const id = escapeHtml(t.id);
      return '<div class="track-item' + active + '" data-id="' + id + '">' +
        '<div class="t-name">' + escapeHtml(t.name) + '</div>' +
        '<div class="t-meta">' + t.pointCount + ' 点 · ' + fmtLen(t.lengthMeters) + '</div>' +
        '<div class="t-actions">' +
          '<button class="t-act" data-act="rename" data-id="' + id + '" title="重命名" aria-label="重命名">' +
            '<svg viewBox="0 0 24 24" width="14" height="14"><path d="M3 17.25V21h3.75L17.81 9.94l-3.75-3.75L3 17.25zM20.71 7.04a1 1 0 0 0 0-1.41l-2.34-2.34a1 1 0 0 0-1.41 0l-1.83 1.83 3.75 3.75 1.83-1.83z" fill="currentColor"/></svg>' +
          '</button>' +
          '<button class="t-act danger" data-act="delete" data-id="' + id + '" title="删除" aria-label="删除">' +
            '<svg viewBox="0 0 24 24" width="14" height="14"><path d="M6 19a2 2 0 0 0 2 2h8a2 2 0 0 0 2-2V7H6v12zM19 4h-3.5l-1-1h-5l-1 1H5v2h14V4z" fill="currentColor"/></svg>' +
          '</button>' +
        '</div>' +
        '</div>';
    }).join('');

    el.querySelectorAll('.track-item').forEach(node => {
      node.addEventListener('click', () => loadTrack(node.dataset.id));
    });
    // 行内操作按钮：阻止冒泡，避免点「删除」时顺带把这条路线载入
    el.querySelectorAll('.t-act').forEach(btn => {
      btn.addEventListener('click', (e) => {
        e.stopPropagation();
        if (btn.dataset.act === 'rename') renameTrack(btn.dataset.id);
        else deleteTrack(btn.dataset.id);
      });
    });
  }

  async function renameTrack(id) {
    const item = state.tracks.find(t => t.id === id);
    const name = prompt('重命名路线', item ? item.name : '');
    if (name == null) return;
    const trimmed = name.trim();
    if (!trimmed) return;
    try {
      // PUT 需要整条路线：先取完整数据，只改 name 再写回，避免把点/闭环覆盖掉
      const full = await api('GET', '/tracks/' + encodeURIComponent(id));
      full.name = trimmed;
      await api('PUT', '/tracks/' + encodeURIComponent(id), full);
      if (state.current && state.current.id === id) {
        state.current.name = trimmed;
        syncPanel();
      }
      await refreshTracks();
      msg('已重命名为「' + trimmed + '」');
    } catch (e) {
      msg('重命名失败：' + e.message, 'err');
    }
  }

  async function deleteTrack(id) {
    const item = state.tracks.find(t => t.id === id);
    const label = item ? '「' + item.name + '」' : '';
    if (!confirm('删除路线' + label + '？此操作不可撤销。')) return;
    try {
      await api('DELETE', '/tracks/' + encodeURIComponent(id));
      if (state.current && state.current.id === id) {
        state.current = null;
        state.selected = -1;
        state.dirty = false;
        syncPanel();
        drawTrack();
      }
      await refreshTracks();
      msg('已删除路线' + label);
    } catch (e) {
      msg('删除失败：' + e.message, 'err');
    }
  }

  function fmtLen(m) {
    if (m >= 1000) return (m / 1000).toFixed(2) + ' km';
    return m.toFixed(1) + ' m';
  }

  async function loadTrack(id) {
    try {
      const t = await api('GET', '/tracks/' + encodeURIComponent(id));
      state.current = t;
      state.selected = -1;
      state.dirty = false;
      syncPanel();
      drawTrack();
      renderTrackList();
      msg('已载入 ' + t.name);
    } catch (e) {
      msg('载入失败：' + e.message, 'err');
    }
  }

  // ---------- 面板同步 ----------
  function syncPanel() {
    const t = state.current;
    $('fName').value = t ? t.name : '';
    $('fLoop').checked = t ? !!t.loop : true;
    $('btnLoop').classList.toggle('on', t ? !!t.loop : true);

    const pts = t ? t.points.length : 0;
    const len = t ? t.lengthMeters : 0;
    $('sPoints').textContent = pts;
    $('sLen').innerHTML = fmtLen(len).replace(/( km|m)$/, '<small>$1</small>');

    if (state.selected >= 0 && t && t.points[state.selected]) {
      const p = t.points[state.selected];
      $('sSel').textContent = (state.selected + 1) + '/' + pts;
      $('pLat').value = p.lat.toFixed(6);
      $('pLng').value = p.lng.toFixed(6);
      $('btnDelPoint').disabled = false;
    } else {
      $('sSel').textContent = '—';
      $('pLat').value = '';
      $('pLng').value = '';
      $('btnDelPoint').disabled = true;
    }
  }

  // ---------- 地图绘制 ----------
  function drawTrack() {
    if (!map || !state.mapReady) return;
    clearOverlays();

    const t = state.current;
    if (!t || !t.points.length) return;

    const path = t.points.map(p => [p.lng, p.lat]);

    // 闭环：Polyline 默认不自动闭合，必须显式把首点接到末尾。
    // 用一条独立的半透明线画闭合段，和主线视觉区分，
    // 这样能看出「这段是回程」而不是轨迹本身。
    const first = path[0];
    const last = path[path.length - 1];
    const alreadyClosed = path.length > 1 &&
      first[0] === last[0] && first[1] === last[1];

    polyline = new AMap.Polyline({
      map, path,
      strokeColor: '#4f8cff', strokeWeight: 5, strokeOpacity: 0.92,
      lineJoin: 'round', showDir: true,
      strokeStyle: t.loop ? 'solid' : 'dashed',
    });

    // 闭合段（只在 loop 且首末不重合时画）
    if (t.loop && path.length >= 3 && !alreadyClosed) {
      closeLine = new AMap.Polyline({
        map, path: [last, first],
        strokeColor: '#4f8cff', strokeWeight: 3, strokeOpacity: 0.45,
        strokeStyle: 'dashed', lineJoin: 'round',
        showDir: true,
      });
    }

    // 顶点
    t.points.forEach((p, i) => {
      const sel = i === state.selected;
      const m = new AMap.CircleMarker({
        map, center: [p.lng, p.lat],
        radius: sel ? 8 : 5,
        strokeColor: sel ? '#f1c40f' : '#ffffff',
        strokeWeight: 2,
        fillColor: sel ? '#f1c40f' : '#4f8cff',
        fillOpacity: 0.95,
        cursor: 'pointer',
        zIndex: sel ? 20 : 10,
      });
      m.on('click', (e) => {
        e && e.stopPropagation && e.stopPropagation();
        if (state.mode === 'erase') { deletePoint(i); return; }
        selectPoint(i);
      });
      if (state.mode === 'move') enableDrag(m, i);
      markers.push(m);
    });

    // 起终点
    // 闭环时起点就是终点，两个标记会重叠，只显示一个「起」
    const a = t.points[0], b = t.points[t.points.length - 1];
    const samePlace = t.points.length > 1 &&
      a.lat === b.lat && a.lng === b.lng;

    startMarker = new AMap.Text({
      map, position: [a.lng, a.lat], text: t.loop ? '起/终' : '起',
      style: { background: '#2ecc71', color: '#fff', padding: '1px 7px',
               borderRadius: '4px', fontSize: '12px', border: 'none' },
      offset: new AMap.Pixel(-14, -26), zIndex: 30,
    });

    if (!t.loop && t.points.length > 1 && !samePlace) {
      endMarker = new AMap.Text({
        map, position: [b.lng, b.lat], text: '终',
        style: { background: '#e74c3c', color: '#fff', padding: '1px 7px',
                 borderRadius: '4px', fontSize: '12px', border: 'none' },
        offset: new AMap.Pixel(-8, -26), zIndex: 30,
      });
    }
    syncPanel();
  }

  function clearOverlays() {
    if (polyline) { map.remove(polyline); polyline = null; }
    if (closeLine) { map.remove(closeLine); closeLine = null; }
    markers.forEach(m => map.remove(m));
    markers = [];
    if (startMarker) { map.remove(startMarker); startMarker = null; }
    if (endMarker) { map.remove(endMarker); endMarker = null; }
  }

  function enableDrag(marker, index) {
    marker.setDraggable(true);
    marker.on('dragend', async () => {
      const c = marker.getCenter();
      const orig = (state.current && state.current.points[index]) || {};
      const p = { lat: c.getLat(), lng: c.getLng(), alt: orig.alt != null ? orig.alt : 0 };
      try {
        const t = await api('PUT', '/tracks/' + state.current.id + '/points/' + index, p);
        state.current = t;
        state.selected = index;
        drawTrack();
        msg('点 ' + (index + 1) + ' 已移动');
      } catch (e) { msg('移动失败：' + e.message, 'err'); }
    });
  }

  // ---------- 点操作 ----------
  function selectPoint(i) {
    state.selected = i;
    drawTrack();
    if (state.current && state.current.points[i]) {
      const p = state.current.points[i];
      msg('选中第 ' + (i + 1) + ' 个点');
      $('coords').textContent = p.lat.toFixed(6) + ', ' + p.lng.toFixed(6);
    }
  }

  async function addPoint(lat, lng) {
    if (!state.current) { msg('先新建或载入一条路线', 'err'); return; }
    try {
      const t = await api('POST', '/tracks/' + state.current.id + '/points',
                          { lat, lng, alt: 0 });
      state.current = t;
      state.selected = t.points.length - 1;
      drawTrack();
      msg('已添加第 ' + t.points.length + ' 个点');
    } catch (e) { msg('添加失败：' + e.message, 'err'); }
  }

  async function deletePoint(i) {
    if (!state.current) return;
    try {
      const t = await api('DELETE', '/tracks/' + state.current.id + '/points/' + i);
      state.current = t;
      state.selected = -1;
      drawTrack();
      refreshTracks();
      msg('已删除第 ' + (i + 1) + ' 个点');
    } catch (e) { msg('删除失败：' + e.message, 'err'); }
  }

  // 把面板输入的经纬度应用到选中点
  async function applyPointCoords() {
    if (!state.current) { msg('先选中一条路线', 'err'); return; }
    const i = state.selected;
    if (i < 0) { msg('先在图上选中一个点', 'err'); return; }
    const lat = parseFloat($('pLat').value);
    const lng = parseFloat($('pLng').value);
    if (!isFinite(lat) || !isFinite(lng)) { msg('经纬度格式不对', 'err'); return; }
    if (Math.abs(lat) > 85 || Math.abs(lng) > 180) { msg('经纬度超出范围', 'err'); return; }
    try {
      const orig = state.current.points[i] || { alt: 0 };
      const t = await api('PUT', '/tracks/' + state.current.id + '/points/' + i,
                          { lat, lng, alt: orig.alt != null ? orig.alt : 0 });
      state.current = t;
      state.selected = i;
      drawTrack();
      msg('已更新第 ' + (i + 1) + ' 个点坐标');
    } catch (e) { msg('更新失败：' + e.message, 'err'); }
  }

  // 在选中点之后插入一个新点（初值取选中点与下一点的中点，末端则略作偏移）
  async function insertPointAfter() {
    if (!state.current) { msg('先选中一条路线', 'err'); return; }
    const i = state.selected;
    if (i < 0) { msg('先在图上选中一个点', 'err'); return; }
    const pts = state.current.points;
    const a = pts[i];
    let lat, lng, alt;
    if (i + 1 < pts.length) {
      const b = pts[i + 1];
      lat = (a.lat + b.lat) / 2;
      lng = (a.lng + b.lng) / 2;
      alt = ((a.alt || 0) + (b.alt || 0)) / 2;
    } else {
      // 末尾：沿最后一段方向外推一点，方便直接拖动
      const prev = i > 0 ? pts[i - 1] : a;
      lat = a.lat + (a.lat - prev.lat);
      lng = a.lng + (a.lng - prev.lng);
      alt = a.alt || 0;
    }
    try {
      const t = await api('POST', '/tracks/' + state.current.id + '/points/' + (i + 1),
                          { lat, lng, alt });
      state.current = t;
      state.selected = i + 1;
      drawTrack();
      msg('已在第 ' + (i + 1) + ' 个点后插入新点');
    } catch (e) { msg('插入失败：' + e.message, 'err'); }
  }

  // ---------- 导入 GPX / TCX ----------
  const IMPORT_MAX_BYTES = 10 * 1024 * 1024;

  async function importTrackFile(file) {
    if (!file) return;
    if (file.size > IMPORT_MAX_BYTES) {
      msg('导入失败：文件超过 10MB，已拒绝。', 'err');
      return;
    }

    msg('正在导入 ' + file.name + '…');
    let text;
    try {
      text = await file.text();
    } catch (e) {
      msg('读取文件失败：' + (e.message || e), 'err');
      return;
    }

    try {
      const t = await api('POST', '/import', { fileName: file.name, content: text });
      await refreshTracks();
      await loadTrack(t.id);
      fitView();
      msg('已导入「' + t.name + '」· ' + t.points.length + ' 点 · ' + fmtLen(t.lengthMeters));
    } catch (e) {
      msg('导入失败：' + e.message, 'err');
    }
  }

  // ---------- 顶栏操作 ----------
  async function newTrack() {
    try {
      const d = await api('POST', '/tracks', { name: '未命名路线', loop: true });
      await refreshTracks();
      await loadTrack(d.id);
      msg('已新建路线');
    } catch (e) { msg('新建失败：' + e.message, 'err'); }
  }

  async function saveTrack() {
    if (!state.current) { msg('没有可保存的路线', 'err'); return; }
    try {
      await api('PUT', '/tracks/' + state.current.id, state.current);
      state.dirty = false;
      refreshTracks();
      msg('已保存 ' + state.current.name);
    } catch (e) { msg('保存失败：' + e.message, 'err'); }
  }

  // ---------- 导出 GhostRun JSON ----------
  function downloadUrl(url, fallbackName) {
    const a = document.createElement('a');
    a.href = url;
    a.download = fallbackName;
    document.body.appendChild(a);
    a.click();
    document.body.removeChild(a);
  }

  function exportAllJson() {
    downloadUrl(API + '/tracks/export', 'ghostrun-tracks.json');
    msg('已导出全部路线（GhostRun JSON）');
  }

  function exportOneJson() {
    if (!state.current) { msg('没有可导出的路线', 'err'); return; }
    downloadUrl(API + '/tracks/' + encodeURIComponent(state.current.id) + '/export',
                'ghostrun-' + state.current.id + '.json');
    msg('已导出当前路线（GhostRun JSON）');
  }

  async function fitView() {
    if (!map || !state.current || !state.current.points.length) return;
    const path = state.current.points.map(p => [p.lng, p.lat]);
    map.setFitView([polyline].filter(Boolean), false, [60, 60, 60, 60]);
    msg('已适应窗口');
  }

  async function toggleLoop() {
    if (!state.current) return;
    state.current.loop = !state.current.loop;
    try {
      state.current = await api('PUT', '/tracks/' + state.current.id, state.current);
      drawTrack();
      refreshTracks();
      msg(state.current.loop ? '已设为闭环' : '已设为开放路线');
    } catch (e) { msg('更新失败：' + e.message, 'err'); }
  }

  // ---------- 地图初始化 ----------
  function initMap() {
    if (typeof window.AMapLoader === 'undefined') {
      setDot('dotMap', false, '脚本未加载');
      msg('高德地图脚本加载失败，检查网络', 'err');
      return;
    }

    window.AMapLoader.load({
      key: window.__amapKey,
      version: '2.0',
      plugins: ['AMap.Scale', 'AMap.ToolBar', 'AMap.MouseTool', 'AMap.PlaceSearch'],
    }).then(AMap => {
      map = new AMap.Map('map', {
        zoom: 16, viewMode: '2D',
        center: [117.027707, 36.667662],   // GCJ-02，济南
        resizeEnable: true,
      });

      // 搜索插件：city 传"全国"做跨城市大范围模糊匹配
      placeSearch = new AMap.PlaceSearch({
        city: '全国',
        citylimit: false,       // 不强制限制城市，允许跨城搜索
        pageSize: 20,
        pageIndex: 1,
        extensions: 'all',      // 返回地址、类型等完整信息
      });

      map.on('complete', () => {
        state.mapReady = true;
        setDot('dotMap', true, '就绪');
        msg('地图就绪 · 点击加点，滚轮缩放，右键平移');
        // 画已有轨迹
        if (state.current) drawTrack();
      });

      map.on('click', (e) => {
        // 点在搜索框/结果列表上时不加点（这些元素在地图之上）
        const el = document.elementFromPoint(e.pixel.getX(), e.pixel.getY());
        if (el && $('searchBox').contains(el)) return;
        if (state.mode !== 'draw') return;
        addPoint(e.lnglat.getLat(), e.lnglat.getLng());
      });

      map.on('mousemove', (e) => {
        $('coords').textContent =
          e.lnglat.getLat().toFixed(6) + ', ' + e.lnglat.getLng().toFixed(6);
      });

      map.on('zoomend', () => {
        $('sZoom').textContent = map.getZoom().toFixed(1);
      });

      // 右键平移：禁用地图默认右键菜单
      map.on('rightclick', (e) => {
        e && e.preventDefault && e.preventDefault();
      });
    }).catch(err => {
      setDot('dotMap', false, '初始化失败');
      msg('地图初始化失败：' + (err && err.message ? err.message : err), 'err');
    });
  }

  // ---------- 事件绑定 ----------
  function bind() {
    // 模式切换
    document.querySelectorAll('button[data-mode]').forEach(btn => {
      btn.addEventListener('click', () => {
        state.mode = btn.dataset.mode;
        document.querySelectorAll('button[data-mode]')
          .forEach(b => b.classList.toggle('on', b === btn));
        drawTrack();
        msg('模式：' + btn.textContent);
      });
    });

    $('btnNew').addEventListener('click', newTrack);
    $('btnSave').addEventListener('click', saveTrack);
    $('btnSaveAs').addEventListener('click', saveTrack);
    $('btnFit').addEventListener('click', fitView);
    $('btnLoop').addEventListener('click', toggleLoop);
    $('btnOpen').addEventListener('click', () => {
      const input = $('fileImport');
      input.value = '';   // 允许再次选择同一个文件
      input.click();
    });
    $('fileImport').addEventListener('change', (e) => {
      const file = e.target.files && e.target.files[0];
      importTrackFile(file);
    });

    // ---- 轨迹处理 ----
    $('btnSmooth').addEventListener('click', () => applyGeometry('smooth'));
    $('btnRound').addEventListener('click', () => applyGeometry('round'));
    $('btnDensify').addEventListener('click', () => applyGeometry('densify'));

    $('fRadius').addEventListener('input', () => {
      state.geo.radius = +$('fRadius').value;
      $('vRadius').textContent = state.geo.radius.toFixed(1) + ' m';
    });
    $('fStep').addEventListener('input', () => {
      state.geo.step = +$('fStep').value;
      $('vStep').textContent = state.geo.step + ' m';
    });

    $('btnDelPoint').addEventListener('click', () => {
      if (state.selected >= 0) deletePoint(state.selected);
    });

    $('btnApplyPoint').addEventListener('click', applyPointCoords);
    $('btnInsertPoint').addEventListener('click', insertPointAfter);
    // 坐标框回车直接应用
    $('pLat').addEventListener('keydown', (e) => { if (e.key === 'Enter') applyPointCoords(); });
    $('pLng').addEventListener('keydown', (e) => { if (e.key === 'Enter') applyPointCoords(); });

    // 导出 JSON
    $('btnExportAll').addEventListener('click', exportAllJson);
    $('btnExportOne').addEventListener('click', exportOneJson);

    // ---- 地址搜索 ----
    const searchInput = $('searchInput');
    const runSearch = () => doSearch(searchInput.value);

    $('searchBtn').addEventListener('click', runSearch);

    // 输入防抖：停顿 450ms 后自动搜索，避免每敲一个字就发请求
    let searchTimer = null;
    searchInput.addEventListener('input', () => {
      clearTimeout(searchTimer);
      const kw = searchInput.value.trim();
      if (kw.length < 2) { $('searchResults').classList.remove('show'); return; }
      searchTimer = setTimeout(() => doSearch(kw), 450);
    });

    searchInput.addEventListener('keydown', (e) => {
      if (e.key === 'Enter') {
        e.preventDefault();
        clearTimeout(searchTimer);
        runSearch();
      }
      // Esc 关闭结果列表，不打断输入
      if (e.key === 'Escape') { $('searchResults').classList.remove('show'); }
      e.stopPropagation();   // 防止触发全局快捷键（Ctrl+N 等）
    });

    // 点击结果列表外部时收起（但不影响地图交互）
    document.addEventListener('click', (e) => {
      const box = $('searchResults');
      if (!box.classList.contains('show')) return;
      if ($('searchBox').contains(e.target)) return;
      box.classList.remove('show');
    });
    $('btnClear').addEventListener('click', async () => {
      if (!state.current) return;
      if (!confirm('清空所有点？')) return;
      const t = state.current;
      for (let i = t.points.length - 1; i >= 0; i--) {
        try { await api('DELETE', '/tracks/' + t.id + '/points/' + i); } catch (_) {}
      }
      await loadTrack(t.id);
      refreshTracks();
      msg('已清空');
    });

    // 名称编辑
    $('fName').addEventListener('change', async () => {
      if (!state.current) return;
      state.current.name = $('fName').value || '未命名路线';
      try {
        await api('PUT', '/tracks/' + state.current.id, state.current);
        refreshTracks();
        msg('名称已更新');
      } catch (e) { msg('保存失败：' + e.message, 'err'); }
    });

    $('fLoop').addEventListener('change', toggleLoop);

    // 模拟参数：步频是第一性变量（v = cadence/60 × stride），
    // 所以调速度/步幅时步频保持不动，由步幅/速度互相推导。
    const syncFromCadence = () => {
      // 步频或步幅变了 → 重算速度
      state.sim.speed = +(state.sim.cadence / 60 * state.sim.stride).toFixed(3);
      $('fSpeed').value = state.sim.speed;
      $('vSpeed').textContent = state.sim.speed.toFixed(2) + ' m/s';
    };
    const syncFromSpeed = () => {
      // 速度变了 → 步频固定，调步幅；超出步幅范围时夹住再回算速度
      const stride = Math.min(1.3, Math.max(0.5, state.sim.speed / (state.sim.cadence / 60)));
      state.sim.stride = +stride.toFixed(2);
      $('fStride').value = state.sim.stride;
      $('vStride').textContent = state.sim.stride.toFixed(2) + ' m';
      state.sim.speed = +(state.sim.cadence / 60 * state.sim.stride).toFixed(3);
      $('fSpeed').value = state.sim.speed;
      $('vSpeed').textContent = state.sim.speed.toFixed(2) + ' m/s';
    };

    const syncCadenceView = () => {
      $('fCadence').value = state.sim.cadence;
      $('vCadence').textContent = state.sim.cadence + ' spm';
    };

    $('fSpeed').addEventListener('input', () => {
      state.sim.speed = +$('fSpeed').value;
      syncFromSpeed();
    });
    $('fCadence').addEventListener('input', () => {
      state.sim.cadence = +$('fCadence').value;
      syncCadenceView();
      syncFromCadence();
    });
    $('fStride').addEventListener('input', () => {
      state.sim.stride = +$('fStride').value;
      $('vStride').textContent = state.sim.stride.toFixed(2) + ' m';
      syncFromCadence();
    });
    $('fMaxSpeed').addEventListener('input', () => {
      state.sim.maxSpeed = +$('fMaxSpeed').value;
      $('vMaxSpeed').textContent = state.sim.maxSpeed <= 0 ? '不限' : state.sim.maxSpeed.toFixed(1) + ' m/s';
    });
    $('fLoops').addEventListener('input', () => {
      state.sim.loops = Math.max(1, +$('fLoops').value || 1);
    });

    // 键盘
    document.addEventListener('keydown', (e) => {
      if (e.target.tagName === 'INPUT') return;
      if (e.key === 'Delete' && state.selected >= 0) deletePoint(state.selected);
      if (e.key === 'Escape') { state.selected = -1; drawTrack(); }
      if ((e.ctrlKey || e.metaKey) && e.key === 's') { e.preventDefault(); saveTrack(); }
      if ((e.ctrlKey || e.metaKey) && e.key === 'n') { e.preventDefault(); newTrack(); }
    });
  }

  // ---------- 地址搜索 ----------
  /**
   * 触发搜索。
   *
   * 用高德 PlaceSearch 插件，city 传 "全国" 做大范围模糊匹配。
   * 不用 AutoComplete 的自动下拉——它会接管输入框、样式难控，
   * 而且和我们自己的结果列表冲突。
   */
  function doSearch(keyword) {
    const kw = (keyword || '').trim();
    if (!kw) { msg('请输入地址关键字', 'err'); return; }
    if (!map || !state.mapReady) { msg('地图未就绪，无法搜索', 'err'); return; }
    if (!placeSearch) { msg('搜索插件未加载', 'err'); return; }

    const btn = $('searchBtn');
    btn.disabled = true;
    btn.textContent = '搜索中…';
    msg('正在搜索「' + kw + '」…');

    placeSearch.search(kw, (status, result) => {
      btn.disabled = false;
      btn.textContent = '搜索';

      if (status !== 'complete' || !result.poiList) {
        const info = result && result.info ? result.info : status;
        showSearchResults(kw, []);
        msg('搜索失败：' + info, 'err');
        return;
      }

      const pois = result.poiList.pois || [];
      searchResults = pois;
      showSearchResults(kw, pois);

      if (!pois.length) {
        msg('没找到「' + kw + '」，换个关键词试试');
        return;
      }

      // 第一条直接定位，给即时反馈
      locatePoi(pois[0], 0);
      msg('找到 ' + pois.length + ' 个结果，已定位到「' + pois[0].name + '」');
    });
  }

  /** 把地图定位到某个 POI，并画上编号标记。 */
  function locatePoi(poi, index) {
    if (!map || !poi) return;
    const lng = +poi.location.lng;
    const lat = +poi.location.lat;
    if (!isFinite(lng) || !isFinite(lat)) return;

    clearSearchMarkers();

    // 主标记：大号编号
    const m = new AMap.Marker({
      map, position: [lng, lat],
      content: '<div style="background:#f1c40f;color:#12141a;width:26px;height:26px;' +
               'border-radius:50% 50% 50% 0;transform:rotate(-45deg);' +
               'display:flex;align-items:center;justify-content:center;' +
               'font:bold 13px sans-serif;box-shadow:0 2px 8px rgba(0,0,0,.5);">' +
               '<span style="transform:rotate(45deg)">' + (index + 1) + '</span></div>',
      offset: new AMap.Pixel(-13, -26),
      zIndex: 60,
      cursor: 'pointer',
    });
    m.on('click', () => {
      // 点标记：把 POI 坐标加进当前路线
      addPoint(lat, lng);
    });
    searchMarkers.push(m);

    // 信息窗体
    const info = new AMap.InfoWindow({
      content: '<div style="font:12.5px/1.6 \'Segoe UI\',\'Microsoft YaHei\',sans-serif;' +
               'max-width:260px;padding:2px 4px;">' +
               '<b style="font-size:13.5px">' + escapeHtml(poi.name) + '</b><br>' +
               '<span style="color:#666">' + escapeHtml(poi.address || '（无地址）') + '</span><br>' +
               '<span style="color:#999;font-size:11.5px">' +
               lat.toFixed(6) + ', ' + lng.toFixed(6) + '</span><br>' +
               '<span style="color:#4f8cff;font-size:11.5px">点击标记可加入当前路线</span></div>',
      offset: new AMap.Pixel(0, -32),
      closeWhenClickMap: true,
    });
    info.open(map, [lng, lat]);
    searchMarkers.push({ remove: () => info.close() });

    // 缩放到能看清的位置；城市级结果用较小缩放，POI 级用较大缩放
    const zoom = poi.level && poi.level <= 12 ? 12 : 16;
    map.setZoomAndCenter(zoom, [lng, lat], false, 600);
  }

  function clearSearchMarkers() {
    searchMarkers.forEach(m => { try { map && map.remove(m); } catch (_) {} });
    searchMarkers = [];
  }

  /** 渲染搜索结果列表。 */
  function showSearchResults(keyword, pois) {
    const box = $('searchResults');
    if (!pois.length) {
      box.innerHTML = '<div class="sr-empty">没有找到「' + escapeHtml(keyword) + '」</div>';
      box.classList.add('show');
      return;
    }

    // 高亮前先做正则转义，避免关键词里的 . * + 等字符被当成正则元字符
    const kwPattern = keyword ? escapeRegExp(keyword) : null;
    const items = pois.map((p, i) => {
      let name = escapeHtml(p.name || '');
      if (kwPattern) {
        try {
          name = name.replace(new RegExp(kwPattern, 'gi'), m => '<mark>' + m + '</mark>');
        } catch (_) { /* 正则构造失败就不高亮，不影响功能 */ }
      }
      return '<div class="sr-item" data-i="' + i + '">' +
        '<div class="sr-idx">' + (i + 1) + '</div>' +
        '<div class="sr-body">' +
          '<div class="sr-name">' + name + '</div>' +
          '<div class="sr-addr">' + escapeHtml(p.address || '') +
            (p.city ? ' · ' + escapeHtml(p.city) : '') + '</div>' +
        '</div>' +
        '<button class="sr-act" data-add="' + i + '">加点</button>' +
        '</div>';
    }).join('');

    box.innerHTML =
      '<div class="sr-head"><span>' + pois.length + ' 个结果 · 点击定位</span>' +
      '<button id="srClear">清除标记</button></div>' + items;
    box.classList.add('show');

    // 点整行 = 定位
    box.querySelectorAll('.sr-item').forEach(node => {
      node.addEventListener('click', (e) => {
        if (e.target.dataset && e.target.dataset.add !== undefined) return;
        const i = +node.dataset.i;
        locatePoi(searchResults[i], i);
        msg('已定位到「' + searchResults[i].name + '」');
      });
    });

    // 点「加点」= 把该 POI 加进当前路线
    box.querySelectorAll('.sr-act').forEach(btn => {
      btn.addEventListener('click', (e) => {
        e.stopPropagation();
        const i = +btn.dataset.add;
        const poi = searchResults[i];
        addPoint(+poi.location.lat, +poi.location.lng);
        btn.textContent = '已加';
        btn.disabled = true;
      });
    });

    const clearBtn = $('srClear');
    if (clearBtn) clearBtn.addEventListener('click', () => {
      clearSearchMarkers();
      box.classList.remove('show');
      msg('已清除搜索标记');
    });
  }

  function escapeRegExp(s) {
    return String(s).replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
  }

  // ---------- 轨迹处理（圆角 / 加密 / 平滑）----------
  /**
   * 调后端的几何处理接口。
   * @param op  densify | round | smooth
   */
  async function applyGeometry(op) {
    if (!state.current) { msg('先载入一条路线', 'err'); return; }
    if (state.current.points.length < 3) {
      msg('至少 3 个点才能处理拐角', 'err');
      return;
    }

    const g = state.geo;
    let body;
    if (op === 'densify') body = { stepMeters: g.step, keepOriginal: true };
    else if (op === 'round') body = { radiusMeters: g.radius, minAngleDeg: 45 };
    else body = { radiusMeters: g.radius, stepMeters: g.step };

    const btn = op === 'smooth' ? $('btnSmooth')
              : op === 'round' ? $('btnRound') : $('btnDensify');
    const label = op === 'densify' ? '加密'
                : op === 'round' ? '圆角' : '平滑';
    const orig = btn.textContent;
    btn.disabled = true;
    btn.textContent = '处理中…';

    try {
      const t = await api('POST',
        '/tracks/' + state.current.id + '/' + op, body);
      const meta = t._meta || {};
      state.current = t;
      state.selected = -1;
      drawTrack();
      refreshTracks();

      if (meta.before !== undefined) {
        msg(label + '完成：' + meta.before + ' → ' + meta.after + ' 点');
      } else {
        msg(label + '完成');
      }
    } catch (e) {
      msg(label + '失败：' + e.message, 'err');
    } finally {
      btn.disabled = false;
      btn.textContent = orig;
    }
  }
  async function boot() {
    bind();

    // 探测后端
    try {
      const h = await api('GET', '/health');
      setDot('dotApi', true, '已连接');
    } catch (e) {
      setDot('dotApi', false, '未连接');
      msg('后端未启动：' + e.message, 'err');
      return;
    }

    // 读配置
    try {
      const cfg = await api('GET', '/config');
      if (!cfg.mapReady) {
        setDot('dotMap', false, '未配置 Key');
        msg('未配置高德 Web Key，地图不可用（见 local.properties）', 'err');
      }
    } catch (_) { /* 忽略 */ }

    initMap();
    await refreshTracks();

    // 默认载入第一条，或示例
    if (state.tracks.length) {
      await loadTrack(state.tracks[0].id);
    } else {
      try {
        const demo = await api('GET', '/tracks/demo');
        state.current = demo;
        syncPanel();
        msg('已载入示例路线');
      } catch (e) {
        msg('初始化完成');
      }
    }
  }

  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', boot);
  } else {
    boot();
  }
})();
