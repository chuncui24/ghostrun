import { useState } from 'react';
import { Accordion, Button, Card, Chip, buttonVariants } from '@heroui/react';
import { CaretDown } from '@phosphor-icons/react';
import { t } from '../lib/i18n.js';

interface QuickstartAndFaqProps {
  lang: 'zh' | 'en';
}

const FAQ_KEYS = ['1', '2', '3', '4', '5', '6'];

export function QuickstartAndFaq({ lang }: QuickstartAndFaqProps) {
  const [expandedKeys, setExpandedKeys] = useState<Set<string | number>>(new Set());

  const steps = [1, 2, 3, 4, 5].map((n) => ({
    num: `0${n}`,
    title: t(lang, `qsStep${n}Title`),
    desc: t(lang, `qsStep${n}Desc`),
  }));

  const allExpanded = expandedKeys.size === FAQ_KEYS.length;

  return (
    <>
      <section id="quickstart" className="py-14 sm:py-20">
        <div className="mx-auto max-w-6xl px-4 sm:px-6">
          <header className="mb-10 max-w-2xl">
            <p className="mb-2 text-xs font-bold tracking-wider text-accent uppercase">
              {t(lang, 'qsEyebrow')}
            </p>
            <h2 className="mb-3 text-2xl font-bold tracking-tight sm:text-3xl">{t(lang, 'qsTitle')}</h2>
            <p className="text-sm text-muted sm:text-base">{t(lang, 'qsDesc')}</p>
          </header>

          <ol className="grid grid-cols-1 gap-4 sm:grid-cols-2 lg:grid-cols-5">
            {steps.map((s) => (
              <li key={s.num}>
                <Card className="h-full p-5">
                  <Chip size="sm" variant="soft" color="accent" className="tabular mb-3 font-bold">
                    {s.num}
                  </Chip>
                  <h3 className="mb-2 text-sm font-bold text-foreground">{s.title}</h3>
                  <p className="text-xs leading-relaxed text-muted">{s.desc}</p>
                </Card>
              </li>
            ))}
          </ol>

          <div className="mt-6 flex flex-wrap gap-2.5">
            {[
              { href: 'https://github.com/chuncui24/ghostrun/blob/main/CREDENTIALS.md', key: 'qsDocCredentials' },
              { href: 'https://github.com/chuncui24/ghostrun/blob/main/SECURITY.md', key: 'qsDocSecurity' },
              { href: 'https://github.com/chuncui24/ghostrun/blob/main/AGENTS.md', key: 'qsDocAgents' },
            ].map((doc) => (
              <a
                key={doc.key}
                href={doc.href}
                target="_blank"
                rel="noopener noreferrer"
                className={buttonVariants({ variant: 'secondary', size: 'sm' })}
              >
                {t(lang, doc.key)}
              </a>
            ))}
          </div>
        </div>
      </section>

      <section id="faq" className="py-14 sm:py-20">
        <div className="mx-auto max-w-6xl px-4 sm:px-6">
          <div className="mb-6 flex flex-wrap items-end justify-between gap-4">
            <div>
              <p className="mb-2 text-xs font-bold tracking-wider text-accent uppercase">
                {t(lang, 'faqEyebrow')}
              </p>
              <h2 className="text-2xl font-bold tracking-tight sm:text-3xl">{t(lang, 'faqTitle')}</h2>
            </div>

            <Button
              size="sm"
              variant="tertiary"
              aria-expanded={allExpanded}
              onPress={() =>
                setExpandedKeys(allExpanded ? new Set() : new Set(FAQ_KEYS))
              }
            >
              {t(lang, allExpanded ? 'faqToggleCollapse' : 'faqToggleExpand')}
            </Button>
          </div>

          <Accordion
            variant="surface"
            allowsMultipleExpanded
            expandedKeys={expandedKeys}
            onExpandedChange={setExpandedKeys}
          >
            {FAQ_KEYS.map((k) => (
              <Accordion.Item key={k} id={k}>
                <Accordion.Heading>
                  <Accordion.Trigger className="py-4 text-sm font-semibold sm:text-base">
                    <span>{t(lang, `faqQ${k}`)}</span>
                    <Accordion.Indicator>
                      <CaretDown size={16} aria-hidden="true" />
                    </Accordion.Indicator>
                  </Accordion.Trigger>
                </Accordion.Heading>
                <Accordion.Panel>
                  <Accordion.Body className="text-xs leading-relaxed sm:text-sm">
                    {t(lang, `faqA${k}`)}
                  </Accordion.Body>
                </Accordion.Panel>
              </Accordion.Item>
            ))}
          </Accordion>
        </div>
      </section>
    </>
  );
}
