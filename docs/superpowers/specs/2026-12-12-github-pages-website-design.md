# GhostRun GitHub Pages Official Website Design Spec

## Intent & Why

Provide an official, fast-loading product website hosted on GitHub Pages (`https://chuncui24.github.io/ghostrun/`) so first-time users can immediately understand GhostRun's value, explore its physiological simulation engine and 3 native UI skins, download the right release artifact (Android APK, Windows x64, Windows ARM64, or Linux local build instructions), and complete the 5-step setup without getting lost in GitHub repository internals.

## Goals, Non-Goals & Anti-Goals

- **Goals:**
  - Auto-sync latest GitHub Releases (`chuncui24/ghostrun`) with 5-minute `sessionStorage` caching and graceful fallback to `v0.6.16` + `releases/latest`.
  - Highlight Windows ARM64 (`win-arm64.zip`) vs Windows x64 (`win-x64.zip`) clearly (issue #96).
  - Showcase interactive physiological heart-rate & cadence simulation (using real parameters from `core/sim/HeartRateModel.kt` and `SimulationConfig.kt`) and Miuix / MD3E / COUI skin previews.
  - Support Simplified Chinese (default) and English (`中 / EN`), plus Light/Dark theme following system preference with manual override.
- **Non-Goals:**
  - No multi-page documentation site or full-text search (deep docs remain in `README.md`, `CREDENTIALS.md`, `SECURITY.md`, `AGENTS.md`).
  - No npm/Node build pipeline or external CDNs.
- **Anti-Goals:**
  - Never break or show empty links when GitHub API is rate-limited/offline.
  - Never trigger `android-build.yml` or `desktop-build.yml` on website-only changes.
  - Never downplay the legal/compliance disclaimer or "official Releases only" security notice.

## Approaches Considered & Chosen

- **Approach 1 (Chosen): Zero-build static HTML/CSS/ES Modules in `site/`** — zero `node_modules`, instant GitHub Pages deployment, full visual control, and pure JS logic modules testable with `node --test`.
- **Approach 2: VitePress** — rejected because it adds Node/Vue build tooling for a single-page product showcase.
- **Approach 3: Astro** — rejected as unnecessary build overhead for current scope.

## Structure & Technical Decisions

- `site/` self-contained with relative `./` paths, `.nojekyll`, `assets/ghostrun-icon.png`, `assets/favicon.svg`.
- `.github/workflows/pages.yml` deploys `site/` only on `site/**`, `scripts/test-site.mjs`, or `pages.yml` changes.
- WCAG AA contrast (`#1967D2` for filled white-text CTAs; `#277AF7` for accents/borders).
- Native `<details>` FAQ accordion, `popover="auto"` responsive navbar, and `color-scheme` + `<meta name="color-scheme">` dark mode toggle.
