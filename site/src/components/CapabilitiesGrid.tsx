import { Activity, Compass, EyeOff, Footprints, HeartPulse, Laptop, Map, ShieldCheck, Smartphone } from 'lucide-react';
import { Badge } from '@/components/ui/badge';
import { t } from '@/lib/i18n.js';

interface CapabilitiesGridProps {
  lang: 'zh' | 'en';
}

export function CapabilitiesGrid({ lang }: CapabilitiesGridProps) {
  const cells = [
    {
      idx: '01',
      icon: Footprints,
      title: t(lang, 'feat1Title'),
      body: t(lang, 'feat1Body'),
      footer: (
        <div className="flex flex-wrap items-center gap-1.5 font-mono text-[11px]">
          <Badge variant="telemetry">40 Hz LSPosed</Badge>
          <Badge variant="outline">SpeedProfile</Badge>
          <Badge variant="outline">PacingMode.LINKED</Badge>
        </div>
      ),
    },
    {
      idx: '02',
      icon: HeartPulse,
      title: t(lang, 'feat2Title'),
      body: t(lang, 'feat2Body'),
      footer: (
        <div className="flex flex-wrap items-center gap-1.5 font-mono text-[11px]">
          <Badge variant="outline">{t(lang, 'bentoHrRest')}</Badge>
          <Badge variant="telemetry">{t(lang, 'bentoHrRise')}</Badge>
          <Badge variant="signal">{t(lang, 'bentoHrRecover')}</Badge>
        </div>
      ),
    },
    {
      idx: '03',
      icon: Compass,
      title: t(lang, 'feat3Title'),
      body: t(lang, 'feat3Body'),
      footer: (
        <div className="flex flex-wrap items-center justify-between gap-2 font-mono text-[11px]">
          <span className="text-signal">{t(lang, 'bentoGnssSignal')}</span>
          <div className="flex flex-wrap gap-1.5">
            <Badge variant="outline">{t(lang, 'bentoElevationBadge')}</Badge>
            <Badge variant="outline">DOP / QZSS</Badge>
          </div>
        </div>
      ),
    },
    {
      idx: '04',
      icon: Map,
      title: t(lang, 'feat4Title'),
      body: t(lang, 'feat4Body'),
      footer: (
        <div className="flex flex-wrap gap-1.5 font-mono text-[11px]">
          <Badge variant="telemetry">{t(lang, 'bentoMapFallback')}</Badge>
          <Badge variant="outline">OSRM · GPX / TCX</Badge>
        </div>
      ),
    },
    {
      idx: '05',
      icon: Laptop,
      title: t(lang, 'feat5Title'),
      body: t(lang, 'feat5Body'),
      footer: (
        <div className="flex flex-wrap items-center justify-between gap-2 font-mono text-[11px]">
          <span className="text-muted-foreground">{t(lang, 'bentoPinLabel')}</span>
          <Badge variant="signal">{t(lang, 'bentoZeroCloud')}</Badge>
        </div>
      ),
    },
    {
      idx: '06',
      icon: Smartphone,
      title: t(lang, 'feat6Title'),
      body: t(lang, 'feat6Body'),
      footer: (
        <div className="flex flex-wrap items-center gap-1.5 font-mono text-[11px]">
          <Badge variant="telemetry">HyperOS 4 · ColorOS 16+</Badge>
          <Badge variant="outline">Android 16 Live</Badge>
        </div>
      ),
    },
    {
      idx: '07',
      icon: ShieldCheck,
      title: t(lang, 'feat7Title'),
      body: t(lang, 'feat7Body'),
      footer: (
        <div className="flex flex-wrap items-center gap-1.5 font-mono text-[11px]">
          <Badge variant="telemetry">{t(lang, 'bentoDirectInject')}</Badge>
          <Badge variant="outline">{t(lang, 'bentoVendorSdk')}</Badge>
        </div>
      ),
    },
    {
      idx: '08',
      icon: EyeOff,
      title: t(lang, 'feat8Title'),
      body: t(lang, 'feat8Body'),
      footer: (
        <div className="flex flex-wrap items-center gap-1.5 font-mono text-[11px]">
          <Badge variant="outline">{t(lang, 'bentoDisguise')}</Badge>
          <Badge variant="outline">30Hz · ADB / Tasker</Badge>
        </div>
      ),
    },
    {
      idx: '09',
      icon: Activity,
      title: t(lang, 'feat9Title'),
      body: t(lang, 'feat9Body'),
      footer: (
        <div className="flex flex-wrap items-center gap-1.5 font-mono text-[11px]">
          <Badge variant="signal">:probe</Badge>
          <Badge variant="outline">Magisk / KernelSU / APatch</Badge>
        </div>
      ),
    },
  ];

  return (
    <section id="capabilities" className="py-14 sm:py-18">
      <div className="mx-auto max-w-6xl px-4 sm:px-6">
        <header className="mb-8 max-w-2xl">
          <p className="mb-1.5 font-mono text-xs font-semibold tracking-wider text-telemetry uppercase">
            02 // {t(lang, 'featuresEyebrow')}
          </p>
          <h2 className="mb-2 text-2xl font-bold tracking-tight sm:text-3xl">{t(lang, 'featuresTitle')}</h2>
          <p className="text-sm text-muted-foreground">{t(lang, 'featuresDesc')}</p>
        </header>

        <div className="grid grid-cols-1 gap-px overflow-hidden rounded-xl border border-border bg-border md:grid-cols-2 lg:grid-cols-3">
          {cells.map((cell) => {
            const Icon = cell.icon;
            return (
              <div
                key={cell.idx}
                className={`flex flex-col justify-between gap-5 bg-card p-6 ${cell.idx === '09' ? 'md:col-span-2 lg:col-span-1' : ''}`}
              >
                <div>
                  <div className="mb-4 flex items-center justify-between">
                    <div className="inline-flex h-8 w-8 items-center justify-center rounded-md border border-border bg-muted/50 text-foreground">
                      <Icon className="h-4 w-4" aria-hidden="true" />
                    </div>
                    <span className="font-mono text-xs text-muted-foreground">{cell.idx}</span>
                  </div>
                  <h3 className="mb-2 text-base font-semibold tracking-tight">{cell.title}</h3>
                  <p className="text-xs leading-relaxed text-muted-foreground sm:text-sm">{cell.body}</p>
                </div>
                <div className="border-t border-border/70 pt-3">{cell.footer}</div>
              </div>
            );
          })}
        </div>
      </div>
    </section>
  );
}
