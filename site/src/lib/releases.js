/**
 * GitHub Releases API client & platform detection for GhostRun.
 */

export const REPO_OWNER = 'chuncui24';
export const REPO_NAME = 'ghostrun';
export const RELEASES_API_URL = `https://api.github.com/repos/${REPO_OWNER}/${REPO_NAME}/releases/latest`;
export const RELEASES_PAGE_URL = `https://github.com/${REPO_OWNER}/${REPO_NAME}/releases/latest`;
const CACHE_KEY = 'ghostrun-release-cache-v1';

export const FALLBACK_RELEASE = Object.freeze({
  tag: 'v0.6.16',
  version: '0.6.16',
  publishedAt: null,
  htmlUrl: RELEASES_PAGE_URL,
  assets: Object.freeze({
    androidApk: null,
    winX64: null,
    winArm64: null,
    checksums: null,
  }),
});

/**
 * Format byte count into human-readable MB / KB.
 * @param {number} bytes
 * @returns {string}
 */
export function formatBytes(bytes) {
  if (!Number.isFinite(bytes) || bytes <= 0) return '';
  if (bytes >= 1024 * 1024) {
    return `${(bytes / (1024 * 1024)).toFixed(1)} MB`;
  }
  return `${Math.round(bytes / 1024)} KB`;
}

function sanitizeHttpsUrl(url) {
  if (typeof url !== 'string') return null;
  return url.startsWith('https://') ? url : null;
}

/**
 * Parse GitHub Releases API payload into normalized release info.
 * @param {unknown} payload
 */
export function parseReleasePayload(payload) {
  if (!payload || typeof payload !== 'object' || typeof payload.tag_name !== 'string') {
    return FALLBACK_RELEASE;
  }

  const tag = payload.tag_name.trim() || FALLBACK_RELEASE.tag;
  const version = tag.replace(/^v/i, '') || FALLBACK_RELEASE.version;
  const htmlUrl = sanitizeHttpsUrl(payload.html_url) ?? RELEASES_PAGE_URL;
  const publishedAt = typeof payload.published_at === 'string' ? payload.published_at : null;

  const assets = {
    androidApk: null,
    winX64: null,
    winArm64: null,
    checksums: null,
  };

  if (Array.isArray(payload.assets)) {
    for (const item of payload.assets) {
      if (!item || typeof item.name !== 'string') continue;
      const url = sanitizeHttpsUrl(item.browser_download_url);
      if (!url) continue;
      const entry = {
        name: item.name,
        url,
        size: Number.isFinite(item.size) ? item.size : 0,
        sizeText: formatBytes(item.size),
      };

      if (/^GhostRun-.*-arm64-v8a\.apk$/i.test(item.name)) {
        assets.androidApk = entry;
      } else if (/^GhostRunEditor-.*-win-x64\.zip$/i.test(item.name)) {
        assets.winX64 = entry;
      } else if (/^GhostRunEditor-.*-win-arm64\.zip$/i.test(item.name)) {
        assets.winArm64 = entry;
      } else if (/^SHA256SUMS\.txt$/i.test(item.name)) {
        assets.checksums = entry;
      }
    }
  }

  return {
    tag,
    version,
    publishedAt,
    htmlUrl,
    assets,
  };
}

/**
 * Detect visitor platform. Checks Android BEFORE Linux because Android UA contains "Linux".
 * Checks high-entropy architecture for Windows on ARM64 (Snapdragon X / Win11 ARM64).
 */
export function detectPlatform({ userAgent = '', platform = '', architecture = '' } = {}) {
  const ua = String(userAgent);
  const plat = String(platform);
  const arch = String(architecture);

  if (/android/i.test(ua)) {
    return 'android';
  }
  if (/windows/i.test(ua) || /win/i.test(plat)) {
    if (/arm/i.test(arch) || /arm64|aarch64|woa/i.test(ua)) {
      return 'win-arm64';
    }
    return 'win-x64';
  }
  if (/linux/i.test(ua) || /linux/i.test(plat)) {
    return 'linux';
  }
  return 'unknown';
}

/**
 * Fetch latest release with 5-minute sessionStorage cache & safe fallback.
 */
export async function fetchLatestRelease({
  fetchImpl = globalThis.fetch,
  storage = globalThis.sessionStorage,
  now = () => Date.now(),
  cacheTtlMs = 300_000,
  timeoutMs = 6_000,
} = {}) {
  try {
    const raw = storage?.getItem?.(CACHE_KEY);
    if (raw) {
      const cached = JSON.parse(raw);
      if (cached && typeof cached.timestamp === 'number' && now() - cached.timestamp < cacheTtlMs && cached.release) {
        return { release: cached.release, source: 'cache' };
      }
    }
  } catch {
    // Ignore storage read/parse failures
  }

  if (typeof fetchImpl !== 'function') {
    return { release: FALLBACK_RELEASE, source: 'fallback' };
  }

  const controller = typeof AbortController !== 'undefined' ? new AbortController() : null;
  const timer = controller ? setTimeout(() => controller.abort(), timeoutMs) : null;

  try {
    const res = await fetchImpl(RELEASES_API_URL, {
      headers: { Accept: 'application/vnd.github+json' },
      signal: controller?.signal,
    });
    if (!res || !res.ok) {
      return { release: FALLBACK_RELEASE, source: 'fallback' };
    }
    const payload = await res.json();
    const release = parseReleasePayload(payload);
    try {
      storage?.setItem?.(CACHE_KEY, JSON.stringify({ timestamp: now(), release }));
    } catch {
      // Ignore storage quota/blocked errors
    }
    return { release, source: 'live' };
  } catch {
    return { release: FALLBACK_RELEASE, source: 'fallback' };
  } finally {
    if (timer) clearTimeout(timer);
  }
}
