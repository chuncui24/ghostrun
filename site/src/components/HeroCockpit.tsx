import { useEffect, useMemo, useRef, useState } from 'react';
import { Button, Card, Chip, Label, Separator, Slider, Switch, Tabs, buttonVariants } from '@heroui/react';
import { ArrowRight, DownloadSimple, GithubLogo, Pause, Play, Warning } from '@phosphor-icons/react';
import { simulateHeartRateSeries } from '../lib/sim-engine.js';
import { t } from '../lib/i18n.js';

interface HeroCockpitProps {
  lang: 'zh' | 'en';
  isDark: boolean;
}

export function HeroCockpit({ lang, isDark }: HeroCockpitProps) {
  const canvasRef = useRef<HTMLCanvasElement | null>(null);
  const [paused, setPaused] = useState(() =>
    typeof window !== 'undefined' && window.matchMedia('(prefers-reduced-motion: reduce)').matches,
  );
  const [cadence, setCadence] = useState(172);
  const [stride, setStride] = useState(0.85);
  const [profile, setProfile] = useState<'STANDARD' | 'LOW_FITNESS'>('STANDARD');
  const [jitter, setJitter] = useState(true);
  const [hoverPt, setHoverPt] = useState<{ t: number; hr: number; phase: string } | null>(null);

  const sim = useMemo(
    () =>
      simulateHeartRateSeries({
        cadenceSpm: cadence,
        strideMeters: stride,
        profileKey: profile,
        jitterEnabled: jitter,
      }),
    [cadence, stride, profile, jitter],
  );

  // Sync track animation speed to live simulated speed
  const speedRef = useRef(sim.summary.speedMps);
  speedRef.current = sim.summary.speedMps;

  useEffect(() => {
    const canvas = canvasRef.current;
    if (!canvas) return;
    const ctx = canvas.getContext('2d');
    if (!ctx) return;

    let rafId = 0;
    let progress = 0.34;
    let lastTime = performance.now();

    function pointOnStadium(u: number, w: number, h: number) {
      const padX = 64;
      const padY = 46;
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

      ctx.beginPath();
      for (let i = 0; i <= 120; i++) {
        const p = pointOnStadium(i / 120, w, h);
        if (i === 0) ctx.moveTo(p.x, p.y);
        else ctx.lineTo(p.x, p.y);
      }
      ctx.closePath();
      ctx.strokeStyle = isDark ? 'rgba(255,255,255,0.14)' : 'rgba(15,23,42,0.12)';
      ctx.lineWidth = 6;
      ctx.stroke();

      ctx.beginPath();
      for (let i = 0; i <= 48; i++) {
        const u = progress - 0.28 + (0.28 * i) / 48;
        const p = pointOnStadium(u, w, h);
        if (i === 0) ctx.moveTo(p.x, p.y);
        else ctx.lineTo(p.x, p.y);
      }
      ctx.strokeStyle = isDark ? '#589cff' : '#1967d2';
      ctx.lineWidth = 6;
      ctx.lineCap = 'round';
      ctx.stroke();

      const cur = pointOnStadium(progress, w, h);
      const rx = cur.x + Math.sin(progress * 42) * 2.2;
      const ry = cur.y + Math.cos(progress * 37) * 2.2;

      ctx.beginPath();
      ctx.arc(rx, ry, 16, 0, Math.PI * 2);
      ctx.fillStyle = isDark ? 'rgba(88, 156, 255, 0.24)' : 'rgba(25, 103, 210, 0.16)';
      ctx.fill();

      ctx.beginPath();
      ctx.arc(rx, ry, 6.5, 0, Math.PI * 2);
      ctx.fillStyle = isDark ? '#589cff' : '#1967d2';
      ctx.fill();
      ctx.lineWidth = 2.5;
      ctx.strokeStyle = '#ffffff';
      ctx.stroke();
    }

    function tick(now: number) {
      const dt = Math.min(0.05, (now - lastTime) / 1000);
      lastTime = now;
      if (!paused) {
        progress = (progress + dt * 0.018 * speedRef.current) % 1;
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

  // SVG Chart Geometry
  const W = 600;
  const H = 200;
  const padL = 38;
  const padR = 14;
  const padT = 14;
  const padB = 26;
  const plotW = W - padL - padR;
  const plotH = H - padT - padB;
  const minHr = 50;
  const maxHr = 200;
  const maxT = 900;

  const xOf = (sec: number) => padL + (sec / maxT) * plotW;
  const yOf = (bpm: number) => padT + ((maxHr - bpm) / (maxHr - minHr)) * plotH;

  const pathD = sim.points
    .map((pt, i) => `${i === 0 ? 'M' : 'L'}${xOf(pt.t).toFixed(1)},${yOf(pt.hr).toFixed(1)}`)
    .join(' ');
  const areaD = `${pathD} L${xOf(sim.points[sim.points.length - 1].t).toFixed(1)},${(padT + plotH).toFixed(1)} L${xOf(0).toFixed(1)},${(padT + plotH).toFixed(1)} Z`;
  const steadyY = yOf(sim.summary.steadyTargetHr);

  const phaseLabel = (p: string) => {
    if (p === 'rest') return t(lang, 'phaseRest');
    if (p === 'recovery') return t(lang, 'phaseRecovery');
    return t(lang, 'phaseRun');
  };

  return (
    <section id="hero" className="hero-ambient pt-12 pb-14 sm:pt-16 sm:pb-20">
      <div className="mx-auto max-w-6xl px-4 sm:px-6">
        {/* Centered Editorial Hero */}
        <div className="mx-auto max-w-3xl text-center">
          <Chip variant="soft" color="accent" size="md" className="mb-5 font-semibold">
            <span className="mr-1.5 inline-block h-2 w-2 rounded-full bg-success" aria-hidden="true" />
            {t(lang, 'heroBadge')}
          </Chip>

          <h1 className="mb-4 text-4xl font-extrabold tracking-tight text-foreground sm:text-5xl lg:text-[3.5rem] lg:leading-[1.12]">
            {t(lang, 'heroTitle')}
          </h1>

          <p className="mx-auto mb-7 max-w-2xl text-base leading-relaxed text-muted sm:text-lg">
            {t(lang, 'heroSubtitle')}
          </p>

          <div className="mb-7 flex flex-wrap items-center justify-center gap-3">
            <a href="#download" className={buttonVariants({ variant: 'primary', size: 'lg' })}>
              <DownloadSimple size={18} weight="bold" aria-hidden="true" />
              <span>{t(lang, 'heroCtaPrimary')}</span>
            </a>

            <a
              href="https://github.com/chuncui24/ghostrun"
              target="_blank"
              rel="noopener noreferrer"
              className={buttonVariants({ variant: 'secondary', size: 'lg' })}
            >
              <GithubLogo size={18} weight="fill" aria-hidden="true" />
              <span>{t(lang, 'heroCtaGithub')}</span>
            </a>

            <a href="#quickstart" className={buttonVariants({ variant: 'ghost', size: 'lg' })}>
              <span>{t(lang, 'heroCtaQuickstart')}</span>
              <ArrowRight size={16} aria-hidden="true" />
            </a>
          </div>

          <div className="mx-auto flex flex-wrap items-center justify-center gap-x-4 gap-y-2 text-xs font-medium text-muted">
            <span>{t(lang, 'heroStatMinSdk')}</span>
            <Separator orientation="vertical" className="hidden h-3 sm:block" />
            <span className="tabular">{t(lang, 'heroStatFormula')}</span>
            <Separator orientation="vertical" className="hidden h-3 sm:block" />
            <span>{t(lang, 'heroStatSkins')}</span>
            <Separator orientation="vertical" className="hidden h-3 sm:block" />
            <span>{t(lang, 'heroStatLocal')}</span>
          </div>
        </div>

        {/* Full-Width Interactive Live Cockpit */}
        <div id="cockpit" className="mt-10 scroll-mt-20">
          <Card className="p-4 sm:p-6">
            {/* Top Cockpit Header */}
            <div className="flex flex-wrap items-center justify-between gap-3">
              <div className="flex flex-wrap items-center gap-3">
                <div className="inline-flex items-center gap-2 rounded-full bg-[#101216] px-3.5 py-1.5 text-xs font-semibold text-white shadow-sm">
                  <span className="h-2 w-2 rounded-full bg-[#30d158]" aria-hidden="true" />
                  <span className="tabular">
                    GhostRun · {sim.summary.paceText} · {sim.summary.steadyTargetHr} bpm
                  </span>
                </div>
                <span className="hidden text-xs text-muted md:inline">{t(lang, 'cockpitSub')}</span>
              </div>

              <div className="flex items-center gap-2">
                <Chip size="sm" variant="soft" color="success">
                  WGS-84 ↔ GCJ-02
                </Chip>
                <Button
                  size="sm"
                  variant="tertiary"
                  onPress={() => setPaused((p) => !p)}
                  aria-pressed={paused}
                >
                  {paused ? <Play size={14} weight="fill" aria-hidden="true" /> : <Pause size={14} weight="fill" aria-hidden="true" />}
                  <span>{t(lang, paused ? 'stageResumeMotion' : 'stagePauseMotion')}</span>
                </Button>
              </div>
            </div>

            {/* Cockpit 2-Column Interactive Grid */}
            <div className="grid grid-cols-1 gap-4 lg:grid-cols-[0.95fr_1.05fr]">
              {/* Left: Track Loop Canvas + 4 Telemetry Tiles */}
              <Card variant="secondary" className="justify-between p-4">
                <div className="track-grid-bg overflow-hidden rounded-2xl bg-surface/60">
                  <canvas
                    ref={canvasRef}
                    width={520}
                    height={250}
                    aria-label={t(lang, 'cockpitTitle')}
                    className="block h-auto w-full"
                  />
                </div>

                <div className="grid grid-cols-2 gap-2.5 sm:grid-cols-4">
                  <Card variant="tertiary" className="gap-0.5 p-3">
                    <span className="text-[11px] text-muted">{t(lang, 'stageMetricPace')}</span>
                    <span className="tabular text-sm font-bold text-foreground">{sim.summary.paceText}</span>
                  </Card>
                  <Card variant="tertiary" className="gap-0.5 p-3">
                    <span className="text-[11px] text-muted">{t(lang, 'stageMetricCadence')}</span>
                    <span className="tabular text-sm font-bold text-foreground">{cadence} spm</span>
                  </Card>
                  <Card variant="tertiary" className="gap-0.5 p-3">
                    <span className="text-[11px] text-muted">{t(lang, 'simKpiSteady')}</span>
                    <span className="tabular text-sm font-bold text-foreground">{sim.summary.steadyTargetHr} bpm</span>
                  </Card>
                  <Card variant="tertiary" className="gap-0.5 p-3">
                    <span className="text-[11px] text-muted">{t(lang, 'stageMetricGnss')}</span>
                    <span className="tabular text-sm font-bold text-foreground">14 sats</span>
                  </Card>
                </div>
              </Card>

              {/* Right: Live Physiology Engine */}
              <Card variant="secondary" className="justify-between gap-4 p-4">
                <div className="grid gap-4 sm:grid-cols-2">
                  <Slider
                    value={cadence}
                    minValue={140}
                    maxValue={200}
                    step={1}
                    onChange={(val) => setCadence(Array.isArray(val) ? val[0] : val)}
                  >
                    <Label>{t(lang, 'simCadenceLabel')}</Label>
                    <Slider.Output className="tabular text-accent">
                      {() => `${cadence} spm`}
                    </Slider.Output>
                    <Slider.Track>
                      <Slider.Fill />
                      <Slider.Thumb />
                    </Slider.Track>
                  </Slider>

                  <Slider
                    value={Math.round(stride * 100)}
                    minValue={65}
                    maxValue={115}
                    step={1}
                    onChange={(val) => {
                      const v = Array.isArray(val) ? val[0] : val;
                      setStride(Number((v / 100).toFixed(2)));
                    }}
                  >
                    <Label>{t(lang, 'simStrideLabel')}</Label>
                    <Slider.Output className="tabular text-accent">
                      {() => `${stride.toFixed(2)} m`}
                    </Slider.Output>
                    <Slider.Track>
                      <Slider.Fill />
                      <Slider.Thumb />
                    </Slider.Track>
                  </Slider>
                </div>

                <div className="flex flex-wrap items-center justify-between gap-3">
                  <Tabs
                    selectedKey={profile}
                    onSelectionChange={(key) => setProfile(String(key) as 'STANDARD' | 'LOW_FITNESS')}
                    aria-label={t(lang, 'simProfileLabel')}
                    className="w-full max-w-full sm:w-auto"
                  >
                    <Tabs.ListContainer className="max-w-full">
                      <Tabs.List className="w-full sm:w-auto">
                        <Tabs.Tab id="STANDARD" className="flex-1 whitespace-nowrap text-center text-xs sm:flex-initial">
                          {t(lang, 'simProfileStandard')}
                          <Tabs.Indicator />
                        </Tabs.Tab>
                        <Tabs.Tab id="LOW_FITNESS" className="flex-1 whitespace-nowrap text-center text-xs sm:flex-initial">
                          {t(lang, 'simProfileLow')}
                          <Tabs.Indicator />
                        </Tabs.Tab>
                      </Tabs.List>
                    </Tabs.ListContainer>
                  </Tabs>

                  <Switch isSelected={jitter} onChange={setJitter}>
                    <Switch.Control>
                      <Switch.Thumb />
                    </Switch.Control>
                    <Switch.Content className="text-xs font-medium text-muted">
                      {t(lang, 'simJitterLabel')}
                    </Switch.Content>
                  </Switch>
                </div>

                <div className="rounded-2xl bg-surface/70 p-3">
                  <svg
                    viewBox={`0 0 ${W} ${H}`}
                    role="img"
                    aria-label={t(lang, 'simTitle')}
                    className="block h-auto w-full"
                    onPointerMove={(e) => {
                      const rect = e.currentTarget.getBoundingClientRect();
                      const relX = Math.max(
                        0,
                        Math.min(1, (e.clientX - rect.left - padL * (rect.width / W)) / ((rect.width * plotW) / W)),
                      );
                      const sec = Math.round((relX * 900) / 5) * 5;
                      const pt = sim.points.find((p) => p.t >= sec) ?? sim.points[sim.points.length - 1];
                      if (pt) setHoverPt(pt);
                    }}
                    onPointerLeave={() => setHoverPt(null)}
                  >
                    <defs>
                      <linearGradient id="cockpitHrGrad" x1="0" y1="0" x2="0" y2="1">
                        <stop offset="0%" stopColor="var(--accent)" stopOpacity="0.3" />
                        <stop offset="100%" stopColor="var(--accent)" stopOpacity="0.02" />
                      </linearGradient>
                    </defs>
                    <rect x={xOf(60)} y={padT} width={xOf(720) - xOf(60)} height={plotH} fill="var(--accent)" fillOpacity="0.05" />
                    <rect x={xOf(720)} y={padT} width={xOf(900) - xOf(720)} height={plotH} fill="var(--success)" fillOpacity="0.06" />

                    {[60, 100, 140, 180].map((bpm) => (
                      <g key={bpm}>
                        <line x1={padL} y1={yOf(bpm)} x2={W - padR} y2={yOf(bpm)} stroke="currentColor" strokeOpacity="0.08" />
                        <text x={padL - 8} y={yOf(bpm) + 4} textAnchor="end" fontSize="10.5" fill="currentColor" opacity="0.55">
                          {bpm}
                        </text>
                      </g>
                    ))}

                    {[0, 3, 6, 9, 12, 15].map((m) => (
                      <text key={m} x={xOf(m * 60)} y={H - 6} textAnchor="middle" fontSize="10.5" fill="currentColor" opacity="0.55">
                        {m}m
                      </text>
                    ))}

                    <line x1={padL} y1={steadyY} x2={W - padR} y2={steadyY} stroke="var(--warning)" strokeDasharray="5 4" strokeWidth="1.5" />
                    <path d={areaD} fill="url(#cockpitHrGrad)" />
                    <path d={pathD} fill="none" stroke="var(--accent)" strokeWidth="2.5" strokeLinejoin="round" />

                    {hoverPt && (
                      <g>
                        <line
                          x1={xOf(hoverPt.t)}
                          y1={padT}
                          x2={xOf(hoverPt.t)}
                          y2={padT + plotH}
                          stroke="currentColor"
                          strokeOpacity="0.25"
                          strokeDasharray="3 3"
                        />
                        <circle cx={xOf(hoverPt.t)} cy={yOf(hoverPt.hr)} r={4.5} fill="var(--accent)" stroke="#fff" strokeWidth={1.5} />
                      </g>
                    )}
                  </svg>

                  <div className="mt-1 flex flex-wrap items-center justify-between gap-2 text-xs text-muted">
                    <div className="flex gap-3 tabular">
                      <span>{t(lang, 'simKpiSpeed')}: <strong className="text-foreground">{sim.summary.speedMps.toFixed(2)} m/s</strong></span>
                      <span>{t(lang, 'simKpiDrift')}: <strong className="text-foreground">+{sim.summary.finalDrift.toFixed(1)} bpm</strong></span>
                      <span>{t(lang, 'simKpiRecovery')}: <strong className="text-foreground">{sim.summary.endRecoveryHr} bpm</strong></span>
                    </div>
                    <span className="tabular font-medium text-accent" aria-live="polite">
                      {hoverPt ? `${(hoverPt.t / 60).toFixed(1)} min · ${hoverPt.hr} bpm (${phaseLabel(hoverPt.phase)})` : ''}
                    </span>
                  </div>
                </div>
              </Card>
            </div>
          </Card>

          <p className="mt-3 flex items-center justify-center gap-2 text-center text-xs text-muted" role="note">
            <Warning size={14} weight="fill" className="shrink-0 text-warning" aria-hidden="true" />
            <span>{t(lang, 'heroDisclaimer')}</span>
          </p>
        </div>
      </div>
    </section>
  );
}
