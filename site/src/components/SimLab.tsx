import { useMemo, useState } from 'react';
import { Card, Label, Slider, Switch, Tabs } from '@heroui/react';
import { simulateHeartRateSeries } from '../lib/sim-engine.js';
import { t } from '../lib/i18n.js';

interface SimLabProps {
  lang: 'zh' | 'en';
}

export function SimLab({ lang }: SimLabProps) {
  const [cadence, setCadence] = useState(172);
  const [stride, setStride] = useState(0.85);
  const [profile, setProfile] = useState<'STANDARD' | 'LOW_FITNESS'>('STANDARD');
  const [jitter, setJitter] = useState(true);
  const [readout, setReadout] = useState('');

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

  const xOf = (sec: number) => padL + (sec / maxT) * plotW;
  const yOf = (bpm: number) => padT + ((maxHr - bpm) / (maxHr - minHr)) * plotH;

  const pathD = sim.points
    .map((pt, i) => `${i === 0 ? 'M' : 'L'}${xOf(pt.t).toFixed(1)},${yOf(pt.hr).toFixed(1)}`)
    .join(' ');

  const areaD = `${pathD} L${xOf(sim.points[sim.points.length - 1].t).toFixed(1)},${(padT + plotH).toFixed(1)} L${xOf(0).toFixed(1)},${(padT + plotH).toFixed(1)} Z`;
  const steadyY = yOf(sim.summary.steadyTargetHr);

  return (
    <Card className="border border-border/80 bg-surface p-5 sm:p-6">
      <Card.Header className="mb-4 p-0">
        <Card.Title className="text-lg font-bold">{t(lang, 'simTitle')}</Card.Title>
      </Card.Header>

      <Card.Content className="flex flex-col gap-5 p-0">
        <div className="grid gap-4 sm:grid-cols-2">
          <Slider
            value={cadence}
            minValue={140}
            maxValue={200}
            step={1}
            onChange={(val) => setCadence(Array.isArray(val) ? val[0] : val)}
          >
            <div className="flex items-center justify-between text-sm font-semibold">
              <Label>{t(lang, 'simCadenceLabel')}</Label>
              <Slider.Output className="tabular text-accent">
                {() => `${cadence} spm`}
              </Slider.Output>
            </div>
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
            <div className="flex items-center justify-between text-sm font-semibold">
              <Label>{t(lang, 'simStrideLabel')}</Label>
              <Slider.Output className="tabular text-accent">
                {() => `${stride.toFixed(2)} m`}
              </Slider.Output>
            </div>
            <Slider.Track>
              <Slider.Fill />
              <Slider.Thumb />
            </Slider.Track>
          </Slider>
        </div>

        <div className="flex flex-wrap items-center justify-between gap-4">
          <Tabs
            selectedKey={profile}
            onSelectionChange={(key) => setProfile(String(key) as 'STANDARD' | 'LOW_FITNESS')}
            aria-label={t(lang, 'simProfileLabel')}
          >
            <Tabs.ListContainer>
              <Tabs.List className="bg-default/70 p-1 rounded-xl">
                <Tabs.Tab id="STANDARD" className="rounded-lg px-3 py-1.5 text-xs font-semibold">
                  {t(lang, 'simProfileStandard')}
                  <Tabs.Indicator />
                </Tabs.Tab>
                <Tabs.Tab id="LOW_FITNESS" className="rounded-lg px-3 py-1.5 text-xs font-semibold">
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
            <Switch.Content className="text-xs font-medium text-muted sm:text-sm">
              {t(lang, 'simJitterLabel')}
            </Switch.Content>
          </Switch>
        </div>

        <div className="grid grid-cols-2 gap-2 sm:grid-cols-5">
          <div className="rounded-xl bg-default/60 px-3 py-2">
            <div className="text-[11px] text-muted">{t(lang, 'simKpiSpeed')}</div>
            <div className="tabular text-sm font-bold">{sim.summary.speedMps.toFixed(2)} m/s</div>
          </div>
          <div className="rounded-xl bg-default/60 px-3 py-2">
            <div className="text-[11px] text-muted">{t(lang, 'simKpiPace')}</div>
            <div className="tabular text-sm font-bold">{sim.summary.paceText}</div>
          </div>
          <div className="rounded-xl bg-default/60 px-3 py-2">
            <div className="text-[11px] text-muted">{t(lang, 'simKpiSteady')}</div>
            <div className="tabular text-sm font-bold">{sim.summary.steadyTargetHr} bpm</div>
          </div>
          <div className="rounded-xl bg-default/60 px-3 py-2">
            <div className="text-[11px] text-muted">{t(lang, 'simKpiDrift')}</div>
            <div className="tabular text-sm font-bold">+{sim.summary.finalDrift.toFixed(1)} bpm</div>
          </div>
          <div className="col-span-2 rounded-xl bg-default/60 px-3 py-2 sm:col-span-1">
            <div className="text-[11px] text-muted">{t(lang, 'simKpiRecovery')}</div>
            <div className="tabular text-sm font-bold">{sim.summary.endRecoveryHr} bpm</div>
          </div>
        </div>

        <div className="rounded-2xl border border-border/70 bg-default/35 p-3">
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
              if (pt) setReadout(`${(pt.t / 60).toFixed(1)} min · ${pt.hr} bpm (${pt.phase})`);
            }}
          >
            <defs>
              <linearGradient id="hrAreaGrad" x1="0" y1="0" x2="0" y2="1">
                <stop offset="0%" stopColor="var(--accent)" stopOpacity="0.28" />
                <stop offset="100%" stopColor="var(--accent)" stopOpacity="0.02" />
              </linearGradient>
            </defs>
            <rect x={xOf(60)} y={padT} width={xOf(720) - xOf(60)} height={plotH} fill="var(--accent)" fillOpacity="0.05" />
            <rect x={xOf(720)} y={padT} width={xOf(900) - xOf(720)} height={plotH} fill="#22a447" fillOpacity="0.06" />

            {[60, 100, 140, 180].map((bpm) => (
              <g key={bpm}>
                <line
                  x1={padL}
                  y1={yOf(bpm)}
                  x2={W - padR}
                  y2={yOf(bpm)}
                  stroke="currentColor"
                  strokeOpacity="0.1"
                />
                <text x={padL - 8} y={yOf(bpm) + 4} textAnchor="end" fontSize="11" fill="currentColor" opacity="0.6">
                  {bpm}
                </text>
              </g>
            ))}

            {[0, 3, 6, 9, 12, 15].map((m) => (
              <text key={m} x={xOf(m * 60)} y={H - 8} textAnchor="middle" fontSize="11" fill="currentColor" opacity="0.6">
                {m}m
              </text>
            ))}

            <line
              x1={padL}
              y1={steadyY}
              x2={W - padR}
              y2={steadyY}
              stroke="#ffb020"
              strokeDasharray="5 4"
              strokeWidth="1.5"
            />
            <path d={areaD} fill="url(#hrAreaGrad)" />
            <path d={pathD} fill="none" stroke="var(--accent)" strokeWidth="2.5" strokeLinejoin="round" />
          </svg>
          <div className="tabular min-h-5 text-right text-xs text-muted" aria-live="polite">
            {readout}
          </div>
        </div>

        <p className="text-xs text-muted">{t(lang, 'simChartCaption')}</p>
      </Card.Content>
    </Card>
  );
}
