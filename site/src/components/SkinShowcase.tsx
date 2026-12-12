import { useState } from 'react';
import { Card, Switch, Tabs } from '@heroui/react';
import { t } from '../lib/i18n.js';

interface SkinShowcaseProps {
  lang: 'zh' | 'en';
}

export function SkinShowcase({ lang }: SkinShowcaseProps) {
  const [skin, setSkin] = useState<'miuix' | 'md3e' | 'coui'>('miuix');
  const [amoled, setAmoled] = useState(false);

  return (
    <Card className="border border-border/80 bg-surface p-5 sm:p-6">
      <Card.Header className="mb-4 p-0">
        <Card.Title className="text-lg font-bold">{t(lang, 'skinTitle')}</Card.Title>
      </Card.Header>

      <Card.Content className="flex flex-col gap-4 p-0">
        <Tabs
          selectedKey={skin}
          onSelectionChange={(key) => setSkin(String(key) as 'miuix' | 'md3e' | 'coui')}
          aria-label={t(lang, 'skinTitle')}
        >
          <Tabs.ListContainer>
            <Tabs.List className="grid w-full grid-cols-3 rounded-xl bg-default/70 p-1">
              <Tabs.Tab id="miuix" className="rounded-lg px-2 py-1.5 text-center text-xs font-semibold">
                {t(lang, 'skinMiuix')}
                <Tabs.Indicator />
              </Tabs.Tab>
              <Tabs.Tab id="md3e" className="rounded-lg px-2 py-1.5 text-center text-xs font-semibold">
                {t(lang, 'skinMd3e')}
                <Tabs.Indicator />
              </Tabs.Tab>
              <Tabs.Tab id="coui" className="rounded-lg px-2 py-1.5 text-center text-xs font-semibold">
                {t(lang, 'skinCoui')}
                <Tabs.Indicator />
              </Tabs.Tab>
            </Tabs.List>
          </Tabs.ListContainer>
        </Tabs>

        {skin === 'md3e' && (
          <Switch isSelected={amoled} onChange={setAmoled}>
            <Switch.Control>
              <Switch.Thumb />
            </Switch.Control>
            <Switch.Content className="text-xs font-medium text-muted">
              {t(lang, 'skinAmoledLabel')}
            </Switch.Content>
          </Switch>
        )}

        {/* SCREENSHOT_SLOT: replace .phone-stage with real screenshot <img> when ready */}
        <div
          className="phone-stage flex min-h-[300px] flex-col justify-between gap-4 rounded-[26px] border-2 border-border p-4 transition-colors"
          data-skin={skin}
          data-amoled={String(amoled)}
        >
          <div className="flex justify-center">
            <span className="rounded-full bg-[#0d0f12] px-3 py-1 text-[11px] font-semibold text-[#f4f6fa]">
              {t(lang, 'skinMockIsland')}
            </span>
          </div>

          <div className="flex flex-1 flex-col gap-3">
            <div className="flex items-center justify-between gap-2">
              <span className="text-base font-extrabold">GhostRun</span>
              <span className="phone-status-pill rounded-full px-2.5 py-0.5 text-[11px] font-semibold">
                {t(lang, 'skinMockStatus')}
              </span>
            </div>

            <div className="phone-card flex flex-col gap-3 p-3.5 shadow-sm">
              <div className="text-sm font-bold">{t(lang, 'skinMockTitle')}</div>
              <div className="grid grid-cols-3 gap-2">
                <div>
                  <div className="tabular text-base font-extrabold">6&apos;50&quot;</div>
                  <div className="text-[11px] opacity-70">min/km</div>
                </div>
                <div>
                  <div className="tabular text-base font-extrabold">172</div>
                  <div className="text-[11px] opacity-70">spm</div>
                </div>
                <div>
                  <div className="tabular text-base font-extrabold">148</div>
                  <div className="text-[11px] opacity-70">bpm</div>
                </div>
              </div>
              <div className="h-1.5 overflow-hidden rounded-full bg-black/10 dark:bg-white/15">
                <div className="phone-progress-fill h-full w-[64%] rounded-full" />
              </div>
            </div>

            <div className="mt-auto">
              <span className="phone-btn block w-full py-2.5 text-center text-xs font-bold text-white">
                {t(lang, 'skinMockBtn')}
              </span>
            </div>
          </div>

          <div className="flex justify-center gap-4 pt-1" aria-hidden="true">
            <span className="h-1 w-5 rounded-full bg-current opacity-60" />
            <span className="h-1 w-5 rounded-full bg-current opacity-25" />
            <span className="h-1 w-5 rounded-full bg-current opacity-25" />
          </div>
        </div>

        <p className="text-xs text-muted">{t(lang, 'skinPreviewCaption')}</p>
      </Card.Content>
    </Card>
  );
}
