import { Card, Chip, Kbd, ProgressBar } from '@heroui/react';
import {
  Compass,
  Desktop,
  DeviceMobile,
  Footprints,
  Heartbeat,
  MapTrifold,
} from '@phosphor-icons/react';
import { t } from '../lib/i18n.js';

interface FeaturesBentoProps {
  lang: 'zh' | 'en';
}

export function FeaturesBento({ lang }: FeaturesBentoProps) {
  return (
    <section id="features" className="py-14 sm:py-20">
      <div className="mx-auto max-w-6xl px-4 sm:px-6">
        <header className="mb-10 max-w-2xl">
          <p className="mb-2 text-xs font-bold tracking-wider text-accent uppercase">
            {t(lang, 'featuresEyebrow')}
          </p>
          <h2 className="mb-3 text-2xl font-bold tracking-tight sm:text-3xl">
            {t(lang, 'featuresTitle')}
          </h2>
          <p className="text-sm text-muted sm:text-base">{t(lang, 'featuresDesc')}</p>
        </header>

        <div className="grid grid-cols-1 gap-5 md:grid-cols-2 lg:grid-cols-4">
          {/* 1. Cadence Physics (Wide) */}
          <Card className="justify-between p-6 md:col-span-2">
            <div>
              <div className="mb-4 inline-flex h-10 w-10 items-center justify-center rounded-2xl bg-accent-soft text-accent">
                <Footprints size={22} weight="duotone" aria-hidden="true" />
              </div>
              <h3 className="mb-2 text-lg font-bold">{t(lang, 'feat1Title')}</h3>
              <p className="text-sm leading-relaxed text-muted">{t(lang, 'feat1Body')}</p>
            </div>
            <Card variant="secondary" className="mt-5 flex-row flex-wrap items-center justify-between gap-2 p-3.5">
              <code className="tabular font-mono text-xs font-semibold text-foreground">
                {t(lang, 'bentoFormulaNote')}
              </code>
              <div className="flex gap-1.5">
                <Chip size="sm" variant="soft" color="accent">40 Hz LSPosed</Chip>
                <Chip size="sm" variant="soft" color="success">LINKED</Chip>
              </div>
            </Card>
          </Card>

          {/* 2. Heart Rate Model (Wide) */}
          <Card className="justify-between p-6 md:col-span-2">
            <div>
              <div className="mb-4 inline-flex h-10 w-10 items-center justify-center rounded-2xl bg-accent-soft text-accent">
                <Heartbeat size={22} weight="duotone" aria-hidden="true" />
              </div>
              <h3 className="mb-2 text-lg font-bold">{t(lang, 'feat2Title')}</h3>
              <p className="text-sm leading-relaxed text-muted">{t(lang, 'feat2Body')}</p>
            </div>
            <Card variant="secondary" className="mt-5 flex-row flex-wrap items-center justify-between gap-3 p-3.5">
              <div className="flex flex-wrap gap-1.5">
                <Chip size="sm" variant="soft">{t(lang, 'bentoHrRest')}</Chip>
                <Chip size="sm" variant="soft" color="accent">{t(lang, 'bentoHrRise')}</Chip>
                <Chip size="sm" variant="soft" color="warning">{t(lang, 'bentoHrDrift')}</Chip>
                <Chip size="sm" variant="soft" color="success">{t(lang, 'bentoHrRecover')}</Chip>
              </div>
              <svg width="72" height="24" viewBox="0 0 72 24" aria-hidden="true" className="shrink-0 text-accent">
                <path
                  d="M2 20 L14 20 Q24 19 30 8 T48 6 L56 14 Q62 19 70 20"
                  fill="none"
                  stroke="currentColor"
                  strokeWidth="2.2"
                  strokeLinecap="round"
                />
              </svg>
            </Card>
          </Card>

          {/* 3. GNSS & Anti-Snapback */}
          <Card className="justify-between p-6">
            <div>
              <div className="mb-4 inline-flex h-10 w-10 items-center justify-center rounded-2xl bg-accent-soft text-accent">
                <Compass size={22} weight="duotone" aria-hidden="true" />
              </div>
              <h3 className="mb-2 text-base font-bold">{t(lang, 'feat3Title')}</h3>
              <p className="text-sm leading-relaxed text-muted">{t(lang, 'feat3Body')}</p>
            </div>
            <Card variant="secondary" className="mt-5 gap-2 p-3.5">
              <div className="flex items-center justify-between text-xs font-semibold">
                <span>GNSS</span>
                <span className="tabular text-success">{t(lang, 'bentoGnssSignal')}</span>
              </div>
              <ProgressBar value={88} color="success" size="sm" aria-label={t(lang, 'bentoGnssSignal')}>
                <ProgressBar.Track>
                  <ProgressBar.Fill />
                </ProgressBar.Track>
              </ProgressBar>
              <Chip size="sm" variant="soft">{t(lang, 'bentoZeroFallback')}</Chip>
            </Card>
          </Card>

          {/* 4. AMap Editor & GPX/TCX */}
          <Card className="justify-between p-6">
            <div>
              <div className="mb-4 inline-flex h-10 w-10 items-center justify-center rounded-2xl bg-accent-soft text-accent">
                <MapTrifold size={22} weight="duotone" aria-hidden="true" />
              </div>
              <h3 className="mb-2 text-base font-bold">{t(lang, 'feat4Title')}</h3>
              <p className="text-sm leading-relaxed text-muted">{t(lang, 'feat4Body')}</p>
            </div>
            <Card variant="secondary" className="mt-5 flex-row flex-wrap gap-1.5 p-3.5">
              <Chip size="sm" variant="soft" color="accent">WGS-84 ↔ GCJ-02</Chip>
              <Chip size="sm" variant="soft">GPX</Chip>
              <Chip size="sm" variant="soft">TCX</Chip>
            </Card>
          </Card>

          {/* 5. LAN 6-Digit PIN Sync (Wide) */}
          <Card className="justify-between p-6 md:col-span-2">
            <div>
              <div className="mb-4 inline-flex h-10 w-10 items-center justify-center rounded-2xl bg-accent-soft text-accent">
                <Desktop size={22} weight="duotone" aria-hidden="true" />
              </div>
              <h3 className="mb-2 text-lg font-bold">{t(lang, 'feat5Title')}</h3>
              <p className="text-sm leading-relaxed text-muted">{t(lang, 'feat5Body')}</p>
            </div>
            <Card variant="secondary" className="mt-5 flex-row flex-wrap items-center justify-between gap-3 p-3.5">
              <div className="flex items-center gap-1.5" aria-hidden="true">
                {['4', '8', '2', '9', '1', '6'].map((d, idx) => (
                  <Kbd key={idx} className="tabular px-2 py-0.5 text-xs font-bold">
                    {d}
                  </Kbd>
                ))}
              </div>
              <div className="flex flex-wrap items-center gap-1.5">
                <span className="text-xs font-medium text-muted">{t(lang, 'bentoPinLabel')}</span>
                <Chip size="sm" variant="soft" color="success">{t(lang, 'bentoZeroCloud')}</Chip>
              </div>
            </Card>
          </Card>

          {/* 6. HyperOS 4 & 3 Skins (Wide) */}
          <Card className="justify-between p-6 md:col-span-2 lg:col-span-4">
            <div className="grid items-center gap-5 lg:grid-cols-[1.2fr_0.8fr]">
              <div>
                <div className="mb-3 inline-flex h-10 w-10 items-center justify-center rounded-2xl bg-accent-soft text-accent">
                  <DeviceMobile size={22} weight="duotone" aria-hidden="true" />
                </div>
                <h3 className="mb-2 text-lg font-bold">{t(lang, 'feat6Title')}</h3>
                <p className="text-sm leading-relaxed text-muted">{t(lang, 'feat6Body')}</p>
              </div>
              <Card variant="secondary" className="flex-row flex-wrap items-center justify-between gap-3 p-4">
                <div className="inline-flex items-center gap-2 rounded-full bg-[#101216] px-3.5 py-1.5 text-xs font-semibold text-white">
                  <span className="h-2 w-2 rounded-full bg-[#30d158]" aria-hidden="true" />
                  <span className="tabular">5&apos;26&quot;/km · 151 bpm</span>
                </div>
                <Chip size="sm" variant="soft" color="accent">{t(lang, 'bentoRecentsHide')}</Chip>
              </Card>
            </div>
          </Card>
        </div>
      </div>
    </section>
  );
}
