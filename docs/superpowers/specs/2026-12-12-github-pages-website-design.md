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
  - No external CDNs (system CJK grotesque + monospace font stack, inline/bundled Lucide icons).
- **Anti-Goals:**
  - Never break or show empty links when GitHub API is rate-limited/offline.
  - Never trigger `android-build.yml` or `desktop-build.yml` on website-only changes.
  - Never downplay the legal/compliance disclaimer or "official Releases only" security notice.

## Tech Stack & Design System

- **Stack:** Vite 6 + React 19 + TypeScript + Tailwind CSS v4 + **shadcn/ui** (Radix UI primitives + CVA + Lucide Icons) + **MiSans** (`misans` subsetted WOFF2 webfont bundled at build time, zero font binaries committed to Git), strictly isolated inside `site/`.
- **Design System:** Developer-geek monochrome OKLCH Zinc/Obsidian theme with 1px hairline grids, monospace section indices (`01 //` – `07 //`), and surgical telemetry accents (`--telemetry`, `--signal`, `--caution`).
- **Verification & CI:** `npm run typecheck`, `npm run build` (`base: './'` -> `site/dist/`), `node --test scripts/test-site.mjs`, and `.github/workflows/pages.yml` deploying `site/dist` via GitHub Actions Pages without triggering Android/Desktop CI.
