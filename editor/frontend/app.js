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
    // 圈数（TrackProfile.loopCount）改过但还没保存：点操作的响应带的是落盘旧值，
    // 不做保护会把面板上的新圈数改回去。
    profileDirty: false,
    mapReady: false,
    // 路线加载代次 / 点序代次：异步操作在发起时记下，回包和出队时都要仍然相等（P1-13/P1-14）。
    loadVersion: 0,
    pointVersion: 0,
    // 模拟参数
    // jitterMeters / jitterSide 是「水平漂移（轨迹横向抖动）」：null / '' 表示路线不带这个字段，
    // App 端回退全局设置（与 core 的 TrackProfile 逐字段可空语义一致）。
    sim: { speed: 2.8, maxSpeed: 0, cadence: 172, stride: 0.85, loops: 1, jitterMeters: null, jitterSide: '' },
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
  let satelliteLayer = null; // 卫星图层（按需挂到地图上）
  let satelliteOn = false;   // 当前是否显示卫星影像
  let autoRefreshing = false;
  let lastTracksSig = '';

  const $ = (id) => document.getElementById(id);

  // ---------- 写操作串行化 ----------
  // 后端对每条路线加了锁，但「读整条 → 改 → 写整条」还需要前端按顺序发：
  // 连点地图时并发 POST 会各自基于同一份旧快照写入、互相覆盖（表现为丢点）。
  // 串成一条链后，每个操作都基于上一个响应回来之后的最新 state.current。
  let opChain = Promise.resolve();
  function enqueueOp(fn) {
    const run = opChain.then(fn);
    opChain = run.then(() => {}, () => {});
    return run;
  }

  function targetStillCurrent(targetId, loadVersion, pointVersion) {
    return targetRouteStillCurrent(targetId, loadVersion) && state.pointVersion === pointVersion;
  }

  function targetRouteStillCurrent(targetId, loadVersion) {
    return !!(state.current && state.current.id === targetId && state.loadVersion === loadVersion);
  }

  // 点操作 / 几何处理返回的是落盘快照，profile 也是当时的旧值。
  // 圈数、水平漂移等参数刚改过还没保存时保留本地值，否则响应一回就把面板改回旧值，
  // 用户随后点保存写进磁盘的仍是旧值（实测 1 圈改 5 圈后加点即复现）。
  // 用本地 profile 整体覆盖：包括「把字段删掉表示回退全局」的情况，
  // 只在对象上 Object.assign 合并会让服务端返回的旧字段重新冒出来。
  function adoptTrack(t) {
    if (!state.profileDirty || !state.current || !state.current.profile) return t;
    return Object.assign({}, t, { profile: state.current.profile });
  }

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
    if (window.__ghostrunToken) opt.headers['X-GhostRun-Token'] = window.__ghostrunToken;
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

  // ---------- 高德 Web Key 导入 ----------
  function setupAmapKey() {
    const mask = $('amapKeyMask');
    const keyInput = $('amapKeyInput');
    const secInput = $('amapSecInput');
    const open = async () => {
      try {
        const cfg = await api('GET', '/amap-config');
        keyInput.value = '';
        secInput.value = '';
        keyInput.placeholder = cfg.keyConfigured
          ? (cfg.keySuffix
            ? ('已配置（末四位 ' + cfg.keySuffix + '），重新输入可覆盖')
            : '已配置，重新输入可覆盖')
          : '请输入 Web 端 Key';
        secInput.placeholder = cfg.securityConfigured
          ? '已配置，重新输入可覆盖'
          : '请输入安全密钥';
      } catch (_) { /* 配置读不到也允许直接填 */ }
      mask.classList.add('open');
      keyInput.focus();
    };
    $('btnAmapKey').addEventListener('click', open);
    $('btnAmapCancel').addEventListener('click', () => mask.classList.remove('open'));
    mask.addEventListener('click', (e) => { if (e.target === mask) mask.classList.remove('open'); });
    $('btnAmapSave').addEventListener('click', async () => {
      const key = keyInput.value.trim();
      const sec = secInput.value.trim();
      if (!key || !sec) { msg('Key 和 securityJsCode 都不能为空', 'err'); return; }
      try {
        await api('PUT', '/amap-config', { key, securityCode: sec });
        location.reload();
      } catch (e) { msg('保存高德 Key 失败：' + e.message, 'err'); }
    });
  }

  // ---------- 日志查看与导出 ----------
  function setupLogs() {
    const mask = $('logMask');
    const tabDesktop = $('btnLogTabDesktop');
    const tabPhone = $('btnLogTabPhone');
    const phoneSelect = $('logPhoneSelect');
    const filterInput = $('logFilterInput');
    const metaEl = $('logMeta');
    const contentEl = $('logContent');
    const btnPullPhone = $('btnLogPullPhone');
    const btnClearPhone = $('btnLogClearPhone');
    const btnExport = $('btnLogExport');

    const logState = {
      tab: 'desktop',
      desktop: null,
      phoneLogs: [],
      selectedPhoneId: '',
      phoneContent: '',
      canRequestPhoneLogs: false,
    };

    const formatBytes = (n) => {
      if (!n || n < 1024) return (n || 0) + ' B';
      if (n < 1024 * 1024) return (n / 1024).toFixed(1) + ' KB';
      return (n / (1024 * 1024)).toFixed(2) + ' MB';
    };

    const renderView = () => {
      const isDesktop = logState.tab === 'desktop';
      tabDesktop.classList.toggle('on', isDesktop);
      tabPhone.classList.toggle('on', !isDesktop);
      phoneSelect.style.display = isDesktop ? 'none' : '';
      btnPullPhone.style.display = !isDesktop && logState.canRequestPhoneLogs ? '' : 'none';
      btnClearPhone.style.display = !isDesktop && logState.phoneLogs.length ? '' : 'none';

      const q = filterInput.value.trim().toLowerCase();
      let rawLines = [];
      if (isDesktop) {
        const d = logState.desktop;
        if (!d || !d.available) {
          metaEl.textContent = '桌面端暂无日志文件（仅启动器模式落盘）';
          contentEl.textContent = '';
          btnExport.disabled = true;
          return;
        }
        const truncNote = d.truncated ? `（仅显示最后 ${d.lines.length} / ${d.totalLines} 行，导出为完整日志）` : `（共 ${d.totalLines} 行）`;
        metaEl.textContent = `${d.fileName} · ${formatBytes(d.sizeBytes)} ${truncNote}`;
        rawLines = d.lines || [];
        btnExport.disabled = false;
      } else {
        if (!logState.phoneLogs.length) {
          metaEl.textContent = logState.canRequestPhoneLogs
            ? '暂无手机端日志，可点击「请求手机上传」或在手机端设置页发送日志'
            : '暂无手机端日志（请先打开手机连接并从手机端发送日志）';
          contentEl.textContent = '';
          btnExport.disabled = true;
          return;
        }
        const cur = logState.phoneLogs.find((x) => x.id === logState.selectedPhoneId) || logState.phoneLogs[0];
        const ts = cur.capturedAt ? new Date(cur.capturedAt).toLocaleString() : '';
        metaEl.textContent = `${cur.deviceName} (v${cur.appVersion}) · ${ts} · ${cur.lineCount} 行 · ${formatBytes(cur.sizeBytes)}`;
        rawLines = logState.phoneContent ? logState.phoneContent.split(/\r?\n/) : [];
        btnExport.disabled = false;
      }

      const shown = q ? rawLines.filter((line) => line.toLowerCase().includes(q)) : rawLines;
      contentEl.textContent = shown.join('\n');
      contentEl.scrollTop = contentEl.scrollHeight;
    };

    const loadPhoneDetail = async (id) => {
      if (!id) { logState.phoneContent = ''; renderView(); return; }
      try {
        const data = await api('GET', '/logs/phone/' + encodeURIComponent(id));
        logState.phoneContent = data.content || '';
      } catch (e) {
        logState.phoneContent = '读取手机日志失败：' + e.message;
      }
      renderView();
    };

    const refresh = async () => {
      metaEl.textContent = '加载中…';
      try {
        const data = await api('GET', '/logs');
        logState.desktop = data.desktop || null;
        logState.phoneLogs = data.phoneLogs || [];
        logState.canRequestPhoneLogs = !!data.canRequestPhoneLogs;
        tabPhone.textContent = logState.phoneLogs.length
          ? `手机端日志 (${logState.phoneLogs.length})`
          : '手机端日志';
        phoneSelect.innerHTML = '';
        logState.phoneLogs.forEach((m) => {
          const opt = document.createElement('option');
          opt.value = m.id;
          const timeStr = m.capturedAt ? new Date(m.capturedAt).toLocaleTimeString() : m.id;
          opt.textContent = `${m.deviceName} · ${timeStr} (${m.lineCount}行)`;
          phoneSelect.appendChild(opt);
        });
        if (logState.phoneLogs.length) {
          const exists = logState.phoneLogs.some((m) => m.id === logState.selectedPhoneId);
          if (!exists) logState.selectedPhoneId = logState.phoneLogs[0].id;
          phoneSelect.value = logState.selectedPhoneId;
          if (logState.tab === 'phone') {
            await loadPhoneDetail(logState.selectedPhoneId);
            return;
          }
        } else {
          logState.selectedPhoneId = '';
          logState.phoneContent = '';
        }
        renderView();
      } catch (e) {
        metaEl.textContent = '加载日志失败：' + e.message;
      }
    };

    $('btnLogs').addEventListener('click', () => {
      mask.classList.add('open');
      refresh();
    });
    $('btnLogClose').addEventListener('click', () => mask.classList.remove('open'));
    mask.addEventListener('click', (e) => { if (e.target === mask) mask.classList.remove('open'); });
    tabDesktop.addEventListener('click', () => {
      logState.tab = 'desktop';
      renderView();
    });
    tabPhone.addEventListener('click', async () => {
      logState.tab = 'phone';
      if (logState.selectedPhoneId && !logState.phoneContent) {
        await loadPhoneDetail(logState.selectedPhoneId);
      } else {
        renderView();
      }
    });
    phoneSelect.addEventListener('change', () => {
      logState.selectedPhoneId = phoneSelect.value;
      loadPhoneDetail(logState.selectedPhoneId);
    });
    filterInput.addEventListener('input', renderView);
    $('btnLogRefresh').addEventListener('click', refresh);

    btnPullPhone.addEventListener('click', async () => {
      try {
        const res = await api('POST', '/logs/phone/pull');
        if (res.triggered) {
          msg('已向手机发送日志上传请求，请稍后点刷新');
          setTimeout(() => { if (mask.classList.contains('open')) refresh(); }, 2500);
        } else {
          msg('当前没有已配对的手机在线', 'err');
        }
      } catch (e) {
        msg('请求手机日志失败：' + e.message, 'err');
      }
    });

    btnClearPhone.addEventListener('click', async () => {
      try {
        await api('DELETE', '/logs/phone');
        logState.phoneLogs = [];
        logState.selectedPhoneId = '';
        logState.phoneContent = '';
        await refresh();
        msg('已清空手机端日志归档');
      } catch (e) {
        msg('清空失败：' + e.message, 'err');
      }
    });

    $('btnLogCopy').addEventListener('click', async () => {
      const text = contentEl.textContent || '';
      if (!text) { msg('当前没有可复制的日志', 'err'); return; }
      try {
        await navigator.clipboard.writeText(text);
        msg('已复制当前日志内容');
      } catch (_) {
        msg('复制失败，请手动选中文本复制', 'err');
      }
    });

    btnExport.addEventListener('click', async () => {
      try {
        if (logState.tab === 'desktop') {
          const name = (logState.desktop && logState.desktop.fileName) || 'ghostrun-desktop.log';
          await downloadUrl(API + '/logs/desktop/export', name);
          msg('已导出桌面端日志');
        } else if (logState.selectedPhoneId) {
          await downloadUrl(
            API + '/logs/phone/' + encodeURIComponent(logState.selectedPhoneId) + '/export',
            'ghostrun-phone-' + logState.selectedPhoneId + '.log',
          );
          msg('已导出手机端日志');
        }
      } catch (e) {
        msg('导出日志失败：' + e.message, 'err');
      }
    });
  }

  // ---------- 路线列表 ----------
  async function refreshTracks() {
    try {
      const data = await api('GET', '/tracks');
      const tracks = data.tracks || [];
      state.tracks = tracks;
      lastTracksSig = JSON.stringify(tracks);
      renderTrackList();
      if (data.corrupt && data.corrupt.length) {
        msg('有 ' + data.corrupt.length + ' 个路线文件损坏，已跳过：' + data.corrupt.join('、'), 'err');
      }
    } catch (e) {
      $('trackList').innerHTML = '<div class="empty">加载失败：' + escapeHtml(e.message) + '</div>';
    }
  }

  async function autoRefreshTracks() {
    if (autoRefreshing || document.visibilityState !== 'visible') return;
    autoRefreshing = true;
    try {
      const data = await api('GET', '/tracks');
      const tracks = data.tracks || [];
      const sig = JSON.stringify(tracks);
      if (sig !== lastTracksSig) {
        lastTracksSig = sig;
        state.tracks = tracks;
        renderTrackList();
      }
    } catch (_) {
      // 后台轮询出错时静默忽略，保留当前列表
    } finally {
      autoRefreshing = false;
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
      const envAnchorCount = Number(t.envAnchorCount) || 0;
      return '<div class="track-item' + active + '" data-id="' + id + '">' +
        '<div class="t-name">' + escapeHtml(t.name) + '</div>' +
        '<div class="t-meta">' + (Number(t.pointCount) || 0) + ' 点 · ' + fmtLen(t.lengthMeters) +
          (envAnchorCount > 0 ? ' · 锚点 ' + envAnchorCount : '') + '</div>' +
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

  function renameTrack(id) {
    const item = state.tracks.find(t => t.id === id);
    const name = prompt('重命名路线', item ? item.name : '');
    if (name == null) return;
    const trimmed = name.trim();
    if (!trimmed) return;
    return enqueueOp(async () => {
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
    });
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
        state.profileDirty = false;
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
    const thisLoad = ++state.loadVersion;
    try {
      const t = await api('GET', '/tracks/' + encodeURIComponent(id));
      if (thisLoad !== state.loadVersion) return; // 更新的一次加载已经发出，旧响应作废
      state.current = t;
      state.selected = -1;
      state.dirty = false;
      state.profileDirty = false;
      state.pointVersion++;
      syncPanel();
      drawTrack();
      // 选中路线后把地图带到这条路线：首次加载时地图可能还没就绪，
      // 此时由 initMap 的 complete 回调补一次 fitView。
      fitView(true);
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

    // 圈数从路线自带的 profile 回填；没有 profile 的旧路线退回默认 1 圈。
    const profile = (t && t.profile) || {};
    const loops = profile.loopCount || 1;
    state.sim.loops = loops;
    $('fLoops').value = loops;

    // 水平漂移：profile 里没有这两个字段就是「跟随 App 全局」，输入框留空、不写值。
    const jitter = typeof profile.pathJitterMeters === 'number' ? profile.pathJitterMeters : null;
    state.sim.jitterMeters = jitter;
    $('fJitter').value = jitter == null ? '' : jitter;
    const jitterSide = profile.pathJitterSide || '';
    state.sim.jitterSide = jitterSide;
    $('fJitterSide').value = jitterSide;

    const pts = t ? t.points.length : 0;
    const len = t ? t.lengthMeters : 0;
    $('sPoints').textContent = pts;
    $('sLen').innerHTML = fmtLen(len).replace(/( km|m)$/, '<small>$1</small>');
    $('sEnv').textContent = t ? (Number(t.envAnchorCount) || 0) : 0;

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
    marker.on('dragend', () => {
      const c = marker.getCenter();
      const lat = c.getLat();
      const lng = c.getLng();
      const targetId = state.current && state.current.id;
      if (!targetId) return;
      const loadVersion = state.loadVersion;
      const pointVersion = state.pointVersion;
      enqueueOp(async () => {
        if (!targetStillCurrent(targetId, loadVersion, pointVersion) || index >= state.current.points.length) {
          msg('路线或点序已变化，请重新拖动', 'err');
          return;
        }
        const orig = state.current.points[index] || {};
        const p = { lat, lng, alt: orig.alt != null ? orig.alt : 0 };
        try {
          const t = await api('PUT', '/tracks/' + encodeURIComponent(targetId) + '/points/' + index, p);
          if (!targetStillCurrent(targetId, loadVersion, pointVersion)) return;
          state.current = adoptTrack(t);
          state.selected = index;
          drawTrack();
          msg('点 ' + (index + 1) + ' 已移动');
        } catch (e) { msg('移动失败：' + e.message, 'err'); }
      });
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

  function addPoint(lat, lng) {
    if (!state.current) { msg('先新建或载入一条路线', 'err'); return Promise.resolve(); }
    const targetId = state.current.id;
    const loadVersion = state.loadVersion;
    return enqueueOp(async () => {
      if (!targetRouteStillCurrent(targetId, loadVersion)) {
        msg('路线已切换，请重新添加点', 'err');
        return;
      }
      try {
        const t = await api('POST', '/tracks/' + encodeURIComponent(targetId) + '/points',
                            { lat, lng, alt: 0 });
        if (!targetRouteStillCurrent(targetId, loadVersion)) return;
        state.current = adoptTrack(t);
        state.pointVersion++;
        state.selected = t.points.length - 1;
        drawTrack();
        // 左侧列表的点数 / 长度要跟着刷新：以前只重画地图，
        // 侧边栏一直停在旧值，用户以为没加上。
        renderTrackList();
        msg('已添加第 ' + t.points.length + ' 个点');
      } catch (e) { msg('添加失败：' + e.message, 'err'); }
    });
  }

  function deletePoint(i) {
    if (!state.current) return Promise.resolve();
    const targetId = state.current.id;
    const loadVersion = state.loadVersion;
    const pointVersion = state.pointVersion;
    return enqueueOp(async () => {
      if (!targetStillCurrent(targetId, loadVersion, pointVersion)) {
        msg('路线已切换，请重新选择要删除的点', 'err');
        return;
      }
      // 排队期间前面的操作可能已经改了点序：下标越界就放弃，
      // 否则会把「删第 N 个点」变成「删另一个点」。
      if (i < 0 || i >= state.current.points.length) {
        msg('点序已变化，请重新选择要删除的点', 'err');
        return;
      }
      try {
        const t = await api('DELETE', '/tracks/' + encodeURIComponent(targetId) + '/points/' + i);
        if (!targetStillCurrent(targetId, loadVersion, pointVersion)) return;
        state.current = adoptTrack(t);
        state.pointVersion++;
        state.selected = -1;
        drawTrack();
        refreshTracks();
        msg('已删除第 ' + (i + 1) + ' 个点');
      } catch (e) { msg('删除失败：' + e.message, 'err'); }
    });
  }

  // 把面板输入的经纬度应用到选中点
  function applyPointCoords() {
    if (!state.current) { msg('先选中一条路线', 'err'); return; }
    const i = state.selected;
    if (i < 0) { msg('先在图上选中一个点', 'err'); return; }
    const lat = parseFloat($('pLat').value);
    const lng = parseFloat($('pLng').value);
    if (!isFinite(lat) || !isFinite(lng)) { msg('经纬度格式不对', 'err'); return; }
    if (Math.abs(lat) > 85 || Math.abs(lng) > 180) { msg('经纬度超出范围', 'err'); return; }
    const targetId = state.current.id;
    const loadVersion = state.loadVersion;
    const pointVersion = state.pointVersion;
    return enqueueOp(async () => {
      if (!targetStillCurrent(targetId, loadVersion, pointVersion) || i >= state.current.points.length) {
        msg('路线或点序已变化，请重新选择', 'err');
        return;
      }
      try {
        const orig = state.current.points[i] || { alt: 0 };
        const t = await api('PUT', '/tracks/' + encodeURIComponent(targetId) + '/points/' + i,
                            { lat, lng, alt: orig.alt != null ? orig.alt : 0 });
        if (!targetStillCurrent(targetId, loadVersion, pointVersion)) return;
        state.current = adoptTrack(t);
        state.selected = i;
        drawTrack();
        msg('已更新第 ' + (i + 1) + ' 个点坐标');
      } catch (e) { msg('更新失败：' + e.message, 'err'); }
    });
  }

  // 在选中点之后插入一个新点（初值取选中点与下一点的中点，末端则略作偏移）
  function insertPointAfter() {
    if (!state.current) { msg('先选中一条路线', 'err'); return; }
    const i = state.selected;
    if (i < 0) { msg('先在图上选中一个点', 'err'); return; }
    const targetId = state.current.id;
    const loadVersion = state.loadVersion;
    const pointVersion = state.pointVersion;
    return enqueueOp(async () => {
      if (!targetStillCurrent(targetId, loadVersion, pointVersion) || i >= state.current.points.length) {
        msg('点序已变化，请重新选择', 'err');
        return;
      }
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
        const t = await api('POST', '/tracks/' + encodeURIComponent(targetId) + '/points/' + (i + 1),
                            { lat, lng, alt });
        if (!targetStillCurrent(targetId, loadVersion, pointVersion)) return;
        state.current = adoptTrack(t);
        state.pointVersion++;
        state.selected = i + 1;
        drawTrack();
        msg('已在第 ' + (i + 1) + ' 个点后插入新点');
      } catch (e) { msg('插入失败：' + e.message, 'err'); }
    });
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

  /**
   * 把一条只存在于内存的路线落成真实路线。
   *
   * /tracks/demo 是即时生成的示例（id="demo"），磁盘上没有 demo.json，
   * 直接编辑会 404。落盘后返回带真实 id 的路线。
   */
  async function materializeTrack(track) {
    const created = await api('POST', '/tracks', { name: track.name, loop: !!track.loop });
    return api('PUT', '/tracks/' + encodeURIComponent(created.id),
      Object.assign({}, track, { id: created.id }));
  }

  /**
   * 另存为：新建一条路线并把当前点位、闭环与 profile 一起写进去。
   *
   * 以前这里绑的是 saveTrack（PUT 同 id），点「另存为」实际是覆盖当前路线，
   * 用户以为存了副本其实把原路线改掉了。
   */
  function saveTrackAs() {
    if (!state.current) { msg('没有可另存的路线', 'err'); return; }
    const name = prompt('另存为新路线名称', state.current.name + ' 副本');
    if (name == null || !name.trim()) return;
    return enqueueOp(async () => {
      try {
        // 必须在排队之后读 state.current：否则存的是排队前的旧快照。
        if (!state.current) { msg('没有可另存的路线', 'err'); return; }
        const created = await api('POST', '/tracks', {
          name: name.trim(),
          loop: !!state.current.loop,
        });
        const saved = await api('PUT', '/tracks/' + encodeURIComponent(created.id),
          Object.assign({}, state.current, { id: created.id, name: name.trim() }));
        state.current = saved;
        state.dirty = false;
        state.profileDirty = false;
        await refreshTracks();
        syncPanel();
        drawTrack();
        msg('已另存为「' + name.trim() + '」');
      } catch (e) { msg('另存为失败：' + e.message, 'err'); }
    });
  }

  function saveTrack() {
    if (!state.current) { msg('没有可保存的路线', 'err'); return; }
    return enqueueOp(async () => {
      if (!state.current) { msg('没有可保存的路线', 'err'); return; }
      try {
        // 必须在排队之后读 state.current：否则存的是排队前的旧快照，会把
        // 排在前面那次操作的结果覆盖掉。
        const t = await api('PUT', '/tracks/' + encodeURIComponent(state.current.id), state.current);
        state.current = t;
        state.dirty = false;
        state.profileDirty = false;
        refreshTracks();
        msg('已保存 ' + t.name);
      } catch (e) { msg('保存失败：' + e.message, 'err'); }
    });
  }

  // ---------- 导出 GhostRun JSON ----------
  async function downloadUrl(url, fallbackName) {
    const headers = {};
    if (window.__ghostrunToken) headers['X-GhostRun-Token'] = window.__ghostrunToken;
    const res = await fetch(url, { headers });
    if (!res.ok) {
      let errText = 'HTTP ' + res.status;
      try {
        const errJson = await res.json();
        if (errJson && errJson.error) errText = errJson.error;
      } catch (_) { /* 忽略非 JSON 响应体 */ }
      throw new Error(errText);
    }
    const blob = await res.blob();
    const objUrl = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = objUrl;
    a.download = fallbackName;
    document.body.appendChild(a);
    a.click();
    document.body.removeChild(a);
    setTimeout(() => URL.revokeObjectURL(objUrl), 10000);
  }

  async function exportAllJson() {
    try {
      const strip = $('chkStripEnv') && $('chkStripEnv').checked;
      await downloadUrl(API + '/tracks/export' + (strip ? '?stripEnv=1' : ''), 'ghostrun-tracks.json');
      msg(strip ? '已导出全部路线（GhostRun JSON，已剥离环境锚点）' : '已导出全部路线（GhostRun JSON）');
    } catch (e) {
      msg('导出全部路线失败：' + e.message, 'err');
    }
  }

  async function exportOneJson() {
    if (!state.current) { msg('没有可导出的路线', 'err'); return; }
    try {
      const strip = $('chkStripEnv') && $('chkStripEnv').checked;
      await downloadUrl(API + '/tracks/' + encodeURIComponent(state.current.id) + '/export' + (strip ? '?stripEnv=1' : ''),
                        'ghostrun-' + state.current.id + '.json');
      msg(strip ? '已导出当前路线（GhostRun JSON，已剥离环境锚点）' : '已导出当前路线（GhostRun JSON）');
    } catch (e) {
      msg('导出当前路线失败：' + e.message, 'err');
    }
  }

  async function fitView(silent) {
    if (!map || !state.mapReady || !state.current || !state.current.points.length) return;
    // 两个点以上用路线本身定视野；单点路线优先用顶点标记定位。
    const overlays = state.current.points.length === 1 && markers.length
      ? [markers[0]]
      : (polyline ? [polyline] : (markers.length ? [markers[0]] : []));
    if (!overlays.length) return;
    map.setFitView(overlays, false, [60, 60, 60, 60]);
    if (!silent) msg('已适应窗口');
  }

  function toggleLoop() {
    if (!state.current) return;
    return enqueueOp(async () => {
      if (!state.current) return;
      // 在排队之后才翻转，避免把「排队前的快照 + 新 loop」写回去
      const body = Object.assign({}, state.current, { loop: !state.current.loop });
      try {
        state.current = await api('PUT', '/tracks/' + encodeURIComponent(body.id), body);
        // body 里带着当前 profile，服务端已把圈数落盘，本地待保存标记可以清掉
        state.profileDirty = false;
        drawTrack();
        refreshTracks();
        msg(state.current.loop ? '已设为闭环' : '已设为开放路线');
      } catch (e) { msg('更新失败：' + e.message, 'err'); }
    });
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
        // 构造时就带上主题样式，避免首帧白底再切色
        mapStyle: currentTheme() === 'dark' ? 'amap://styles/dark' : 'amap://styles/whitesmoke',
      });
      satelliteLayer = new AMap.TileLayer.Satellite({ zIndex: 10 });
      applyMapStyle();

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
        msg('地图就绪 · 左键点击加点，左键拖动平移，滚轮缩放');
        // 底图样式必须等地图渲染完成后再套，提前 setMapStyle 会被忽略
        applyMapStyle();
        // 画已有轨迹；如果启动阶段已经载入路线，顺便把视野带过去
        if (state.current) {
          drawTrack();
          fitView(true);
        }
      });

      map.on('click', (e) => {
        // 点在搜索框/结果列表上时不加点（这些元素在地图之上）。
        // e.pixel 是相对 #map 容器的坐标，elementFromPoint 要的是视口坐标，
        // 必须加上容器的 getBoundingClientRect 偏移，否则判断点错元素。
        const rect = $('map').getBoundingClientRect();
        const el = document.elementFromPoint(
          rect.left + e.pixel.getX(),
          rect.top + e.pixel.getY(),
        );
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

      // 屏蔽地图默认右键菜单，避免编辑时误触
      map.on('rightclick', (e) => {
        e && e.preventDefault && e.preventDefault();
      });
    }).catch(err => {
      setDot('dotMap', false, '初始化失败');
      let detail = '';
      if (err && typeof err === 'object') {
        detail = err.message || err.info || err.type || '';
        if (!detail) {
          try { detail = JSON.stringify(err); } catch (_) { detail = String(err); }
        }
      } else {
        detail = String(err || 'unknown');
      }
      msg('地图初始化失败：' + detail, 'err');
    });
  }

  // ---------- 主题与地图样式 ----------
  const THEME_KEY = 'ghostrun.theme';

  const THEME_ICONS = {
    // 图标表示「当前主题」：深色显示月亮，浅色显示太阳
    dark: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><path d="M21 12.79A9 9 0 1 1 11.21 3 7 7 0 0 0 9.79 9.79z"/></svg>',
    light: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round"><circle cx="12" cy="12" r="4"/><path d="M12 2v2M12 20v2M4.93 4.93l1.41 1.41M17.66 17.66l1.41 1.41M2 12h2M20 12h2M6.34 17.66l-1.41 1.41M19.07 4.93l-1.41 1.41"/></svg>',
  };

  function currentTheme() {
    return document.documentElement.dataset.theme === 'light' ? 'light' : 'dark';
  }

  function applyMapStyle() {
    if (!map) return;
    // 卫星影像上不能再叠加暗色底图样式，否则影像会发灰
    if (satelliteOn) { map.setMapStyle('amap://styles/normal'); return; }
    map.setMapStyle(currentTheme() === 'dark' ? 'amap://styles/dark' : 'amap://styles/whitesmoke');
  }

  function applyTheme(theme, persist) {
    document.documentElement.dataset.theme = theme === 'light' ? 'light' : 'dark';
    const btn = $('btnTheme');
    if (btn) {
      const dark = currentTheme() === 'dark';
      btn.innerHTML = dark ? THEME_ICONS.dark : THEME_ICONS.light;
      btn.title = dark ? '当前深色，点击切换浅色' : '当前浅色，点击切换深色';
    }
    applyMapStyle();
    if (persist) {
      try { localStorage.setItem(THEME_KEY, currentTheme()); } catch (_) { /* 忽略 */ }
    }
  }

  function setSatellite(on) {
    satelliteOn = !!on;
    if (satelliteLayer) satelliteLayer.setMap(satelliteOn ? map : null);
    document.querySelectorAll('#mapLayers button').forEach(b => {
      b.classList.toggle('on', (b.dataset.layer === 'sat') === satelliteOn);
    });
    applyMapStyle();
  }

  // ---------- 事件绑定 ----------
  function bind() {
    // 主题：深色 / 浅色
    $('btnTheme').addEventListener('click', () => {
      applyTheme(currentTheme() === 'dark' ? 'light' : 'dark', true);
    });
    // 地图图层：标准 / 卫星
    document.querySelectorAll('#mapLayers button').forEach(btn => {
      btn.addEventListener('click', () => setSatellite(btn.dataset.layer === 'sat'));
    });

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
    $('btnSaveAs').addEventListener('click', saveTrackAs);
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
    $('btnClear').addEventListener('click', () => {
      if (!state.current) return;
      const targetId = state.current.id;
      const loadVersion = state.loadVersion;
      if (!confirm('清空所有点？')) return;
      // 一次调用清空：以前是逐点 DELETE（几千点 = 几千次全量读写），
      // 既会卡界面几分钟，中途失败又会被吞掉、留下半清空状态还提示「已清空」。
      enqueueOp(async () => {
        if (!targetRouteStillCurrent(targetId, loadVersion)) {
          msg('路线已切换，请重新执行清空', 'err');
          return;
        }
        try {
          const t = await api('DELETE', '/tracks/' + encodeURIComponent(targetId) + '/points');
          if (!targetRouteStillCurrent(targetId, loadVersion)) return;
          state.current = adoptTrack(t);
          state.pointVersion++;
          state.selected = -1;
          drawTrack();
          await refreshTracks();
          msg('已清空');
        } catch (e) { msg('清空失败：' + e.message, 'err'); }
      });
    });

    // 名称编辑
    $('fName').addEventListener('change', () => {
      if (!state.current) return;
      const name = $('fName').value || '未命名路线';
      enqueueOp(async () => {
        if (!state.current) return;
        const body = Object.assign({}, state.current, { name });
        try {
          state.current = await api('PUT', '/tracks/' + encodeURIComponent(body.id), body);
          // body 里带着当前 profile，名称与圈数一起落盘
          state.profileDirty = false;
          refreshTracks();
          msg('名称已更新');
        } catch (e) { msg('保存失败：' + e.message, 'err'); }
      });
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
      // 圈数是 TrackProfile 里唯一前端能承载的字段，必须落到 state.current.profile
      // 才会随路线存盘；只改 state.sim 的话保存后刷新就丢了。
      if (state.current) {
        state.current.profile = Object.assign({}, state.current.profile, {
          loopCount: state.sim.loops,
        });
        state.dirty = true;
        // 标记「圈数待保存」：期间的点操作响应不能把 profile 覆盖回旧值
        state.profileDirty = true;
      }
    });

    // 水平漂移（轨迹横向抖动）：幅度 pathJitterMeters + 方向 pathJitterSide。
    // 留空 = 该字段不写进 profile，App 端逐字段回退全局设置；写了才随路线下发。
    const applyJitterToProfile = () => {
      if (!state.current) return;
      const profile = Object.assign({}, state.current.profile);
      if (state.sim.jitterMeters == null) delete profile.pathJitterMeters;
      else profile.pathJitterMeters = state.sim.jitterMeters;
      if (!state.sim.jitterSide) delete profile.pathJitterSide;
      else profile.pathJitterSide = state.sim.jitterSide;
      state.current.profile = profile;
      state.dirty = true;
      // 与圈数同理：漂移参数也要标记「待保存」，否则随后加点返回的落盘快照
      // 会把 state.current.profile 整个换回旧值，保存时写进磁盘的就是旧参数。
      state.profileDirty = true;
    };

    $('fJitter').addEventListener('input', () => {
      const raw = $('fJitter').value.trim();
      if (raw === '') {
        state.sim.jitterMeters = null;
      } else {
        const v = Number(raw);
        if (!isFinite(v)) {
          msg('水平漂移幅度不是数字', 'err');
          return;
        }
        // core 的 TrackProfile 只认「有限且 >= 0」，负数在 App 端会被整项判无效并悄悄回退全局，
        // 这里直接夹到 0，别让用户以为写进去了。
        if (v < 0) msg('水平漂移幅度不能为负数，已按 0 处理', 'err');
        state.sim.jitterMeters = Math.max(0, v);
      }
      applyJitterToProfile();
    });

    $('fJitterSide').addEventListener('change', () => {
      state.sim.jitterSide = $('fJitterSide').value;
      applyJitterToProfile();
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

  // ---------- 自绘右键菜单 ----------
  const CTX_ICONS = {
    cut: '<svg viewBox="0 0 24 24"><path d="M9.64 7.64c.23-.5.36-1.05.36-1.64a4 4 0 1 0-4 4c.59 0 1.14-.13 1.64-.36L10 12l-2.36 2.36A4 4 0 1 0 9.64 16.36L12 14l6 6h3v-.75L9.64 7.64zM6 8a2 2 0 1 1 0-4 2 2 0 0 1 0 4zm0 12a2 2 0 1 1 0-4 2 2 0 0 1 0 4zm6-7a1 1 0 1 1 0 2 1 1 0 0 1 0-2zm6 7h3v-.75l-3.75-3.75-1.5 1.5L18 20z" fill="currentColor"/></svg>',
    copy: '<svg viewBox="0 0 24 24"><path d="M16 1H4a2 2 0 0 0-2 2v14h2V3h12V1zm3 4H8a2 2 0 0 0-2 2v14a2 2 0 0 0 2 2h11a2 2 0 0 0 2-2V7a2 2 0 0 0-2-2zm0 16H8V7h11v14z" fill="currentColor"/></svg>',
    paste: '<svg viewBox="0 0 24 24"><path d="M19 2h-4.18C14.4.62 13.32 0 12 0s-2.4.62-2.82 2H5a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h14a2 2 0 0 0 2-2V4a2 2 0 0 0-2-2zm-7 0a1 1 0 1 1 0 2 1 1 0 0 1 0-2zm7 18H5V4h2v3h10V4h2v16z" fill="currentColor"/></svg>',
    select: '<svg viewBox="0 0 24 24"><path d="M3 5h2V3c-1.1 0-2 .9-2 2zm0 8h2v-2H3v2zm4 8h2v-2H7v2zM3 9h2V7H3v2zm10-6h-2v2h2V3zm6 0v2h2c0-1.1-.9-2-2-2zM17 21h2c1.1 0 2-.9 2-2h-2v2zM3 21h2v-2H3v2zm0-4h2v-2H3v2zm10 4h2v-2h-2v2zm6-4v2h2c0-1.1-.9-2-2-2zm0-6h2V7h-2v2z" fill="currentColor"/></svg>',
    open: '<svg viewBox="0 0 24 24"><path d="M10 4H4c-1.1 0-2 .9-2 2v12c0 1.1.9 2 2 2h16c1.1 0 2-.9 2-2V8c0-1.1-.9-2-2-2h-8l-2-2z" fill="currentColor"/></svg>',
    rename: '<svg viewBox="0 0 24 24"><path d="M3 17.25V21h3.75L17.81 9.94l-3.75-3.75L3 17.25zM20.71 7.04a1 1 0 0 0 0-1.41l-2.34-2.34a1 1 0 0 0-1.41 0l-1.83 1.83 3.75 3.75 1.83-1.83z" fill="currentColor"/></svg>',
    delete: '<svg viewBox="0 0 24 24"><path d="M6 19a2 2 0 0 0 2 2h8a2 2 0 0 0 2-2V7H6v12zM19 4h-3.5l-1-1h-5l-1 1H5v2h14V4z" fill="currentColor"/></svg>',
  };

  function initContextMenu() {
    const menu = $('ctxMenu');
    if (!menu) return;

    const hide = () => { menu.hidden = true; menu.innerHTML = ''; };

    function hasSelection(el) {
      if (typeof el.selectionStart === 'number') return el.selectionEnd > el.selectionStart;
      const s = window.getSelection();
      return !!(s && s.toString().length);
    }

    function selectAll(el) {
      if (typeof el.select === 'function' && typeof el.selectionStart === 'number') {
        el.select();
      } else {
        const range = document.createRange();
        range.selectNodeContents(el);
        const s = window.getSelection();
        s.removeAllRanges();
        s.addRange(range);
      }
    }

    async function pasteInto(el) {
      el.focus();
      try { if (document.execCommand('paste')) return; } catch (_) { /* 继续走剪贴板 API */ }
      try {
        const text = await navigator.clipboard.readText();
        if (typeof el.selectionStart === 'number') {
          const start = el.selectionStart;
          const end = el.selectionEnd;
          el.value = el.value.slice(0, start) + text + el.value.slice(end);
          el.selectionStart = el.selectionEnd = start + text.length;
        } else {
          document.execCommand('insertText', false, text);
        }
        el.dispatchEvent(new Event('input', { bubbles: true }));
      } catch (e) {
        msg('当前环境不允许直接读取剪贴板，请按 Ctrl+V', 'err');
      }
    }

    function show(x, y, items) {
      menu.innerHTML = items.map((it, i) => {
        if (it.sep) return '<div class="ctx-sep"></div>';
        return '<button class="ctx-item' + (it.danger ? ' danger' : '') + '"' +
          (it.disabled ? ' disabled' : '') + ' data-i="' + i + '">' +
          '<span class="ctx-ico">' + (CTX_ICONS[it.icon] || '') + '</span>' +
          '<span class="ctx-label">' + escapeHtml(it.label) + '</span>' +
          (it.kbd ? '<span class="ctx-kbd">' + escapeHtml(it.kbd) + '</span>' : '') +
          '</button>';
      }).join('');
      menu.hidden = false;
      menu.style.left = '0px';
      menu.style.top = '0px';
      const r = menu.getBoundingClientRect();
      const pad = 8;
      menu.style.left = Math.max(pad, Math.min(x, innerWidth - r.width - pad)) + 'px';
      menu.style.top = Math.max(pad, Math.min(y, innerHeight - r.height - pad)) + 'px';

      menu.querySelectorAll('.ctx-item').forEach(btn => {
        btn.addEventListener('click', (e) => {
          e.stopPropagation();
          const it = items[+btn.dataset.i];
          if (!it || it.disabled) return;
          hide();
          if (it.run) it.run();
        });
      });
    }

    document.addEventListener('contextmenu', (e) => {
      const editable = e.target.closest('input, textarea, [contenteditable="true"]');
      const track = e.target.closest('.track-item');
      e.preventDefault();
      if (!editable && !track) { hide(); return; }

      const x = e.clientX;
      const y = e.clientY;

      if (editable) {
        const sel = hasSelection(editable);
        show(x, y, [
          { icon: 'cut', label: '剪切', kbd: 'Ctrl+X', disabled: !sel,
            run: () => { editable.focus(); try { document.execCommand('cut'); } catch (_) {} } },
          { icon: 'copy', label: '复制', kbd: 'Ctrl+C', disabled: !sel,
            run: () => { editable.focus(); try { document.execCommand('copy'); } catch (_) {} } },
          { icon: 'paste', label: '粘贴', kbd: 'Ctrl+V', run: () => pasteInto(editable) },
          { sep: true },
          { icon: 'select', label: '全选', kbd: 'Ctrl+A', run: () => selectAll(editable) },
        ]);
        return;
      }

      const id = track.dataset.id;
      const item = state.tracks.find(t => t.id === id);
      show(x, y, [
        { icon: 'open', label: '载入这条路线', run: () => loadTrack(id) },
        { icon: 'rename', label: '重命名…', run: () => renameTrack(id) },
        { sep: true },
        { icon: 'delete', label: '删除「' + (item ? item.name : '这条路') + '」…', danger: true, run: () => deleteTrack(id) },
      ]);
    });

    document.addEventListener('click', hide);
    document.addEventListener('scroll', hide, true);
    window.addEventListener('resize', hide);
    document.addEventListener('keydown', (e) => { if (e.key === 'Escape') hide(); });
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
    // 列表里混着两种东西：AMap 覆盖物（Marker）和包了一层 { remove: () => info.close() } 的
    // InfoWindow 代理。map.remove() 只认覆盖物，对后者无效——旧弹窗永远关不掉，
    // 搜索几次后地图上会堆一排。逐个按能力分派。
    searchMarkers.forEach(m => {
      try {
        if (!m) return;
        if (typeof m.close === 'function') m.close();
        else if (typeof m.remove === 'function') m.remove();
        else if (map) map.remove(m);
      } catch (_) {}
    });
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

    // 先在原始文本分段后再逐段 escapeHtml，既防 XSS 又避免破坏 &amp; 等 HTML 实体
    const kwPattern = keyword ? escapeRegExp(keyword) : null;
    const items = pois.map((p, i) => {
      const rawName = String(p.name || '');
      let name = escapeHtml(rawName);
      if (kwPattern) {
        try {
          const splitRe = new RegExp('(' + kwPattern + ')', 'gi');
          name = rawName.split(splitRe).map((part, idx) =>
            idx % 2 === 1 ? '<mark>' + escapeHtml(part) + '</mark>' : escapeHtml(part)
          ).join('');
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
      '<div class="sr-head"><span>' + (Number(pois.length) || 0) + ' 个结果 · 点击定位</span>' +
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
    // 在用户点击时就绑定目标：排队/await 期间可能切到别的路线（P1-14）。
    const targetId = state.current.id;
    const loadVersion = state.loadVersion;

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

    return enqueueOp(async () => {
      if (!targetRouteStillCurrent(targetId, loadVersion)) {
        btn.disabled = false; btn.textContent = orig
        msg('路线或点序已变化，请重新执行' + label, 'err')
        return
      }
      try {
        const t = await api('POST',
          '/tracks/' + encodeURIComponent(targetId) + '/' + op, body);
        if (!targetRouteStillCurrent(targetId, loadVersion)) return;
        const meta = t._meta || {};
        state.current = adoptTrack(t);
        state.pointVersion++;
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
    });
  }
  async function boot() {
    let savedTheme = 'dark';
    try { savedTheme = localStorage.getItem(THEME_KEY) || 'dark'; } catch (_) { /* 忽略 */ }
    // 支持启动器 / 书签直接带 ?theme=light|dark 打开
    try {
      const urlTheme = new URLSearchParams(location.search).get('theme');
      if (urlTheme === 'light' || urlTheme === 'dark') savedTheme = urlTheme;
    } catch (_) { /* 忽略 */ }
    applyTheme(savedTheme, false);
    bind();
    initContextMenu();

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
    setupAmapKey();
    setupLogs();
    await refreshTracks();

    // 默认载入第一条，或示例
    if (state.tracks.length) {
      await loadTrack(state.tracks[0].id);
    } else {
      try {
        const demo = await api('GET', '/tracks/demo');
        // 示例的 id 是 "demo"，磁盘上没有这个文件。必须先落成真实路线，
        // 否则用户一加 / 改 / 平滑 / 保存就会吃 404「track demo not found」。
        state.current = await materializeTrack(demo);
        state.profileDirty = false;
        await refreshTracks();
        syncPanel();
        msg('已载入示例路线');
      } catch (e) {
        msg('初始化完成');
      }
    }

    window.addEventListener('focus', autoRefreshTracks);
    document.addEventListener('visibilitychange', autoRefreshTracks);
    setInterval(autoRefreshTracks, 8000);
  }

  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', boot);
  } else {
    boot();
  }
})();
