import { useMemo, useState } from 'react';
import { Slider } from '@/components/ui/slider';
import { Switch } from '@/components/ui/switch';
import { Tabs, TabsList, TabsTrigger } from '@/components/ui/tabs';
import { simulateHeartRateSeries } from '@/lib/sim-engine.js';
import { t } from '@/lib/i18n.js';

interface PhysiologyWorkbenchProps {
  lang: 'zh' | 'en';
}

export function PhysiologyWorkbench({ lang }: PhysiologyWorkbenchProps) {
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

  const W = 620;
  const H = 220;
  const padL = 40;
  const padR = 14;
  const padT = 16;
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
    <section id="workbench" className="py-14 sm:py-18">
      <div className="mx-auto max-w-6xl px-4 sm:px-6">
        <header className="mb-8 max-w-2xl">
          <p className="mb-1.5 font-mono text-xs font-semibold tracking-wider text-telemetry uppercase">
            01 // {t(lang, 'labEyebrow')}
          </p>
          <h2 className="mb-2 text-2xl font-bold tracking-tight sm:text-3xl">{t(lang, 'simTitle')}</h2>
          <p className="text-sm text-muted-foreground">{t(lang, 'labDesc')}</p>
        </header>

        <div className="overflow-hidden rounded-xl border border-border bg-card">
          <div className="grid grid-cols-1 divide-y divide-border lg:grid-cols-[320px_1fr] lg:divide-x lg:divide-y-0">
            {/* Left Inspector Controls */}
            <div className="flex flex-col justify-between gap-5 p-5">
              <div className="space-y-5">
                <div>
                  <div className="mb-2 flex items-center justify-between text-xs font-medium">
                    <span>{t(lang, 'simCadenceLabel')}</span>
                    <span className="tabular font-mono font-semibold text-telemetry">{cadence} spm</span>
                  </div>
                  <Slider
                    value={[cadence]}
                    min={140}
                    max={200}
                    step={1}
                    aria-label={t(lang, 'simCadenceLabel')}
                    onValueChange={([v]) => setCadence(v)}
                  />
                </div>

                <div>
                  <div className="mb-2 flex items-center justify-between text-xs font-medium">
                    <span>{t(lang, 'simStrideLabel')}</span>
                    <span className="tabular font-mono font-semibold text-telemetry">{stride.toFixed(2)} m</span>
                  </div>
                  <Slider
                    value={[Math.round(stride * 100)]}
                    min={65}
                    max={115}
                    step={1}
                    aria-label={t(lang, 'simStrideLabel')}
                    onValueChange={([v]) => setStride(Number((v / 100).toFixed(2)))}
                  />
                </div>

                <div>
                  <div className="mb-2 text-xs font-medium">{t(lang, 'simProfileLabel')}</div>
                  <Tabs
                    value={profile}
                    onValueChange={(v) => setProfile(v as 'STANDARD' | 'LOW_FITNESS')}
                  >
                    <TabsList className="grid w-full grid-cols-2">
                      <TabsTrigger value="STANDARD">
                        {lang === 'zh' ? '一般体质' : 'Standard'}
                      </TabsTrigger>
                      <TabsTrigger value="LOW_FITNESS">
                        {lang === 'zh' ? '体质较弱' : 'Low Fitness'}
                      </TabsTrigger>
                    </TabsList>
                  </Tabs>
                </div>

                <label className="flex cursor-pointer items-center justify-between gap-3 rounded-lg border border-border bg-muted/40 px-3 py-2.5 text-xs">
                  <span className="font-medium text-foreground">{t(lang, 'simJitterLabel')}</span>
                  <Switch checked={jitter} onCheckedChange={setJitter} />
                </label>
              </div>

              <div className="rounded-lg border border-border bg-muted/40 px-3 py-2 font-mono text-[11px] text-muted-foreground">
                <div>v = cadence / 60 × stride</div>
                <div className="tabular mt-0.5 font-semibold text-foreground">
                  {cadence} / 60 × {stride.toFixed(2)} = {sim.summary.speedMps.toFixed(2)} m/s
                </div>
              </div>
            </div>

            {/* Right Oscilloscope Chart */}
            <div className="flex flex-col justify-between">
              <div className="p-4 sm:p-5">
                <div className="mb-2 flex items-center justify-between font-mono text-[11px] text-muted-foreground">
                  <span>HeartRateModel.kt ({profile})</span>
                  <span className="tabular text-telemetry" aria-live="polite">
                    {hoverPt ? `${(hoverPt.t / 60).toFixed(1)} min · ${hoverPt.hr} bpm (${phaseLabel(hoverPt.phase)})` : '15 min'}
                  </span>
                </div>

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
                    <linearGradient id="shadcnHrGrad" x1="0" y1="0" x2="0" y2="1">
                      <stop offset="0%" stopColor="var(--telemetry)" stopOpacity="0.24" />
                      <stop offset="100%" stopColor="var(--telemetry)" stopOpacity="0.01" />
                    </linearGradient>
                  </defs>

                  <rect x={xOf(60)} y={padT} width={xOf(720) - xOf(60)} height={plotH} fill="var(--telemetry)" fillOpacity="0.04" />
                  <rect x={xOf(720)} y={padT} width={xOf(900) - xOf(720)} height={plotH} fill="var(--signal)" fillOpacity="0.05" />

                  {[60, 100, 140, 180].map((bpm) => (
                    <g key={bpm}>
                      <line x1={padL} y1={yOf(bpm)} x2={W - padR} y2={yOf(bpm)} stroke="currentColor" strokeOpacity="0.08" strokeDasharray="3 3" />
                      <text x={padL - 8} y={yOf(bpm) + 4} textAnchor="end" fontSize="10" fontFamily="var(--font-mono)" fill="currentColor" opacity="0.55">
                        {bpm}
                      </text>
                    </g>
                  ))}

                  {[0, 3, 6, 9, 12, 15].map((m) => (
                    <text key={m} x={xOf(m * 60)} y={H - 6} textAnchor="middle" fontSize="10" fontFamily="var(--font-mono)" fill="currentColor" opacity="0.55">
                      {m}m
                    </text>
                  ))}

                  <line x1={padL} y1={steadyY} x2={W - padR} y2={steadyY} stroke="var(--caution)" strokeDasharray="5 4" strokeWidth="1.5" />
                  <path d={areaD} fill="url(#shadcnHrGrad)" />
                  <path d={pathD} fill="none" stroke="var(--telemetry)" strokeWidth="2.2" strokeLinejoin="round" />

                  {hoverPt && (
                    <g>
                      <line x1={xOf(hoverPt.t)} y1={padT} x2={xOf(hoverPt.t)} y2={padT + plotH} stroke="currentColor" strokeOpacity="0.3" strokeDasharray="3 3" />
                      <circle cx={xOf(hoverPt.t)} cy={yOf(hoverPt.hr)} r={4} fill="var(--telemetry)" stroke="var(--background)" strokeWidth={1.5} />
                    </g>
                  )}
                </svg>
              </div>

              <div className="grid grid-cols-2 divide-x divide-y divide-border border-t border-border sm:grid-cols-5 sm:divide-y-0">
                <div className="px-3.5 py-2.5">
                  <div className="font-mono text-[10px] uppercase text-muted-foreground">{t(lang, 'simKpiSpeed')}</div>
                  <div className="tabular font-mono text-sm font-bold">{sim.summary.speedMps.toFixed(2)} m/s</div>
                </div>
                <div className="px-3.5 py-2.5">
                  <div className="font-mono text-[10px] uppercase text-muted-foreground">{t(lang, 'simKpiPace')}</div>
                  <div className="tabular font-mono text-sm font-bold">{sim.summary.paceText}</div>
                </div>
                <div className="px-3.5 py-2.5">
                  <div className="font-mono text-[10px] uppercase text-muted-foreground">{t(lang, 'simKpiSteady')}</div>
                  <div className="tabular font-mono text-sm font-bold text-telemetry">{sim.summary.steadyTargetHr} bpm</div>
                </div>
                <div className="px-3.5 py-2.5">
                  <div className="font-mono text-[10px] uppercase text-muted-foreground">{t(lang, 'simKpiDrift')}</div>
                  <div className="tabular font-mono text-sm font-bold">+{sim.summary.finalDrift.toFixed(1)} bpm</div>
                </div>
                <div className="col-span-2 px-3.5 py-2.5 sm:col-span-1">
                  <div className="font-mono text-[10px] uppercase text-muted-foreground">{t(lang, 'simKpiRecovery')}</div>
                  <div className="tabular font-mono text-sm font-bold text-signal">{sim.summary.endRecoveryHr} bpm</div>
                </div>
              </div>
            </div>
          </div>
        </div>
      </div>
    </section>
  );
}
