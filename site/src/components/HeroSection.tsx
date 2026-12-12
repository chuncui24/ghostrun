import { useEffect, useRef, useState } from 'react';
import { Button, Card, Chip } from '@heroui/react';
import { ArrowRight, DownloadSimple, Pause, Play, Warning } from '@phosphor-icons/react';
import { computeSpeedMps, formatPace } from '../lib/sim-engine.js';
import { t } from '../lib/i18n.js';

interface HeroSectionProps {
  lang: 'zh' | 'en';
  isDark: boolean;
}

export function HeroSection({ lang, isDark }: HeroSectionProps) {
  const canvasRef = useRef<HTMLCanvasElement | null>(null);
  const [paused, setPaused] = useState(() =>
    typeof window !== 'undefined' && window.matchMedia('(prefers-reduced-motion: reduce)').matches,
  );
  const [metrics, setMetrics] = useState({
    pace: "6'49\"/km",
    cadence: '172 spm',
    hr: '144 bpm',
    gnss: '14 sats',
  });

  useEffect(() => {
    const canvas = canvasRef.current;
    if (!canvas) return;
    const ctx = canvas.getContext('2d');
    if (!ctx) return;

    let rafId = 0;
    let progress = 0.34;
    let lastTime = performance.now();
    let metricAccum = 0;

    function pointOnStadium(u: number, w: number, h: number) {
      const padX = 72;
      const padY = 54;
      const r = (h - padY * 2) / 2;
      const straight = w - padX * 2 - r * 2;
      const arc = Math.PI * r;
      const total = straight * 2 + arc * 2;
      let d = (((u % 1) + 1) % 1) * total;

      const leftX = padX + r;
      const rightX = w - padX - r;
      const topY = padY;
      const botY = h - padY;
      const midY = h / 2;

      if (d < straight) return { x: leftX + d, y: topY };
      d -= straight;
      if (d < arc) {
        const a = -Math.PI / 2 + (d / arc) * Math.PI;
        return { x: rightX + Math.cos(a) * r, y: midY + Math.sin(a) * r };
      }
      d -= arc;
      if (d < straight) return { x: rightX - d, y: botY };
      d -= straight;
      const a = Math.PI / 2 + (d / arc) * Math.PI;
      return { x: leftX + Math.cos(a) * r, y: midY + Math.sin(a) * r };
    }

    function draw() {
      if (!canvas || !ctx) return;
      const w = canvas.width;
      const h = canvas.height;
      ctx.clearRect(0, 0, w, h);

      ctx.strokeStyle = isDark ? 'rgba(255,255,255,0.06)' : 'rgba(15,23,42,0.06)';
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

      ctx.beginPath();
      for (let i = 0; i <= 120; i++) {
        const p = pointOnStadium(i / 120, w, h);
        if (i === 0) ctx.moveTo(p.x, p.y);
        else ctx.lineTo(p.x, p.y);
      }
      ctx.closePath();
      ctx.strokeStyle = isDark ? 'rgba(255,255,255,0.16)' : 'rgba(15,23,42,0.14)';
      ctx.lineWidth = 6;
      ctx.stroke();

      ctx.beginPath();
      for (let i = 0; i <= 48; i++) {
        const u = progress - 0.28 + (0.28 * i) / 48;
        const p = pointOnStadium(u, w, h);
        if (i === 0) ctx.moveTo(p.x, p.y);
        else ctx.lineTo(p.x, p.y);
      }
      ctx.strokeStyle = isDark ? '#4c95ff' : '#1967d2';
      ctx.lineWidth = 6;
      ctx.lineCap = 'round';
      ctx.stroke();

      const cur = pointOnStadium(progress, w, h);
      const rx = cur.x + Math.sin(progress * 42) * 2.5;
      const ry = cur.y + Math.cos(progress * 37) * 2.5;

      ctx.beginPath();
      ctx.arc(rx, ry, 16, 0, Math.PI * 2);
      ctx.fillStyle = isDark ? 'rgba(76, 149, 255, 0.22)' : 'rgba(25, 103, 210, 0.16)';
      ctx.fill();

      ctx.beginPath();
      ctx.arc(rx, ry, 6.5, 0, Math.PI * 2);
      ctx.fillStyle = isDark ? '#4c95ff' : '#1967d2';
      ctx.fill();
      ctx.lineWidth = 2.5;
      ctx.strokeStyle = '#ffffff';
      ctx.stroke();
    }

    function tick(now: number) {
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
          setMetrics({
            pace: formatPace(speed),
            cadence: `${cad} spm`,
            hr: `${hr} bpm`,
            gnss: `${sats} sats`,
          });
        }
        draw();
        rafId = requestAnimationFrame(tick);
      } else {
        draw();
      }
    }

    draw();
    if (!paused) rafId = requestAnimationFrame(tick);
    return () => cancelAnimationFrame(rafId);
  }, [paused, isDark]);

  return (
    <section id="hero" className="hero-glow border-b border-border/50 py-12 sm:py-16 lg:py-20">
      <div className="mx-auto grid max-w-6xl items-center gap-10 px-4 sm:px-6 lg:grid-cols-[1.05fr_0.95fr]">
        <div>
          <Chip variant="soft" color="accent" className="mb-4 font-semibold">
            {t(lang, 'heroBadge')}
          </Chip>

          <h1 className="mb-4 text-3xl font-extrabold tracking-tight text-foreground sm:text-5xl sm:leading-[1.12]">
            {t(lang, 'heroTitle')}
          </h1>

          <p className="mb-6 max-w-xl text-base leading-relaxed text-muted sm:text-lg">
            {t(lang, 'heroSubtitle')}
          </p>

          <div className="mb-6 flex flex-wrap items-center gap-3">
            <a
              href="#download"
              className="inline-flex h-11 items-center gap-2 rounded-xl bg-accent px-5 text-sm font-semibold text-accent-foreground shadow-sm transition-opacity hover:opacity-90"
            >
              <DownloadSimple size={18} weight="bold" aria-hidden="true" />
              <span>{t(lang, 'heroCtaPrimary')}</span>
            </a>

            <a
              href="https://github.com/chuncui24/ghostrun"
              target="_blank"
              rel="noopener noreferrer"
              className="inline-flex h-11 items-center gap-2 rounded-xl border border-border bg-surface px-5 text-sm font-semibold text-foreground transition-colors hover:bg-default"
            >
              <span>{t(lang, 'heroCtaGithub')}</span>
            </a>

            <a
              href="#quickstart"
              className="inline-flex h-11 items-center gap-1.5 rounded-xl px-4 text-sm font-semibold text-accent transition-colors hover:bg-accent/10"
            >
              <span>{t(lang, 'heroCtaQuickstart')}</span>
              <ArrowRight size={16} aria-hidden="true" />
            </a>
          </div>

          <div
            role="note"
            className="flex items-start gap-2.5 rounded-xl border border-warning/35 bg-warning/10 px-3.5 py-2.5 text-xs leading-relaxed text-foreground/85"
          >
            <Warning size={16} weight="fill" className="mt-0.5 shrink-0 text-warning" aria-hidden="true" />
            <span>{t(lang, 'heroDisclaimer')}</span>
          </div>
        </div>

        <Card className="border border-border/80 bg-surface/90 p-4 shadow-lg backdrop-blur-sm">
          <div className="mb-3 flex items-center justify-between gap-2">
            <div className="inline-flex items-center gap-2 rounded-full bg-[#14161a] px-3 py-1 text-xs font-semibold text-[#f2f4f8]">
              <span className="h-2 w-2 rounded-full bg-[#30d158]" aria-hidden="true" />
              <span>{t(lang, 'stageIslandText')}</span>
            </div>

            <Button
              size="sm"
              variant="outline"
              onPress={() => setPaused((p) => !p)}
              aria-pressed={paused}
              className="rounded-lg text-xs font-semibold"
            >
              {paused ? <Play size={14} weight="fill" aria-hidden="true" /> : <Pause size={14} weight="fill" aria-hidden="true" />}
              <span>{t(lang, paused ? 'stageResumeMotion' : 'stagePauseMotion')}</span>
            </Button>
          </div>

          <div className="mb-3 overflow-hidden rounded-2xl border border-border/70 bg-default/40">
            <canvas
              ref={canvasRef}
              width={560}
              height={290}
              aria-label={t(lang, 'stageIslandText')}
              className="block h-auto w-full"
            />
          </div>

          <div className="grid grid-cols-2 gap-2 sm:grid-cols-4">
            <div className="rounded-xl bg-default/60 px-3 py-2">
              <div className="text-[11px] text-muted">{t(lang, 'stageMetricPace')}</div>
              <div className="tabular text-sm font-bold text-foreground">{metrics.pace}</div>
            </div>
            <div className="rounded-xl bg-default/60 px-3 py-2">
              <div className="text-[11px] text-muted">{t(lang, 'stageMetricCadence')}</div>
              <div className="tabular text-sm font-bold text-foreground">{metrics.cadence}</div>
            </div>
            <div className="rounded-xl bg-default/60 px-3 py-2">
              <div className="text-[11px] text-muted">{t(lang, 'stageMetricHr')}</div>
              <div className="tabular text-sm font-bold text-foreground">{metrics.hr}</div>
            </div>
            <div className="rounded-xl bg-default/60 px-3 py-2">
              <div className="text-[11px] text-muted">{t(lang, 'stageMetricGnss')}</div>
              <div className="tabular text-sm font-bold text-foreground">{metrics.gnss}</div>
            </div>
          </div>
        </Card>
      </div>
    </section>
  );
}
