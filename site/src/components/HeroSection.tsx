import { useEffect, useRef, useState } from 'react';
import { ArrowRight, Check, Copy, Download, Pause, Play, Terminal } from 'lucide-react';
import { Badge } from '@/components/ui/badge';
import { Button } from '@/components/ui/button';
import { computeSpeedMps, formatPace } from '@/lib/sim-engine.js';
import { t } from '@/lib/i18n.js';

interface HeroSectionProps {
  lang: 'zh' | 'en';
  isDark: boolean;
}

export function HeroSection({ lang, isDark }: HeroSectionProps) {
  const canvasRef = useRef<HTMLCanvasElement | null>(null);
  const [paused, setPaused] = useState(() =>
    typeof window !== 'undefined' && window.matchMedia('(prefers-reduced-motion: reduce)').matches,
  );
  const [copiedClone, setCopiedClone] = useState(false);
  const [metrics, setMetrics] = useState({
    pace: "6'49\"/km",
    cadence: '172 spm',
    hr: '144 bpm',
    sats: '14 sats',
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
      const padX = 64;
      const padY = 44;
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

      ctx.strokeStyle = isDark ? 'rgba(255,255,255,0.06)' : 'rgba(0,0,0,0.06)';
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
      ctx.strokeStyle = isDark ? 'rgba(255,255,255,0.16)' : 'rgba(0,0,0,0.14)';
      ctx.lineWidth = 5;
      ctx.stroke();

      ctx.beginPath();
      for (let i = 0; i <= 48; i++) {
        const u = progress - 0.28 + (0.28 * i) / 48;
        const p = pointOnStadium(u, w, h);
        if (i === 0) ctx.moveTo(p.x, p.y);
        else ctx.lineTo(p.x, p.y);
      }
      ctx.strokeStyle = isDark ? '#589cff' : '#1967d2';
      ctx.lineWidth = 5;
      ctx.lineCap = 'round';
      ctx.stroke();

      const cur = pointOnStadium(progress, w, h);
      const rx = cur.x + Math.sin(progress * 42) * 2.2;
      const ry = cur.y + Math.cos(progress * 37) * 2.2;

      ctx.beginPath();
      ctx.arc(rx, ry, 14, 0, Math.PI * 2);
      ctx.fillStyle = isDark ? 'rgba(88, 156, 255, 0.22)' : 'rgba(25, 103, 210, 0.16)';
      ctx.fill();

      ctx.beginPath();
      ctx.arc(rx, ry, 5.5, 0, Math.PI * 2);
      ctx.fillStyle = isDark ? '#589cff' : '#1967d2';
      ctx.fill();
      ctx.lineWidth = 2;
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
            sats: `${sats} sats`,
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
    <section id="hero" className="dot-grid-bg border-b border-border py-14 sm:py-20">
      <div className="mx-auto grid max-w-6xl items-center gap-10 px-4 sm:px-6 lg:grid-cols-[1.08fr_0.92fr]">
        <div className="min-w-0">
          <Badge variant="outline" className="mb-5 gap-2 bg-background font-mono text-[11px]">
            <span className="h-1.5 w-1.5 rounded-full bg-signal" aria-hidden="true" />
            {t(lang, 'heroBadge')}
          </Badge>

          <h1 className="mb-4 text-3xl font-bold tracking-tight text-foreground sm:text-5xl sm:leading-[1.1]">
            {t(lang, 'heroTitle')}
          </h1>

          <p className="mb-6 max-w-xl text-sm leading-relaxed text-muted-foreground sm:text-base">
            {t(lang, 'heroSubtitle')}
          </p>

          <div className="mb-5 flex flex-wrap items-center gap-2.5">
            <Button size="lg" asChild>
              <a href="#releases">
                <Download aria-hidden="true" />
                <span>{t(lang, 'heroCtaPrimary')}</span>
              </a>
            </Button>

            <Button size="lg" variant="outline" asChild>
              <a href="https://github.com/chuncui24/ghostrun" target="_blank" rel="noopener noreferrer">
                <span>{t(lang, 'heroCtaGithub')}</span>
              </a>
            </Button>

            <Button size="lg" variant="ghost" asChild>
              <a href="#setup">
                <span>{t(lang, 'heroCtaQuickstart')}</span>
                <ArrowRight aria-hidden="true" />
              </a>
            </Button>
          </div>

          <div className="mb-5 flex w-full max-w-md min-w-0 items-center justify-between gap-2 rounded-lg border border-border bg-card px-3 py-2 font-mono text-xs">
            <span className="flex min-w-0 flex-1 items-center gap-2 text-muted-foreground">
              <Terminal className="h-3.5 w-3.5 shrink-0 text-telemetry" aria-hidden="true" />
              <code className="truncate">git clone https://github.com/chuncui24/ghostrun.git</code>
            </span>
            <Button
              size="icon"
              variant="ghost"
              className="h-7 w-7 shrink-0"
              aria-label={t(lang, copiedClone ? 'dlLinuxCopied' : 'dlLinuxCopy')}
              onClick={async () => {
                try {
                  await navigator.clipboard.writeText('git clone https://github.com/chuncui24/ghostrun.git');
                  setCopiedClone(true);
                  setTimeout(() => setCopiedClone(false), 1800);
                } catch {}
              }}
            >
              {copiedClone ? <Check className="h-3.5 w-3.5 text-signal" /> : <Copy className="h-3.5 w-3.5" />}
            </Button>
          </div>

          <div className="grid max-w-lg grid-cols-2 gap-2 font-mono text-[11px] text-muted-foreground sm:grid-cols-4">
            <div className="rounded-md border border-border bg-card px-2.5 py-1.5">{t(lang, 'heroStatMinSdk')}</div>
            <div className="rounded-md border border-border bg-card px-2.5 py-1.5">{t(lang, 'heroStatFormula')}</div>
            <div className="rounded-md border border-border bg-card px-2.5 py-1.5">{t(lang, 'heroStatSkins')}</div>
            <div className="rounded-md border border-border bg-card px-2.5 py-1.5">{t(lang, 'heroStatLocal')}</div>
          </div>
        </div>

        {/* Telemetry Inspector Window */}
        <div className="min-w-0 overflow-hidden rounded-xl border border-border bg-card shadow-sm">
          <div className="flex items-center justify-between border-b border-border bg-muted/50 px-3.5 py-2 font-mono text-[11px]">
            <div className="flex items-center gap-2 text-muted-foreground">
              <span className="h-2 w-2 rounded-full bg-signal" aria-hidden="true" />
              <span>ghostrun-sim :: 127.0.0.1:8788</span>
            </div>
            <Button
              size="sm"
              variant="ghost"
              className="h-6 px-2 font-mono text-[11px]"
              onClick={() => setPaused((p) => !p)}
              aria-pressed={paused}
            >
              {paused ? <Play className="h-3 w-3" aria-hidden="true" /> : <Pause className="h-3 w-3" aria-hidden="true" />}
              <span>{t(lang, paused ? 'stageResumeMotion' : 'stagePauseMotion')}</span>
            </Button>
          </div>

          <div className="bg-background/60 p-3">
            <canvas
              ref={canvasRef}
              width={520}
              height={240}
              aria-label={t(lang, 'stageIslandText')}
              className="block h-auto w-full rounded-lg border border-border/60"
            />
          </div>

          <div className="grid grid-cols-2 divide-x divide-y divide-border border-t border-border sm:grid-cols-4 sm:divide-y-0">
            <div className="px-3 py-2.5">
              <div className="font-mono text-[10px] uppercase text-muted-foreground">{t(lang, 'stageMetricPace')}</div>
              <div className="tabular font-mono text-xs font-bold">{metrics.pace}</div>
            </div>
            <div className="px-3 py-2.5">
              <div className="font-mono text-[10px] uppercase text-muted-foreground">{t(lang, 'stageMetricCadence')}</div>
              <div className="tabular font-mono text-xs font-bold">{metrics.cadence}</div>
            </div>
            <div className="px-3 py-2.5">
              <div className="font-mono text-[10px] uppercase text-muted-foreground">{t(lang, 'stageMetricHr')}</div>
              <div className="tabular font-mono text-xs font-bold text-telemetry">{metrics.hr}</div>
            </div>
            <div className="px-3 py-2.5">
              <div className="font-mono text-[10px] uppercase text-muted-foreground">{t(lang, 'stageMetricGnss')}</div>
              <div className="tabular font-mono text-xs font-bold text-signal">{metrics.sats}</div>
            </div>
          </div>
        </div>
      </div>
    </section>
  );
}
