import {
  computeSpeedMps,
  formatPace,
  simulateHeartRateSeries,
} from './sim-engine.js';
import {
  FALLBACK_RELEASE,
  detectPlatform,
  fetchLatestRelease,
} from './releases.js';
import {
  TRANSLATIONS,
  resolveInitialLang,
  t,
} from './i18n.js';

const THEME_KEY = 'ghostrun-theme';
const LANG_KEY = 'ghostrun-lang';

let currentLang = resolveInitialLang(safeGetStorage(LANG_KEY));
let currentProfile = 'STANDARD';
let currentRelease = FALLBACK_RELEASE;
let currentPlatform = 'unknown';

function safeGetStorage(key) {
  try {
    return localStorage.getItem(key);
  } catch {
    return null;
  }
}

function safeSetStorage(key, value) {
  try {
    if (value == null) localStorage.removeItem(key);
    else localStorage.setItem(key, value);
  } catch {
    // Ignore storage errors
  }
}

/* 1. Two-State Theme Controller */
function initTheme() {
  const meta = document.querySelector('meta[name="color-scheme"]');
  const btn = document.getElementById('theme-toggle');
  const media = window.matchMedia('(prefers-color-scheme: dark)');

  function getRenderedScheme() {
    const stored = safeGetStorage(THEME_KEY);
    if (stored === 'light' || stored === 'dark') return stored;
    return media.matches ? 'dark' : 'light';
  }

  function applyTheme(storedValue) {
    if (storedValue === 'light' || storedValue === 'dark') {
      if (meta) meta.content = storedValue;
      document.documentElement.dataset.theme = storedValue;
    } else {
      if (meta) meta.content = 'light dark';
      delete document.documentElement.dataset.theme;
    }
  }

  btn?.addEventListener('click', () => {
    const current = getRenderedScheme();
    const target = current === 'dark' ? 'light' : 'dark';
    const system = media.matches ? 'dark' : 'light';
    if (target === system) {
      safeSetStorage(THEME_KEY, null);
      applyTheme(null);
    } else {
      safeSetStorage(THEME_KEY, target);
      applyTheme(target);
    }
  });

  window.addEventListener('storage', (e) => {
    if (e.key === THEME_KEY) applyTheme(e.newValue);
  });
}

/* 2. Responsive Navbar */
function initNavbar() {
  const header = document.getElementById('site-header');
  const inner = header?.querySelector('.header-inner');
  const menu = document.getElementById('site-menu');
  const menuBtn = document.getElementById('menu-button');
  if (!header || !inner || !menu || !menuBtn) return;

  const hasPopover = Object.hasOwn(HTMLElement.prototype, 'popover');
  let lastWidth = header.clientWidth;

  function measureLayout() {
    const wasOpen = hasPopover && menu.matches(':popover-open');
    if (wasOpen) menu.hidePopover();

    header.classList.add('is-measuring', 'is-wide');
    menu.removeAttribute('popover');

    const fits = inner.scrollWidth <= inner.clientWidth;
    header.classList.toggle('is-wide', fits);

    if (!fits) {
      menu.setAttribute('popover', 'auto');
      if (wasOpen && hasPopover) {
        try {
          menu.showPopover();
        } catch {
          // Ignore if detached
        }
      }
    }

    requestAnimationFrame(() => header.classList.remove('is-measuring'));
  }

  if (typeof ResizeObserver !== 'undefined') {
    const ro = new ResizeObserver(() => {
      const w = header.clientWidth;
      if (header.classList.contains('is-wide') || w > lastWidth) {
        measureLayout();
      }
      lastWidth = w;
    });
    ro.observe(header);
    ro.observe(menu);
  }
  measureLayout();

  // Close mobile popover when clicking a section link
  menu.addEventListener('click', (e) => {
    const link = e.target.closest('a');
    if (link && !header.classList.contains('is-wide') && hasPopover && menu.matches(':popover-open')) {
      menu.hidePopover();
    }
  });

  // Fallback for browsers without Popover API
  if (!hasPopover) {
    menuBtn.addEventListener('click', () => {
      menu.classList.toggle(':popover-open');
    });
  }
}

/* 3. Bilingual i18n */
function applyTranslations(lang) {
  currentLang = lang;
  document.documentElement.lang = lang === 'en' ? 'en' : 'zh-CN';
  document.title = t(lang, 'pageTitle');

  for (const el of document.querySelectorAll('[data-i18n]')) {
    const key = el.getAttribute('data-i18n');
    if (key) el.textContent = t(lang, key);
  }
  for (const el of document.querySelectorAll('[data-i18n-aria]')) {
    const key = el.getAttribute('data-i18n-aria');
    if (key) el.setAttribute('aria-label', t(lang, key));
  }

  const langBtn = document.getElementById('lang-toggle');
  if (langBtn) langBtn.setAttribute('aria-pressed', String(lang === 'en'));

  updateFaqToggleLabel();
  renderSimLab();
}

function initLang() {
  const btn = document.getElementById('lang-toggle');
  btn?.addEventListener('click', () => {
    const next = currentLang === 'zh' ? 'en' : 'zh';
    safeSetStorage(LANG_KEY, next);
    applyTranslations(next);
  });
  applyTranslations(currentLang);
}

/* 4. Hero Live Track Canvas */
function initHeroCanvas() {
  const canvas = document.getElementById('hero-track-canvas');
  const toggleBtn = document.getElementById('hero-motion-toggle');
  if (!canvas) return;
  const ctx = canvas.getContext('2d');
  if (!ctx) return;

  const reducedQuery = window.matchMedia('(prefers-reduced-motion: reduce)');
  let paused = reducedQuery.matches;
  let progress = 0.34;
  let lastTime = performance.now();

  const paceEl = document.getElementById('hero-metric-pace');
  const cadEl = document.getElementById('hero-metric-cadence');
  const hrEl = document.getElementById('hero-metric-hr');
  const gnssEl = document.getElementById('hero-metric-gnss');

  function updateToggleLabel() {
    if (!toggleBtn) return;
    toggleBtn.setAttribute('aria-pressed', String(paused));
    toggleBtn.textContent = t(currentLang, paused ? 'stageResumeMotion' : 'stagePauseMotion');
  }

  toggleBtn?.addEventListener('click', () => {
    paused = !paused;
    updateToggleLabel();
    if (!paused) {
      lastTime = performance.now();
      requestAnimationFrame(tick);
    }
  });

  function pointOnStadium(u, w, h) {
    const padX = 72;
    const padY = 56;
    const r = (h - padY * 2) / 2;
    const straight = w - padX * 2 - r * 2;
    const arc = Math.PI * r;
    const total = straight * 2 + arc * 2;
    let d = ((u % 1) + 1) % 1 * total;

    const leftX = padX + r;
    const rightX = w - padX - r;
    const topY = padY;
    const botY = h - padY;
    const midY = h / 2;

    if (d < straight) {
      return { x: leftX + d, y: topY, angle: 0 };
    }
    d -= straight;
    if (d < arc) {
      const a = -Math.PI / 2 + (d / arc) * Math.PI;
      return { x: rightX + Math.cos(a) * r, y: midY + Math.sin(a) * r, angle: a + Math.PI / 2 };
    }
    d -= arc;
    if (d < straight) {
      return { x: rightX - d, y: botY, angle: Math.PI };
    }
    d -= straight;
    const a = Math.PI / 2 + (d / arc) * Math.PI;
    return { x: leftX + Math.cos(a) * r, y: midY + Math.sin(a) * r, angle: a + Math.PI / 2 };
  }

  function draw() {
    const w = canvas.width;
    const h = canvas.height;
    const isDark =
      document.documentElement.dataset.theme === 'dark' ||
      (!document.documentElement.dataset.theme && window.matchMedia('(prefers-color-scheme: dark)').matches);

    ctx.clearRect(0, 0, w, h);

    // Subtle coordinate grid
    ctx.strokeStyle = isDark ? 'rgba(255,255,255,0.05)' : 'rgba(15,23,42,0.06)';
    ctx.lineWidth = 1;
    for (let x = 28; x < w; x += 28) {
      ctx.beginPath();
      ctx.moveTo(x, 0);
      ctx.lineTo(x, h);
      ctx.stroke();
    }
    for (let y = 28; y < h; y += 28) {
      ctx.beginPath();
      ctx.moveTo(0, y);
      ctx.lineTo(w, y);
      ctx.stroke();
    }

    // Track loop outline
    ctx.beginPath();
    const steps = 120;
    for (let i = 0; i <= steps; i++) {
      const p = pointOnStadium(i / steps, w, h);
      if (i === 0) ctx.moveTo(p.x, p.y);
      else ctx.lineTo(p.x, p.y);
    }
    ctx.closePath();
    ctx.strokeStyle = isDark ? 'rgba(255,255,255,0.16)' : 'rgba(15,23,42,0.16)';
    ctx.lineWidth = 6;
    ctx.stroke();

    // Active trail
    ctx.beginPath();
    const trailSteps = 48;
    for (let i = 0; i <= trailSteps; i++) {
      const u = progress - 0.28 + (0.28 * i) / trailSteps;
      const p = pointOnStadium(u, w, h);
      if (i === 0) ctx.moveTo(p.x, p.y);
      else ctx.lineTo(p.x, p.y);
    }
    ctx.strokeStyle = '#277af7';
    ctx.lineWidth = 6;
    ctx.lineCap = 'round';
    ctx.stroke();

    // Runner + GNSS jitter ring
    const cur = pointOnStadium(progress, w, h);
    const jitterX = Math.sin(progress * 42) * 2.5;
    const jitterY = Math.cos(progress * 37) * 2.5;
    const rx = cur.x + jitterX;
    const ry = cur.y + jitterY;

    ctx.beginPath();
    ctx.arc(rx, ry, 15, 0, Math.PI * 2);
    ctx.fillStyle = 'rgba(39, 122, 247, 0.18)';
    ctx.fill();

    ctx.beginPath();
    ctx.arc(rx, ry, 6.5, 0, Math.PI * 2);
    ctx.fillStyle = '#277af7';
    ctx.fill();
    ctx.lineWidth = 2.5;
    ctx.strokeStyle = '#ffffff';
    ctx.stroke();
  }

  let metricAccum = 0;
  function tick(now) {
    const dt = Math.min(0.05, (now - lastTime) / 1000);
    lastTime = now;

    if (!paused) {
      progress = (progress + dt * 0.045) % 1;
      metricAccum += dt;
      if (metricAccum >= 1) {
        metricAccum = 0;
        const cad = Math.round(172 + Math.sin(now / 1900) * 3);
        const speed = computeSpeedMps(cad, 0.85);
        const hr = Math.round(144 + Math.sin(now / 2600) * 3);
        const sats = 13 + (Math.round(now / 3000) % 3);
        if (paceEl) paceEl.textContent = formatPace(speed);
        if (cadEl) cadEl.textContent = `${cad} spm`;
        if (hrEl) hrEl.textContent = `${hr} bpm`;
        if (gnssEl) gnssEl.textContent = `${sats} sats`;
      }
      draw();
      requestAnimationFrame(tick);
    } else {
      draw();
    }
  }

  updateToggleLabel();
  draw();
  if (!paused) requestAnimationFrame(tick);
}

/* 5. Interactive Simulation Lab */
function renderSimLab() {
  const cadenceInput = document.getElementById('lab-cadence');
  const strideInput = document.getElementById('lab-stride');
  const jitterInput = document.getElementById('lab-jitter');
  const svg = document.getElementById('lab-hr-chart');
  if (!cadenceInput || !strideInput || !jitterInput || !svg) return;

  const cadence = Number(cadenceInput.value);
  const stride = Number(strideInput.value);
  const jitterEnabled = jitterInput.checked;

  const cadVal = document.getElementById('lab-cadence-val');
  const strVal = document.getElementById('lab-stride-val');
  if (cadVal) cadVal.textContent = `${cadence} spm`;
  if (strVal) strVal.textContent = `${stride.toFixed(2)} m`;

  const sim = simulateHeartRateSeries({
    cadenceSpm: cadence,
    strideMeters: stride,
    profileKey: currentProfile,
    jitterEnabled,
  });

  const setText = (id, text) => {
    const el = document.getElementById(id);
    if (el) el.textContent = text;
  };
  setText('kpi-speed', `${sim.summary.speedMps.toFixed(2)} m/s`);
  setText('kpi-pace', sim.summary.paceText);
  setText('kpi-steady', `${sim.summary.steadyTargetHr} bpm`);
  setText('kpi-drift', `+${sim.summary.finalDrift.toFixed(1)} bpm`);
  setText('kpi-recovery', `${sim.summary.endRecoveryHr} bpm`);

  // Render SVG chart
  const W = 640;
  const H = 240;
  const padL = 42;
  const padR = 16;
  const padT = 16;
  const padB = 28;
  const plotW = W - padL - padR;
  const plotH = H - padT - padB;
  const minHr = 50;
  const maxHr = 200;
  const maxT = 900;

  const xOf = (sec) => padL + (sec / maxT) * plotW;
  const yOf = (bpm) => padT + ((maxHr - bpm) / (maxHr - minHr)) * plotH;

  const pathD = sim.points
    .map((pt, i) => `${i === 0 ? 'M' : 'L'}${xOf(pt.t).toFixed(1)},${yOf(pt.hr).toFixed(1)}`)
    .join(' ');

  const steadyY = yOf(sim.summary.steadyTargetHr).toFixed(1);
  const runStartX = xOf(60).toFixed(1);
  const recStartX = xOf(720).toFixed(1);

  const gridLines = [60, 100, 140, 180]
    .map((bpm) => {
      const y = yOf(bpm).toFixed(1);
      return `<line x1="${padL}" y1="${y}" x2="${W - padR}" y2="${y}" stroke="currentColor" stroke-opacity="0.1"/>
              <text x="${padL - 8}" y="${Number(y) + 4}" text-anchor="end" font-size="11" fill="currentColor" opacity="0.6">${bpm}</text>`;
    })
    .join('');

  const xTicks = [0, 3, 6, 9, 12, 15]
    .map((m) => {
      const x = xOf(m * 60).toFixed(1);
      return `<text x="${x}" y="${H - 8}" text-anchor="middle" font-size="11" fill="currentColor" opacity="0.6">${m}m</text>`;
    })
    .join('');

  svg.innerHTML = `
    <rect x="${runStartX}" y="${padT}" width="${(xOf(720) - xOf(60)).toFixed(1)}" height="${plotH}" fill="var(--accent)" fill-opacity="0.06"/>
    <rect x="${recStartX}" y="${padT}" width="${(xOf(900) - xOf(720)).toFixed(1)}" height="${plotH}" fill="var(--good)" fill-opacity="0.06"/>
    ${gridLines}
    ${xTicks}
    <line x1="${padL}" y1="${steadyY}" x2="${W - padR}" y2="${steadyY}" stroke="var(--warn)" stroke-dasharray="5 4" stroke-width="1.5"/>
    <path d="${pathD}" fill="none" stroke="var(--accent)" stroke-width="2.5" stroke-linejoin="round"/>
  `;
}

function initSimLab() {
  const cadenceInput = document.getElementById('lab-cadence');
  const strideInput = document.getElementById('lab-stride');
  const jitterInput = document.getElementById('lab-jitter');
  const segBtns = document.querySelectorAll('.seg-btn[data-profile]');

  cadenceInput?.addEventListener('input', renderSimLab);
  strideInput?.addEventListener('input', renderSimLab);
  jitterInput?.addEventListener('change', renderSimLab);

  for (const btn of segBtns) {
    btn.addEventListener('click', () => {
      currentProfile = btn.getAttribute('data-profile') || 'STANDARD';
      for (const b of segBtns) {
        const active = b === btn;
        b.classList.toggle('is-active', active);
        b.setAttribute('aria-pressed', String(active));
      }
      renderSimLab();
    });
  }

  // Hover readout on chart
  const svg = document.getElementById('lab-hr-chart');
  const readout = document.getElementById('lab-chart-readout');
  svg?.addEventListener('pointermove', (e) => {
    if (!readout) return;
    const rect = svg.getBoundingClientRect();
    const relX = Math.max(0, Math.min(1, (e.clientX - rect.left - 42 * (rect.width / 640)) / ((rect.width * 582) / 640)));
    const sec = Math.round((relX * 900) / 5) * 5;
    const sim = simulateHeartRateSeries({
      cadenceSpm: Number(cadenceInput?.value ?? 172),
      strideMeters: Number(strideInput?.value ?? 0.85),
      profileKey: currentProfile,
      jitterEnabled: Boolean(jitterInput?.checked),
    });
    const pt = sim.points.find((p) => p.t >= sec) ?? sim.points[sim.points.length - 1];
    if (pt) {
      const min = (pt.t / 60).toFixed(1);
      readout.textContent = `${min} min · ${pt.hr} bpm (${pt.phase})`;
    }
  });
}

/* 6. 3-Skin Tabs */
function initSkinTabs() {
  const tabs = [...document.querySelectorAll('.skin-tab[data-skin]')];
  const stage = document.getElementById('phone-stage');
  const amoledRow = document.getElementById('amoled-row');
  const amoledCheck = document.getElementById('skin-amoled');
  if (!tabs.length || !stage) return;

  function selectTab(tab) {
    const skin = tab.getAttribute('data-skin') || 'miuix';
    stage.setAttribute('data-skin', skin);
    for (const tBtn of tabs) {
      const active = tBtn === tab;
      tBtn.classList.toggle('is-active', active);
      tBtn.setAttribute('aria-selected', String(active));
    }
    if (amoledRow) amoledRow.hidden = skin !== 'md3e';
  }

  for (let i = 0; i < tabs.length; i++) {
    tabs[i].addEventListener('click', () => selectTab(tabs[i]));
    tabs[i].addEventListener('keydown', (e) => {
      if (e.key === 'ArrowRight' || e.key === 'ArrowLeft') {
        e.preventDefault();
        const nextIdx = (i + (e.key === 'ArrowRight' ? 1 : -1) + tabs.length) % tabs.length;
        tabs[nextIdx].focus();
        selectTab(tabs[nextIdx]);
      }
    });
  }

  amoledCheck?.addEventListener('change', () => {
    stage.setAttribute('data-amoled', String(amoledCheck.checked));
  });
}

/* 7. Releases & Platform Detection */
async function initDownloads() {
  let arch = '';
  try {
    if (navigator.userAgentData?.getHighEntropyValues) {
      const hints = await navigator.userAgentData.getHighEntropyValues(['architecture']);
      arch = hints.architecture || '';
    }
  } catch {
    // Ignore high-entropy hint rejection
  }

  currentPlatform = detectPlatform({
    userAgent: navigator.userAgent,
    platform: navigator.platform,
    architecture: arch,
  });

  for (const card of document.querySelectorAll('[data-platform-card]')) {
    const isMatch = card.getAttribute('data-platform-card') === currentPlatform;
    card.classList.toggle('is-recommended', isMatch);
    const badge = card.querySelector('.rec-badge');
    if (badge) badge.hidden = !isMatch;
  }

  const { release } = await fetchLatestRelease();
  currentRelease = release;

  const navVer = document.getElementById('nav-version-badge');
  const relVer = document.getElementById('release-version-text');
  const relDate = document.getElementById('release-date-text');
  const notesLink = document.getElementById('release-notes-link');
  const sumLink = document.getElementById('release-checksums-link');

  if (navVer) navVer.textContent = release.tag;
  if (relVer) relVer.textContent = release.tag;
  if (relDate && release.publishedAt) {
    relDate.textContent = release.publishedAt.slice(0, 10);
  }
  if (notesLink) notesLink.href = release.htmlUrl;
  if (sumLink) sumLink.href = release.assets.checksums?.url ?? release.htmlUrl;

  const bindAsset = (linkId, sizeId, asset) => {
    const a = document.getElementById(linkId);
    const s = document.getElementById(sizeId);
    if (a) a.href = asset?.url ?? release.htmlUrl;
    if (s && asset?.sizeText) s.textContent = asset.sizeText;
  };

  bindAsset('dl-android-link', 'dl-android-size', release.assets.androidApk);
  bindAsset('dl-winx64-link', 'dl-winx64-size', release.assets.winX64);
  bindAsset('dl-winarm-link', 'dl-winarm-size', release.assets.winArm64);

  // Linux command copy
  const copyBtn = document.getElementById('copy-linux-cmd');
  copyBtn?.addEventListener('click', async () => {
    try {
      await navigator.clipboard.writeText('make editor-linux');
      copyBtn.textContent = t(currentLang, 'dlLinuxCopied');
      setTimeout(() => {
        copyBtn.textContent = t(currentLang, 'dlLinuxCopy');
      }, 1800);
    } catch {
      // Ignore clipboard failure
    }
  });
}

/* 8. FAQ Expand / Collapse All */
function updateFaqToggleLabel() {
  const btn = document.getElementById('faq-toggle-all');
  const acc = document.getElementById('faq-accordion');
  if (!btn || !acc) return;
  const items = [...acc.querySelectorAll('details')];
  const allOpen = items.length > 0 && items.every((d) => d.open);
  btn.setAttribute('aria-expanded', String(allOpen));
  btn.textContent = t(currentLang, allOpen ? 'faqToggleCollapse' : 'faqToggleExpand');
}

function initFaq() {
  const btn = document.getElementById('faq-toggle-all');
  const acc = document.getElementById('faq-accordion');
  if (!btn || !acc) return;

  btn.addEventListener('click', () => {
    const expand = btn.getAttribute('aria-expanded') !== 'true';
    for (const d of acc.querySelectorAll('details')) {
      d.open = expand;
    }
    updateFaqToggleLabel();
  });

  acc.addEventListener('toggle', updateFaqToggleLabel, { capture: true });
}

/* Bootstrap */
initTheme();
initNavbar();
initLang();
initHeroCanvas();
initSimLab();
initSkinTabs();
initDownloads();
initFaq();
