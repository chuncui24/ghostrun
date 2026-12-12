import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

import {
  HEART_RATE_PROFILES,
  computeSpeedMps,
  formatPace,
  computeSteadyTargetHr,
  simulateHeartRateSeries,
} from '../site/js/sim-engine.js';
import {
  FALLBACK_RELEASE,
  formatBytes,
  parseReleasePayload,
  detectPlatform,
  fetchLatestRelease,
} from '../site/js/releases.js';
import { TRANSLATIONS, resolveInitialLang, t } from '../site/js/i18n.js';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const ROOT = path.resolve(__dirname, '..');
const SITE_DIR = path.join(ROOT, 'site');

test('sim-engine: speed, pace rollover, and physiological HR profiles', () => {
  assert.ok(Math.abs(computeSpeedMps(172, 0.85) - 2.436666) < 0.001);
  assert.equal(formatPace(2.5), '6\'40"/km');
  // Edge case: 1000 / 2.78125 = 359.55 -> rounds to 360s = 6'00"/km (not 5'60")
  assert.equal(formatPace(1000 / 359.6), '6\'00"/km');
  assert.equal(formatPace(0), '--\'--"/km');

  const stdSteady = computeSteadyTargetHr(2.5, 160, HEART_RATE_PROFILES.STANDARD);
  const lowSteady = computeSteadyTargetHr(2.5, 160, HEART_RATE_PROFILES.LOW_FITNESS);
  assert.equal(stdSteady, 142);
  assert.equal(lowSteady, 158);
  assert.ok(lowSteady > stdSteady);

  const stdSim = simulateHeartRateSeries({
    cadenceSpm: 172,
    strideMeters: 0.85,
    profileKey: 'STANDARD',
    jitterEnabled: false,
  });
  const lowSim = simulateHeartRateSeries({
    cadenceSpm: 172,
    strideMeters: 0.85,
    profileKey: 'LOW_FITNESS',
    jitterEnabled: false,
  });

  assert.ok(stdSim.points.length > 100);
  assert.ok(lowSim.summary.peakHr > stdSim.summary.peakHr);
  assert.ok(stdSim.summary.finalDrift > 0);
  for (const pt of stdSim.points) {
    assert.ok(pt.hr >= HEART_RATE_PROFILES.STANDARD.minOutputHrBpm);
    assert.ok(pt.hr <= HEART_RATE_PROFILES.STANDARD.maxHrBpm);
  }
});

test('releases: formatBytes, parseReleasePayload, detectPlatform, and fetchLatestRelease', async () => {
  assert.equal(formatBytes(15 * 1024 * 1024), '15.0 MB');
  assert.equal(formatBytes(512 * 1024), '512 KB');
  assert.equal(formatBytes(0), '');

  const parsed = parseReleasePayload({
    tag_name: 'v0.7.0',
    html_url: 'https://github.com/chuncui24/ghostrun/releases/tag/v0.7.0',
    published_at: '2026-12-12T00:00:00Z',
    assets: [
      {
        name: 'GhostRun-0.7.0-arm64-v8a.apk',
        browser_download_url: 'https://github.com/chuncui24/ghostrun/releases/download/v0.7.0/GhostRun-0.7.0-arm64-v8a.apk',
        size: 14_680_064,
      },
      {
        name: 'GhostRunEditor-0.7.0-win-x64.zip',
        browser_download_url: 'https://github.com/chuncui24/ghostrun/releases/download/v0.7.0/GhostRunEditor-0.7.0-win-x64.zip',
        size: 42_000_000,
      },
      {
        name: 'GhostRunEditor-0.7.0-win-arm64.zip',
        browser_download_url: 'https://github.com/chuncui24/ghostrun/releases/download/v0.7.0/GhostRunEditor-0.7.0-win-arm64.zip',
        size: 41_000_000,
      },
      {
        name: 'SHA256SUMS.txt',
        browser_download_url: 'https://github.com/chuncui24/ghostrun/releases/download/v0.7.0/SHA256SUMS.txt',
        size: 512,
      },
      {
        name: 'evil.apk',
        browser_download_url: 'http://insecure.example.com/evil.apk',
        size: 100,
      },
    ],
  });
  assert.equal(parsed.version, '0.7.0');
  assert.equal(parsed.assets.androidApk?.name, 'GhostRun-0.7.0-arm64-v8a.apk');
  assert.equal(parsed.assets.winX64?.name, 'GhostRunEditor-0.7.0-win-x64.zip');
  assert.equal(parsed.assets.winArm64?.name, 'GhostRunEditor-0.7.0-win-arm64.zip');
  assert.equal(parsed.assets.checksums?.name, 'SHA256SUMS.txt');

  assert.equal(parseReleasePayload(null), FALLBACK_RELEASE);

  // Android UA contains "Linux" -> must still detect android
  assert.equal(
    detectPlatform({ userAgent: 'Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36' }),
    'android',
  );
  // Windows ARM64 via architecture hint
  assert.equal(
    detectPlatform({ userAgent: 'Mozilla/5.0 (Windows NT 10.0; Win64; x64)', architecture: 'arm' }),
    'win-arm64',
  );
  // Windows ARM64 via UA
  assert.equal(
    detectPlatform({ userAgent: 'Mozilla/5.0 (Windows NT 10.0; ARM64; rv:120.0)' }),
    'win-arm64',
  );
  assert.equal(
    detectPlatform({ userAgent: 'Mozilla/5.0 (Windows NT 10.0; Win64; x64)', architecture: 'x86' }),
    'win-x64',
  );
  assert.equal(detectPlatform({ userAgent: 'Mozilla/5.0 (X11; Linux x86_64)' }), 'linux');
  assert.equal(detectPlatform({ userAgent: 'Mozilla/5.0 (Macintosh; Intel Mac OS X 14_0)' }), 'unknown');

  // HTTP 403 rate limit -> fallback
  const rateLimited = await fetchLatestRelease({
    fetchImpl: async () => ({ ok: false, status: 403 }),
    storage: null,
  });
  assert.equal(rateLimited.source, 'fallback');
  assert.equal(rateLimited.release.version, FALLBACK_RELEASE.version);

  // Network error -> fallback
  const offline = await fetchLatestRelease({
    fetchImpl: async () => {
      throw new Error('offline');
    },
    storage: null,
  });
  assert.equal(offline.source, 'fallback');
});

test('i18n: zh and en keys match 1:1 with non-empty strings', () => {
  const zhKeys = Object.keys(TRANSLATIONS.zh).sort();
  const enKeys = Object.keys(TRANSLATIONS.en).sort();
  assert.deepEqual(zhKeys, enKeys);

  for (const key of zhKeys) {
    assert.ok(TRANSLATIONS.zh[key].trim().length > 0, `Empty zh key: ${key}`);
    assert.ok(TRANSLATIONS.en[key].trim().length > 0, `Empty en key: ${key}`);
  }

  assert.equal(resolveInitialLang('en'), 'en');
  assert.equal(resolveInitialLang('zh'), 'zh');
  assert.equal(resolveInitialLang(null), 'zh');
  assert.equal(t('en', 'navDownload'), 'Download');
});

test('site integrity: files, relative paths, i18n bindings, zero CDNs, and pages workflow', () => {
  assert.ok(fs.existsSync(path.join(SITE_DIR, '.nojekyll')), 'site/.nojekyll missing');
  assert.ok(fs.existsSync(path.join(SITE_DIR, 'assets', 'ghostrun-icon.png')), 'ghostrun-icon.png missing');
  assert.ok(fs.existsSync(path.join(SITE_DIR, 'assets', 'favicon.svg')), 'favicon.svg missing');

  const indexHtmlPath = path.join(SITE_DIR, 'index.html');
  assert.ok(fs.existsSync(indexHtmlPath), 'site/index.html missing');
  const html = fs.readFileSync(indexHtmlPath, 'utf8');

  // Check every data-i18n* key in index.html exists in translations
  const i18nMatches = [...html.matchAll(/data-i18n(?:-[a-z]+)?="([^"]+)"/g)].map((m) => m[1]);
  assert.ok(i18nMatches.length > 20, 'Expected i18n attributes in index.html');
  for (const key of i18nMatches) {
    assert.ok(key in TRANSLATIONS.zh, `Missing zh translation for ${key}`);
    assert.ok(key in TRANSLATIONS.en, `Missing en translation for ${key}`);
  }

  // Check all relative ./ references exist inside site/
  const relRefs = [...html.matchAll(/(?:src|href)="(\.\/[^"#?]+)"/g)].map((m) => m[1]);
  for (const rel of relRefs) {
    const resolved = path.join(SITE_DIR, rel.slice(2));
    assert.ok(fs.existsSync(resolved), `Missing referenced local asset: ${rel}`);
  }

  // Zero banned external CDNs across site/
  const bannedHosts = ['fonts.googleapis.com', 'fonts.gstatic.com', 'unpkg.com', 'cdn.jsdelivr.net', 'cdnjs.cloudflare.com'];
  const siteFiles = ['index.html', 'styles.css', 'js/app.js', 'js/sim-engine.js', 'js/releases.js', 'js/i18n.js'];
  for (const file of siteFiles) {
    const full = path.join(SITE_DIR, file);
    if (!fs.existsSync(full)) continue;
    const content = fs.readFileSync(full, 'utf8');
    for (const host of bannedHosts) {
      assert.ok(!content.includes(host), `Banned external CDN ${host} found in ${file}`);
    }
  }

  // Pages workflow check
  const workflowPath = path.join(ROOT, '.github', 'workflows', 'pages.yml');
  assert.ok(fs.existsSync(workflowPath), '.github/workflows/pages.yml missing');
  const workflow = fs.readFileSync(workflowPath, 'utf8');
  assert.ok(workflow.includes('actions/deploy-pages@'), 'pages.yml missing deploy-pages');
  assert.ok(workflow.includes('path: site'), 'pages.yml must upload site/');
});
