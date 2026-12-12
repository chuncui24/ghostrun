import { Card } from '@heroui/react';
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
  const cards = [
    {
      wide: true,
      icon: Footprints,
      title: t(lang, 'feat1Title'),
      body: t(lang, 'feat1Body'),
    },
    {
      wide: true,
      icon: Heartbeat,
      title: t(lang, 'feat2Title'),
      body: t(lang, 'feat2Body'),
    },
    {
      wide: false,
      icon: Compass,
      title: t(lang, 'feat3Title'),
      body: t(lang, 'feat3Body'),
    },
    {
      wide: false,
      icon: MapTrifold,
      title: t(lang, 'feat4Title'),
      body: t(lang, 'feat4Body'),
    },
    {
      wide: false,
      icon: Desktop,
      title: t(lang, 'feat5Title'),
      body: t(lang, 'feat5Body'),
    },
    {
      wide: false,
      icon: DeviceMobile,
      title: t(lang, 'feat6Title'),
      body: t(lang, 'feat6Body'),
    },
  ];

  return (
    <section id="features" className="py-14 sm:py-18">
      <div className="mx-auto max-w-6xl px-4 sm:px-6">
        <header className="mb-8 max-w-2xl">
          <p className="mb-1.5 text-xs font-bold tracking-wider text-accent uppercase">
            {t(lang, 'featuresEyebrow')}
          </p>
          <h2 className="mb-2 text-2xl font-bold tracking-tight sm:text-3xl">
            {t(lang, 'featuresTitle')}
          </h2>
          <p className="text-sm text-muted sm:text-base">{t(lang, 'featuresDesc')}</p>
        </header>

        <div className="grid grid-cols-1 gap-4 md:grid-cols-2 lg:grid-cols-4">
          {cards.map((item) => {
            const Icon = item.icon;
            return (
              <Card
                key={item.title}
                className={`border border-border/80 bg-surface p-5 ${
                  item.wide ? 'md:col-span-2' : 'md:col-span-1'
                }`}
              >
                <div className="mb-3 inline-flex h-10 w-10 items-center justify-center rounded-xl bg-accent/12 text-accent">
                  <Icon size={22} weight="duotone" aria-hidden="true" />
                </div>
                <h3 className="mb-2 text-base font-bold text-foreground">{item.title}</h3>
                <p className="text-sm leading-relaxed text-muted">{item.body}</p>
              </Card>
            );
          })}
        </div>
      </div>
    </section>
  );
}
