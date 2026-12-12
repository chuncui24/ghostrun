import { Card } from '@heroui/react';
import { t } from '../lib/i18n.js';

interface ArchitectureSectionProps {
  lang: 'zh' | 'en';
}

export function ArchitectureSection({ lang }: ArchitectureSectionProps) {
  return (
    <section id="architecture" className="py-14 sm:py-18">
      <div className="mx-auto max-w-6xl px-4 sm:px-6">
        <header className="mb-8 max-w-2xl">
          <p className="mb-1.5 text-xs font-bold tracking-wider text-accent uppercase">
            {t(lang, 'archEyebrow')}
          </p>
          <h2 className="mb-2 text-2xl font-bold tracking-tight sm:text-3xl">
            {t(lang, 'archTitle')}
          </h2>
          <p className="text-sm text-muted sm:text-base">{t(lang, 'archDesc')}</p>
        </header>

        <Card className="border border-border/80 bg-surface p-5">
          <figure className="m-0 flex flex-col gap-3">
            <svg
              viewBox="0 0 920 280"
              role="img"
              aria-label={t(lang, 'archTitle')}
              className="block h-auto w-full text-foreground"
            >
              {/* PC Box */}
              <rect x="24" y="28" width="248" height="224" rx="16" fill="currentColor" fillOpacity="0.04" stroke="currentColor" strokeOpacity="0.14" strokeWidth="1.5" />
              <text x="44" y="58" fontSize="12.5" fontWeight="700" fill="currentColor" opacity="0.65">PC · Windows / Linux</text>
              <rect x="44" y="78" width="208" height="62" rx="10" fill="var(--surface)" stroke="currentColor" strokeOpacity="0.16" strokeWidth="1.5" />
              <text x="148" y="106" textAnchor="middle" fontSize="13.5" fontWeight="700" fill="currentColor">{t(lang, 'archPcTitle')}</text>
              <text x="148" y="126" textAnchor="middle" fontSize="11.5" fill="currentColor" opacity="0.7">{t(lang, 'archPcSub')}</text>
              <rect x="44" y="160" width="208" height="68" rx="10" fill="var(--accent)" fillOpacity="0.12" stroke="var(--accent)" strokeWidth="1.5" />
              <text x="148" y="190" textAnchor="middle" fontSize="13.5" fontWeight="700" fill="currentColor">{t(lang, 'archEditorTitle')}</text>
              <text x="148" y="210" textAnchor="middle" fontSize="11.5" fill="currentColor" opacity="0.75">{t(lang, 'archEditorSub')}</text>

              {/* Sync Arrow */}
              <line x1="272" y1="140" x2="388" y2="140" stroke="var(--accent)" strokeWidth="2" strokeDasharray="6 4" />
              <polygon points="388,134 398,140 388,146" fill="var(--accent)" />
              <polygon points="282,134 272,140 282,146" fill="var(--accent)" />
              <text x="335" y="122" textAnchor="middle" fontSize="12.5" fontWeight="700" fill="var(--accent)">{t(lang, 'archPinTitle')}</text>
              <text x="335" y="162" textAnchor="middle" fontSize="11.5" fill="currentColor" opacity="0.7">{t(lang, 'archPinSub')}</text>

              {/* Phone Box */}
              <rect x="398" y="28" width="290" height="224" rx="16" fill="currentColor" fillOpacity="0.04" stroke="currentColor" strokeOpacity="0.14" strokeWidth="1.5" />
              <text x="418" y="58" fontSize="12.5" fontWeight="700" fill="currentColor" opacity="0.65">Android 12+ (API 31)</text>
              <rect x="418" y="76" width="250" height="48" rx="10" fill="var(--surface)" stroke="currentColor" strokeOpacity="0.16" strokeWidth="1.5" />
              <text x="543" y="105" textAnchor="middle" fontSize="13.5" fontWeight="700" fill="currentColor">{t(lang, 'archAppTitle')}</text>
              <rect x="418" y="136" width="250" height="48" rx="10" fill="var(--surface)" stroke="currentColor" strokeOpacity="0.16" strokeWidth="1.5" />
              <text x="543" y="165" textAnchor="middle" fontSize="13.5" fontWeight="700" fill="currentColor">{t(lang, 'archServiceTitle')}</text>
              <rect x="418" y="196" width="250" height="44" rx="10" fill="var(--accent)" fillOpacity="0.12" stroke="var(--accent)" strokeWidth="1.5" />
              <text x="543" y="223" textAnchor="middle" fontSize="13.5" fontWeight="700" fill="currentColor">{t(lang, 'archXposedTitle')}</text>

              {/* Output Arrow */}
              <line x1="688" y1="160" x2="746" y2="160" stroke="var(--accent)" strokeWidth="2" />
              <polygon points="746,154 756,160 746,166" fill="var(--accent)" />
              <rect x="756" y="104" width="140" height="112" rx="14" fill="#22a447" fillOpacity="0.12" stroke="#22a447" strokeWidth="1.5" />
              <text x="826" y="152" textAnchor="middle" fontSize="13.5" fontWeight="700" fill="currentColor">{t(lang, 'archTargetTitle')}</text>
              <text x="826" y="176" textAnchor="middle" fontSize="11.5" fill="currentColor" opacity="0.75">{t(lang, 'archTargetSub')}</text>
            </svg>
            <figcaption className="text-xs text-muted">{t(lang, 'archCaption')}</figcaption>
          </figure>
        </Card>
      </div>
    </section>
  );
}
