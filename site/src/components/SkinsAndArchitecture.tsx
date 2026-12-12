import { useState } from 'react';
import { Card, Chip, Switch, Tabs } from '@heroui/react';
import { ArrowsLeftRight, ArrowRight, Desktop, DeviceMobile, ShieldCheck } from '@phosphor-icons/react';
import { t } from '../lib/i18n.js';

interface SkinsAndArchitectureProps {
  lang: 'zh' | 'en';
}

export function SkinsAndArchitecture({ lang }: SkinsAndArchitectureProps) {
  const [skin, setSkin] = useState<'miuix' | 'md3e' | 'coui'>('miuix');
  const [amoled, setAmoled] = useState(false);

  const skinDesc =
    skin === 'miuix'
      ? t(lang, 'skinMiuixDesc')
      : skin === 'md3e'
        ? t(lang, 'skinMd3eDesc')
        : t(lang, 'skinCouiDesc');

  return (
    <>
      {/* 3-Skin Phone Studio */}
      <section id="skins" className="py-14 sm:py-20">
        <div className="mx-auto max-w-6xl px-4 sm:px-6">
          <div className="grid items-center gap-8 lg:grid-cols-[1fr_0.95fr]">
            <div className="flex flex-col gap-5">
              <header>
                <p className="mb-2 text-xs font-bold tracking-wider text-accent uppercase">
                  {t(lang, 'labEyebrow')}
                </p>
                <h2 className="mb-3 text-2xl font-bold tracking-tight sm:text-3xl">
                  {t(lang, 'skinTitle')}
                </h2>
                <p className="text-sm text-muted sm:text-base">{t(lang, 'skinPreviewCaption')}</p>
              </header>

              <Tabs
                selectedKey={skin}
                onSelectionChange={(key) => setSkin(String(key) as 'miuix' | 'md3e' | 'coui')}
                aria-label={t(lang, 'skinTitle')}
                className="w-full max-w-full"
              >
                <Tabs.ListContainer className="w-full max-w-full">
                  <Tabs.List className="grid w-full grid-cols-3">
                    <Tabs.Tab id="miuix" className="px-2 text-center text-xs">
                      {t(lang, 'skinMiuix')}
                      <Tabs.Indicator />
                    </Tabs.Tab>
                    <Tabs.Tab id="md3e" className="px-2 text-center text-xs">
                      {t(lang, 'skinMd3e')}
                      <Tabs.Indicator />
                    </Tabs.Tab>
                    <Tabs.Tab id="coui" className="px-2 text-center text-xs">
                      {t(lang, 'skinCoui')}
                      <Tabs.Indicator />
                    </Tabs.Tab>
                  </Tabs.List>
                </Tabs.ListContainer>
              </Tabs>

              <Card variant="secondary" className="p-4">
                <p className="text-sm leading-relaxed text-foreground">{skinDesc}</p>
                {skin === 'md3e' && (
                  <div className="mt-3 pt-2">
                    <Switch isSelected={amoled} onChange={setAmoled}>
                      <Switch.Control>
                        <Switch.Thumb />
                      </Switch.Control>
                      <Switch.Content className="text-xs font-medium text-muted">
                        {t(lang, 'skinAmoledLabel')}
                      </Switch.Content>
                    </Switch>
                  </div>
                )}
              </Card>
            </div>

            <Card className="flex items-center justify-center p-6 sm:p-8">
              {/* SCREENSHOT_SLOT: replace .phone-stage with real screenshot <img> when ready */}
              <div
                className="phone-stage flex min-h-[340px] w-full max-w-[340px] flex-col justify-between gap-4 rounded-[32px] p-5 shadow-md transition-colors duration-300"
                data-skin={skin}
                data-amoled={String(amoled)}
              >
                <div className="flex justify-center">
                  <span className="rounded-full bg-[#0d0f12] px-3.5 py-1 text-[11px] font-semibold text-[#f4f6fa]">
                    {t(lang, 'skinMockIsland')}
                  </span>
                </div>

                <div className="flex flex-1 flex-col gap-3.5">
                  <div className="flex items-center justify-between gap-2">
                    <span className="text-base font-extrabold">GhostRun</span>
                    <span className="phone-status-pill rounded-full px-2.5 py-0.5 text-[11px] font-semibold">
                      {t(lang, 'skinMockStatus')}
                    </span>
                  </div>

                  <div className="phone-card flex flex-col gap-3 p-4 shadow-sm">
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
                  <span className="h-1 w-6 rounded-full bg-current opacity-60" />
                  <span className="h-1 w-6 rounded-full bg-current opacity-25" />
                  <span className="h-1 w-6 rounded-full bg-current opacity-25" />
                </div>
              </div>
            </Card>
          </div>
        </div>
      </section>

      {/* Dual-Device Card Flow */}
      <section id="architecture" className="py-14 sm:py-20">
        <div className="mx-auto max-w-6xl px-4 sm:px-6">
          <header className="mb-10 max-w-2xl">
            <p className="mb-2 text-xs font-bold tracking-wider text-accent uppercase">
              {t(lang, 'archEyebrow')}
            </p>
            <h2 className="mb-3 text-2xl font-bold tracking-tight sm:text-3xl">
              {t(lang, 'archTitle')}
            </h2>
            <p className="text-sm text-muted sm:text-base">{t(lang, 'archDesc')}</p>
          </header>

          <div className="grid grid-cols-1 items-center gap-4 lg:grid-cols-[1fr_auto_1.1fr_auto_0.85fr]">
            {/* Stage 1: PC */}
            <Card className="p-5">
              <div className="mb-3 flex items-center justify-between gap-2">
                <Chip size="sm" variant="soft" color="accent">{t(lang, 'archStage1Badge')}</Chip>
                <Desktop size={18} weight="duotone" className="text-muted" aria-hidden="true" />
              </div>
              <div className="flex flex-col gap-2.5">
                <Card variant="secondary" className="gap-0.5 p-3">
                  <div className="text-sm font-bold">{t(lang, 'archPcTitle')}</div>
                  <div className="text-xs text-muted">{t(lang, 'archPcSub')}</div>
                </Card>
                <Card variant="secondary" className="gap-0.5 p-3">
                  <div className="text-sm font-bold text-accent">{t(lang, 'archEditorTitle')}</div>
                  <div className="text-xs text-muted">{t(lang, 'archEditorSub')}</div>
                </Card>
              </div>
            </Card>

            {/* Connector 1 */}
            <div className="flex flex-col items-center justify-center gap-1.5 py-1 text-center">
              <Chip size="sm" variant="soft" color="accent" className="font-semibold">
                <ArrowsLeftRight size={14} className="mr-1 inline" aria-hidden="true" />
                {t(lang, 'archStepSync')}
              </Chip>
            </div>

            {/* Stage 2: Android */}
            <Card className="p-5">
              <div className="mb-3 flex items-center justify-between gap-2">
                <Chip size="sm" variant="soft" color="accent">{t(lang, 'archStage2Badge')}</Chip>
                <DeviceMobile size={18} weight="duotone" className="text-muted" aria-hidden="true" />
              </div>
              <div className="flex flex-col gap-2">
                <Card variant="secondary" className="p-2.5 text-xs font-semibold">{t(lang, 'archAppTitle')}</Card>
                <Card variant="secondary" className="p-2.5 text-xs font-semibold">{t(lang, 'archServiceTitle')}</Card>
                <Card variant="secondary" className="p-2.5 text-xs font-semibold text-accent">{t(lang, 'archXposedTitle')}</Card>
              </div>
            </Card>

            {/* Connector 2 */}
            <div className="flex flex-col items-center justify-center gap-1.5 py-1 text-center">
              <Chip size="sm" variant="soft" color="success" className="font-semibold">
                <ArrowRight size={14} className="mr-1 inline" aria-hidden="true" />
                {t(lang, 'archStepInject')}
              </Chip>
            </div>

            {/* Stage 3: Target */}
            <Card className="p-5">
              <div className="mb-3 flex items-center justify-between gap-2">
                <Chip size="sm" variant="soft" color="success">{t(lang, 'archStage3Badge')}</Chip>
                <ShieldCheck size={18} weight="duotone" className="text-success" aria-hidden="true" />
              </div>
              <div className="text-base font-bold">{t(lang, 'archTargetTitle')}</div>
              <p className="mt-1 text-xs text-muted">{t(lang, 'archTargetSub')}</p>
              <p className="mt-3 text-[11px] font-medium text-muted">{t(lang, 'archZeroFallback')}</p>
            </Card>
          </div>
        </div>
      </section>
    </>
  );
}
