/*
 * GhostRun 编辑器 · 英文界面层
 *
 * 设计取舍：前端是纯中文写死的单页应用（index.html + app.js，两百多条文案）。
 * 这层不改业务代码，只在渲染后把中文文本节点 / title / placeholder 换成英文：
 *  1. 语言来自 `?lang=en`（启动器打开编辑器时带上），其次 localStorage，最后 navigator.language；
 *  2. 中文是源语言，`lang=zh` 时整层直接不启用，零开销、零风险；
 *  3. MutationObserver 监听后续渲染（列表、提示条、右键菜单），只处理含中文的节点，
 *     翻完的英文不再带 CJK，不会自激循环；
 *  4. 覆盖不到的长句保持原样，宁可不翻也不翻一半。
 */
(function () {
  'use strict';

  const CJK = /[\u4e00-\u9fff]/;
  const params = new URLSearchParams(location.search);
  const stored = (() => {
    try { return localStorage.getItem('ghostrun.lang'); } catch (_) { return null; }
  })();
  const sys = (navigator.language || 'zh').toLowerCase().startsWith('zh') ? 'zh' : 'en';
  const lang = (params.get('lang') || stored || sys) === 'en' ? 'en' : 'zh';
  try { localStorage.setItem('ghostrun.lang', lang); } catch (_) { /* 忽略 */ }

  window.__ghostrunLang = lang;
  if (lang !== 'en') return;

  document.documentElement.lang = 'en';

  // ---------- 静态文案：整段精确匹配 ----------
  const EXACT = {
    // 顶栏
    '路线编辑器': 'Route Editor',
    '新建': 'New',
    '导入 GPX / TCX': 'Import GPX / TCX',
    '高德 Key': 'AMap key',
    '保存': 'Save',
    '另存为': 'Save as',
    '导出全部': 'Export all',
    '导出当前': 'Export current',
    '适应窗口': 'Fit view',
    '闭环': 'Loop',
    '平滑轨迹': 'Smooth',
    '圆角': 'Round',
    '加密': 'Densify',
    '模式': 'Mode',
    '绘制': 'Draw',
    '移动': 'Move',
    '删除': 'Delete',
    '日志': 'Logs',
    // 日志弹窗
    '运行日志': 'Runtime logs',
    '桌面端日志': 'Desktop log',
    '手机端日志': 'Phone logs',
    '刷新': 'Refresh',
    '请求手机上传': 'Request phone log',
    '清空手机日志': 'Clear phone logs',
    '复制': 'Copy',
    '导出 .log': 'Export .log',
    '关闭': 'Close',
    // 左侧列表
    '路线': 'Routes',
    '加载中…': 'Loading…',
    '还没有路线': 'No routes yet',
    '点「新建」或「导入」': 'Use “New” or “Import”',
    // 地图
    '标准': 'Standard',
    '卫星': 'Satellite',
    '搜索': 'Search',
    '连接后端中…': 'Connecting to backend…',
    '就绪': 'Ready',
    '起': 'Start',
    '终': 'End',
    '起/终': 'Start/End',
    '点击标记可加入当前路线': 'Click a marker to add it to the current route',
    '清除标记': 'Clear markers',
    '加点': 'Add',
    '已加': 'Added',
    // 右侧面板
    '名称': 'Name',
    '统计': 'Stats',
    '点数': 'Points',
    '长度': 'Length',
    '选中点': 'Selected',
    '缩放': 'Zoom',
    '模拟参数': 'Simulation',
    '速度': 'Speed',
    '速度上限': 'Max speed',
    '不限': 'Unlimited',
    '步频': 'Cadence',
    '步幅': 'Stride',
    '圈数': 'Loops',
    '圈': 'laps',
    '水平漂移': 'Lateral drift',
    '漂移方向': 'Drift side',
    '跟随全局': 'Follow app default',
    '双向': 'Both sides',
    '只偏左': 'Left only',
    '只偏右': 'Right only',
    '轨迹处理': 'Track processing',
    '圆角半径': 'Corner radius',
    '加密间距': 'Spacing',
    '纬度': 'Latitude',
    '经度': 'Longitude',
    '应用坐标': 'Apply',
    '在其后插点': 'Insert after',
    '删除此点': 'Delete point',
    '清空路线': 'Clear route',
    // 步频 / 平滑说明
    '以步频为基准': 'Cadence is the primary variable',
    '：速度 = 步频 ÷ 60 × 步幅。': ': speed = cadence / 60 × stride.',
    '调速度时会自动调步幅，调步幅时会自动调速度，步频保持不变。': 'Changing speed adjusts stride, and vice versa; cadence stays fixed.',
    '是轨迹横向抖动幅度，留空 = 不写进路线、跟随 App 全局设置，填了才随路线下发。':
      'is the lateral track jitter amplitude. Leave it empty to keep the route without this field and follow the app default; fill it in to ship it with the route.',
    ' = 圆角 + 加密，一步把直角拐弯变成贴地的弧线。': ' = rounding + densifying: turn sharp corners into smooth arcs in one step.',
    '只想磨圆拐角用': 'Use ',
    '；只想让路径点更密集（非文件加密）用': ' for corners only, ',
    '。': '.',
    // 高德 Key 弹窗
    '导入高德 Web Key': 'Import AMap Web key',
    '在高德控制台创建「Web 端（JS API）」应用，填入 Key 与安全密钥。保存后编辑器会写入本地配置并重载页面，不需重新构建。':
      'Create a Web (JS API) app in the AMap console, then fill in the key and security code. Saving writes the local config and reloads the page — no rebuild needed.',
    '请输入 Web 端 Key': 'Enter the Web JS API key',
    '请输入安全密钥': 'Enter the security code',
    '已配置，重新输入可覆盖': 'Configured — type to replace',
    '取消': 'Cancel',
    '保存并重载': 'Save & reload',
    // 底栏
    '后端': 'Backend',
    '地图': 'Map',
    // 右键菜单
    '剪切': 'Cut',
    '复制': 'Copy',
    '粘贴': 'Paste',
    '全选': 'Select all',
    '载入这条路线': 'Load this route',
    '重命名…': 'Rename…',
    '重命名': 'Rename',
    '这条路': 'this route',
    '（无地址）': '(no address)',
    // 其它
    '未命名路线': 'Untitled route',
    '重命名路线': 'Rename route',
    '处理中…': 'Processing…',
    '搜索中…': 'Searching…',
    '复制成功': 'Copied',
    '—': '—'
  };

  // ---------- 属性：title / placeholder / aria-label ----------
  const ATTRS = {
    '新建空白路线': 'New blank route',
    '从 GPX / TCX 文件导入路线': 'Import a route from a GPX / TCX file',
    '导入或修改高德 Web Key': 'Import or edit the AMap Web key',
    '保存当前路线': 'Save the current route',
    '导出全部路线为 GhostRun JSON（可与 App 互通）': 'Export all routes as GhostRun JSON (compatible with the app)',
    '导出当前路线为 GhostRun JSON': 'Export the current route as GhostRun JSON',
    '把轨迹装进视野': 'Fit the track into view',
    '闭合/开放路线': 'Toggle closed / open route',
    '圆角化 + 插值加密一步到位': 'Round corners and densify in one step',
    '只把尖角改成圆角': 'Round sharp corners only',
    '沿路线自动多加几个点，让路径更细腻（非文件加密）': 'Densify at a fixed interval',
    '切换深色 / 浅色主题': 'Toggle dark / light theme',
    '切换主题': 'Toggle theme',
    '标准地图': 'Standard map',
    '卫星影像': 'Satellite imagery',
    '搜索地址，如：北京大学 / 济南市历下区 / 天安门': 'Search an address, e.g. Peking University / Jinan Lixia District / Tiananmen',
    '如 36.667662': 'e.g. 36.667662',
    '如 117.027707': 'e.g. 117.027707',
    '输入后按 Enter 应用': 'Press Enter to apply',
    '在选中点之后插入一个新点（取相邻两点中点）': 'Insert a point after the selected one (midpoint of its neighbours)',
    '把输入的经纬度应用到选中点': 'Apply the entered coordinates to the selected point',
    '请输入 Web 端 Key': 'Enter the Web JS API key',
    '请输入安全密钥': 'Enter the security code',
    '已配置，重新输入可覆盖': 'Configured — type to replace',
    '重命名': 'Rename',
    '删除': 'Delete',
    '不适用': 'N/A'
  };

  // ---------- 动态消息：整段正则 ----------
  const PATTERNS = [
    [/^已配置（末四位 (.+)），重新输入可覆盖$/, 'Configured (last 4: $1) — type to replace'],
    [/^Key 和 securityJsCode 都不能为空$/, 'Key and securityJsCode are both required'],
    [/^保存高德 Key 失败：(.+)$/, 'Failed to save the AMap key: $1'],
    [/^已重命名为「(.+)」$/, 'Renamed to “$1”'],
    [/^重命名失败：(.+)$/, 'Rename failed: $1'],
    [/^已删除路线「(.+)」$/, 'Deleted route “$1”'],
    [/^已删除路线$/, 'Route deleted'],
    [/^删除失败：(.+)$/, 'Delete failed: $1'],
    [/^已载入 (.+)$/, 'Loaded $1'],
    [/^载入失败：(.+)$/, 'Load failed: $1'],
    [/^点 (\d+) 已移动$/, 'Point $1 moved'],
    [/^移动失败：(.+)$/, 'Move failed: $1'],
    [/^选中第 (\d+) 个点$/, 'Selected point $1'],
    [/^先新建或载入一条路线$/, 'Create or load a route first'],
    [/^已添加第 (\d+) 个点$/, 'Added point $1'],
    [/^添加失败：(.+)$/, 'Add failed: $1'],
    [/^已删除第 (\d+) 个点$/, 'Deleted point $1'],
    [/^先选中一条路线$/, 'Select a route first'],
    [/^先在图上选中一个点$/, 'Select a point on the map first'],
    [/^经纬度格式不对$/, 'Invalid coordinate format'],
    [/^经纬度超出范围$/, 'Coordinates out of range'],
    [/^已更新第 (\d+) 个点坐标$/, 'Updated coordinates of point $1'],
    [/^更新失败：(.+)$/, 'Update failed: $1'],
    [/^已在第 (\d+) 个点后插入新点$/, 'Inserted a new point after point $1'],
    [/^插入失败：(.+)$/, 'Insert failed: $1'],
    [/^导入失败：文件超过 10MB，已拒绝。$/, 'Import failed: the file exceeds 10 MB'],
    [/^正在导入 (.+)…$/, 'Importing $1…'],
    [/^读取文件失败：(.+)$/, 'Failed to read the file: $1'],
    [/^已导入「(.+)」· (\d+) 点 · (.+)$/, 'Imported “$1” · $2 points · $3'],
    [/^导入失败：(.+)$/, 'Import failed: $1'],
    [/^已新建路线$/, 'Route created'],
    [/^新建失败：(.+)$/, 'Create failed: $1'],
    [/^没有可保存的路线$/, 'No route to save'],
    [/^已保存 (.+)$/, 'Saved $1'],
    [/^保存失败：(.+)$/, 'Save failed: $1'],
    [/^已导出全部路线（GhostRun JSON）$/, 'Exported all routes (GhostRun JSON)'],
    [/^没有可导出的路线$/, 'No route to export'],
    [/^已导出当前路线（GhostRun JSON）$/, 'Exported the current route (GhostRun JSON)'],
    [/^已适应窗口$/, 'Zoomed to fit'],
    [/^已设为闭环$/, 'Route set to closed loop'],
    [/^已设为开放路线$/, 'Route set to open'],
    [/^高德地图脚本加载失败，检查网络$/, 'AMap script failed to load — check your network'],
    [/^地图就绪 · 左键点击加点，左键拖动平移，滚轮缩放$/, 'Map ready · left-click to add points, left-drag to pan, scroll to zoom'],
    [/^地图初始化失败：(.+)$/, 'Map initialization failed: $1'],
    [/^模式：(.+)$/, 'Mode: $1'],
    [/^清空所有点？$/, 'Clear all points?'],
    [/^删除路线「(.+)」？此操作不可撤销。$/, 'Delete route “$1”? This cannot be undone.'],
    [/^已清空$/, 'Cleared'],
    [/^名称已更新$/, 'Name updated'],
    [/^当前环境不允许直接读取剪贴板，请按 Ctrl\+V$/, 'Clipboard access is blocked here — press Ctrl+V'],
    [/^请输入地址关键字$/, 'Enter a search keyword'],
    [/^地图未就绪，无法搜索$/, 'Map not ready — cannot search'],
    [/^搜索插件未加载$/, 'Search plugin not loaded'],
    [/^正在搜索「(.+)」…$/, 'Searching “$1”…'],
    [/^搜索失败：(.+)$/, 'Search failed: $1'],
    [/^没找到「(.+)」，换个关键词试试$/, 'No results for “$1” — try another keyword'],
    [/^找到 (\d+) 个结果，已定位到「(.+)」$/, 'Found $1 results, showing “$2”'],
    [/^(\d+) 个结果 · 点击定位$/, '$1 results · click to locate'],
    [/^已定位到「(.+)」$/, 'Showing “$1”'],
    [/^已清除搜索标记$/, 'Search markers cleared'],
    [/^水平漂移幅度不是数字$/, 'Lateral drift is not a number'],
    [/^水平漂移幅度不能为负数，已按 0 处理$/, 'Lateral drift cannot be negative — using 0'],
    [/^先载入一条路线$/, 'Load a route first'],
    [/^至少 3 个点才能处理拐角$/, 'At least 3 points are needed'],
    [/^加密完成：(\d+) → (\d+) 点$/, 'Densified: $1 → $2 points'],
    [/^圆角完成：(\d+) → (\d+) 点$/, 'Rounded: $1 → $2 points'],
    [/^平滑完成：(\d+) → (\d+) 点$/, 'Smoothed: $1 → $2 points'],
    [/^加密完成$/, 'Densify complete'],
    [/^圆角完成$/, 'Round complete'],
    [/^平滑完成$/, 'Smooth complete'],
    [/^(加密|圆角|平滑)失败：(.+)$/, 'Processing failed: $2'],
    [/^后端未启动：(.+)$/, 'Backend not started: $1'],
    [/^未配置高德 Web Key，地图不可用（见 local.properties）$/, 'AMap Web key not configured — map unavailable (see local.properties)'],
    [/^已载入示例路线$/, 'Sample route loaded'],
    [/^初始化完成$/, 'Ready'],
    [/^初始化失败$/, 'Initialization failed'],
    [/^已连接$/, 'Connected'],
    [/^未连接$/, 'Disconnected'],
    [/^未配置 Key$/, 'No key'],
    [/^脚本未加载$/, 'Script not loaded'],
    [/^已加$/, 'Added'],
    [/^加载失败：(.+)$/, 'Load failed: $1'],
    [/^已清除$/, 'Cleared']
  ];

  // ---------- 兜底：片段替换（数字/名字插在中间的消息） ----------
  const FRAG = [
    ['已保存 ', 'Saved '],
    ['已载入 ', 'Loaded '],
    ['已导入「', 'Imported “'],
    ['已重命名为「', 'Renamed to “'],
    ['已定位到「', 'Showing “'],
    ['正在导入 ', 'Importing '],
    ['正在搜索「', 'Searching “'],
    ['」，换个关键词试试', '” — try another keyword'],
    ['个结果 · 点击定位', ' results · click to locate'],
    ['个结果，已定位到「', ' results, showing “'],
    ['个点后插入新点', ' after this point'],
    [' 点 · ', ' points · '],
    ['点 · ', ' points · '],
    ['个点', ' points'],
    ['「', '“'],
    ['」', '”'],
    ['？', '?'],
    ['，', ', '],
    ['（', ' ('],
    ['）', ')'],
    ['：', ': ']
  ].sort((a, b) => b[0].length - a[0].length);

  function translate(raw) {
    if (!raw || !CJK.test(raw)) return null;
    const lead = raw.match(/^\s*/)[0];
    const tail = raw.match(/\s*$/)[0];
    const core = raw.trim();
    if (EXACT[core] != null) return lead + EXACT[core] + tail;
    for (let i = 0; i < PATTERNS.length; i++) {
      const re = PATTERNS[i][0];
      if (re.test(core)) return lead + core.replace(re, PATTERNS[i][1]) + tail;
    }
    let out = core;
    for (let i = 0; i < FRAG.length; i++) out = out.split(FRAG[i][0]).join(FRAG[i][1]);
    out = out.replace(/\s{2,}/g, ' ').trim();
    // 还有中文就说明这层没覆盖到，整段保持原样，避免中英混排
    return CJK.test(out) ? null : lead + out + tail;
  }

  function translateAttr(value) {
    if (!value || !CJK.test(value)) return null;
    if (ATTRS[value] != null) return ATTRS[value];
    const t = translate(value);
    return t == null ? null : t.trim();
  }

  const ATTR_NAMES = ['title', 'placeholder', 'aria-label', 'alt'];

  // 同一个中文词在不同位置要翻成不同英文：按「容器 class + 原文」区分。
  const CONTEXT = {
    'group-title|路线': 'Route',
    'group-title|选中点': 'Selected point',
    'k|选中点': 'Selected',
    'group-title|轨迹处理': 'Track processing'
  };

  function applyContext(node) {
    const cls = node.classList;
    if (!cls || !cls.length) return false;
    for (let i = 0; i < cls.length; i++) {
      const key = cls[i] + '|' + node.textContent.trim();
      if (CONTEXT[key] != null) {
        node.textContent = CONTEXT[key];
        return true;
      }
    }
    return false;
  }

  function apply(node) {
    if (!node) return;
    // 文本节点
    if (node.nodeType === 3) {
      const next = translate(node.nodeValue);
      if (next != null) node.nodeValue = next;
      return;
    }
    if (node.nodeType !== 1) return;
    if (node.tagName === 'SCRIPT' || node.tagName === 'STYLE') return;
    if (applyContext(node)) return;

    for (let i = 0; i < ATTR_NAMES.length; i++) {
      const name = ATTR_NAMES[i];
      const value = node.getAttribute(name);
      if (!value) continue;
      const next = translateAttr(value);
      if (next != null) node.setAttribute(name, next);
    }

    const children = node.childNodes;
    for (let i = 0; i < children.length; i++) apply(children[i]);
  }

  function applyDocument() {
    if (document.title && CJK.test(document.title)) {
      const t = translate(document.title);
      if (t) document.title = t.trim();
    }
    apply(document.body);
  }

  // 二次渲染（列表、提示、右键菜单）也跟着翻。
  //
  // 只处理「这次真正变化的节点」，不再每次重扫整棵 document.body：
  // 鼠标在地图上移动时 #coords 会高频更新文本，旧实现每次都触发全量 DOM 递归扫描，
  // 英文模式下肉眼可见卡顿。
  let queued = false;
  const pending = new Set();
  const observer = new MutationObserver((records) => {
    for (let i = 0; i < records.length; i++) {
      const r = records[i];
      if (r.type === 'characterData') {
        if (r.target && r.target.parentNode) pending.add(r.target);
      } else if (r.type === 'childList') {
        for (let j = 0; j < r.addedNodes.length; j++) pending.add(r.addedNodes[j]);
      } else if (r.type === 'attributes') {
        pending.add(r.target);
      }
    }
    if (queued || pending.size === 0) return;
    queued = true;
    requestAnimationFrame(() => {
      queued = false;
      const nodes = Array.from(pending);
      pending.clear();
      for (let i = 0; i < nodes.length; i++) {
        const n = nodes[i];
        // 节点可能已被移除；仍在文档里才翻。
        if (n && n.isConnected !== false) apply(n);
      }
    });
  });

  function start() {
    applyDocument();
    observer.observe(document.body, {
    childList: true,
    subtree: true,
    characterData: true,
    attributes: true,
    attributeFilter: ATTR_NAMES,
  });
  }

  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', start);
  } else {
    start();
  }

  // prompt / confirm 的文案不在 DOM 里，单独包一层
  const rawPrompt = window.prompt.bind(window);
  const rawConfirm = window.confirm.bind(window);
  const rawAlert = window.alert.bind(window);
  window.prompt = function (message, defaultValue) {
    const t = translate(message);
    return rawPrompt(t == null ? message : t.trim(), defaultValue);
  };
  window.confirm = function (message) {
    const t = translate(message);
    return rawConfirm(t == null ? message : t.trim());
  };
  window.alert = function (message) {
    const t = translate(message);
    return rawAlert(t == null ? message : t.trim());
  };
})();
