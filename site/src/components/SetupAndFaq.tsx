import { useState } from 'react';
import { Accordion, AccordionContent, AccordionItem, AccordionTrigger } from '@/components/ui/accordion';
import { Button } from '@/components/ui/button';
import { Card } from '@/components/ui/card';
import { t } from '@/lib/i18n.js';

interface SetupAndFaqProps {
  lang: 'zh' | 'en';
}

const FAQ_KEYS = ['1', '2', '3', '4', '5', '6', '7', '8'];

export function SetupAndFaq({ lang }: SetupAndFaqProps) {
  const [expanded, setExpanded] = useState<string[]>([]);
  const allOpen = expanded.length === FAQ_KEYS.length;

  const steps = [1, 2, 3, 4, 5].map((n) => ({
    num: `0${n}`,
    title: t(lang, `qsStep${n}Title`),
    desc: t(lang, `qsStep${n}Desc`),
  }));

  return (
    <>
      {/* 06 // QUICKSTART */}
      <section id="setup" className="py-14 sm:py-18">
        <div className="mx-auto max-w-6xl px-4 sm:px-6">
          <header className="mb-8 max-w-2xl">
            <p className="mb-1.5 font-mono text-xs font-semibold tracking-wider text-telemetry uppercase">
              06 // QUICKSTART
            </p>
            <h2 className="mb-2 text-2xl font-bold tracking-tight sm:text-3xl">{t(lang, 'qsTitle')}</h2>
            <p className="text-sm text-muted-foreground">{t(lang, 'qsDesc')}</p>
          </header>

          <ol className="grid grid-cols-1 gap-3.5 sm:grid-cols-2 lg:grid-cols-5">
            {steps.map((s) => (
              <li key={s.num}>
                <Card className="h-full p-4">
                  <div className="mb-2 font-mono text-xs font-bold text-telemetry">{s.num}</div>
                  <h3 className="mb-1.5 text-sm font-semibold">{s.title}</h3>
                  <p className="text-xs leading-relaxed text-muted-foreground">{s.desc}</p>
                </Card>
              </li>
            ))}
          </ol>

          <div className="mt-5 flex flex-wrap gap-2">
            {[
              { href: 'https://github.com/chuncui24/ghostrun/blob/main/CREDENTIALS.md', key: 'qsDocCredentials' },
              { href: 'https://github.com/chuncui24/ghostrun/blob/main/SECURITY.md', key: 'qsDocSecurity' },
              { href: 'https://github.com/chuncui24/ghostrun/blob/main/AGENTS.md', key: 'qsDocAgents' },
            ].map((doc) => (
              <Button key={doc.key} variant="outline" size="sm" asChild>
                <a href={doc.href} target="_blank" rel="noopener noreferrer">
                  {t(lang, doc.key)}
                </a>
              </Button>
            ))}
          </div>
        </div>
      </section>

      {/* 07 // FAQ */}
      <section id="faq" className="py-14 sm:py-18">
        <div className="mx-auto max-w-6xl px-4 sm:px-6">
          <div className="mb-6 flex flex-wrap items-end justify-between gap-4">
            <div>
              <p className="mb-1.5 font-mono text-xs font-semibold tracking-wider text-telemetry uppercase">
                07 // FAQ
              </p>
              <h2 className="text-2xl font-bold tracking-tight sm:text-3xl">{t(lang, 'faqTitle')}</h2>
            </div>

            <Button
              size="sm"
              variant="outline"
              aria-expanded={allOpen}
              onClick={() => setExpanded(allOpen ? [] : [...FAQ_KEYS])}
            >
              {t(lang, allOpen ? 'faqToggleCollapse' : 'faqToggleExpand')}
            </Button>
          </div>

          <Card className="px-5 sm:px-6">
            <Accordion type="multiple" value={expanded} onValueChange={setExpanded}>
              {FAQ_KEYS.map((k) => (
                <AccordionItem key={k} value={k}>
                  <AccordionTrigger>{t(lang, `faqQ${k}`)}</AccordionTrigger>
                  <AccordionContent>{t(lang, `faqA${k}`)}</AccordionContent>
                </AccordionItem>
              ))}
            </Accordion>
          </Card>
        </div>
      </section>
    </>
  );
}
