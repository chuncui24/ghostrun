import { useState } from 'react';
import { ArrowLeftRight, ArrowRight, Laptop, ShieldCheck, Smartphone } from 'lucide-react';
import { Badge } from '@/components/ui/badge';
import { Card } from '@/components/ui/card';
import { Switch } from '@/components/ui/switch';
import { Tabs, TabsList, TabsTrigger } from '@/components/ui/tabs';
import { t } from '@/lib/i18n.js';

interface SkinsAndPipelineProps {
  lang: 'zh' | 'en';
}

export function SkinsAndPipeline({ lang }: SkinsAndPipelineProps) {
  const [skin, setSkin] = useState<'miuix' | 'md3e' | 'coui'>('miuix');
  const [amoled, setAmoled] = useState(false);

  const skinDesc =
    skin === 'miuix'
      ? t(lang, 'skinMiuixDesc')
      : skin === 'md3e'
        ? t(lang, 'skinMd3eDesc')
        : t(lang, 'skinCouiDesc');

  const livePillText =
    skin === 'miuix'
      ? t(lang, 'skinMockIsland')
      : skin === 'coui'
        ? t(lang, 'skinMockFluidCloud')
        : t(lang, 'skinMockLiveUpdate');

  return (
    <>
      {/* 03 // NATIVE_SKINS */}
      <section id="skins" className="py-14 sm:py-18">
        <div className="mx-auto max-w-6xl px-4 sm:px-6">
          <div className="grid items-center gap-8 lg:grid-cols-[1fr_0.95fr]">
            <div className="flex flex-col gap-5">
              <header>
                <p className="mb-1.5 font-mono text-xs font-semibold tracking-wider text-telemetry uppercase">
                  03 // NATIVE_SKINS
                </p>
                <h2 className="mb-2 text-2xl font-bold tracking-tight sm:text-3xl">{t(lang, 'skinTitle')}</h2>
                <p className="text-sm text-muted-foreground">{t(lang, 'skinPreviewCaption')}</p>
              </header>

              <Tabs value={skin} onValueChange={(v) => setSkin(v as 'miuix' | 'md3e' | 'coui')}>
                <TabsList className="grid w-full grid-cols-3">
                  <TabsTrigger value="miuix">Miuix</TabsTrigger>
                  <TabsTrigger value="md3e">MD3E</TabsTrigger>
                  <TabsTrigger value="coui">COUI</TabsTrigger>
                </TabsList>
              </Tabs>

              <Card className="p-4">
                <p className="text-xs leading-relaxed text-foreground sm:text-sm">{skinDesc}</p>
                {skin === 'md3e' && (
                  <label className="mt-3 flex cursor-pointer items-center justify-between border-t border-border pt-3 text-xs">
                    <span className="font-medium text-muted-foreground">{t(lang, 'skinAmoledLabel')}</span>
                    <Switch checked={amoled} onCheckedChange={setAmoled} />
                  </label>
                )}
              </Card>
            </div>

            <Card className="flex items-center justify-center bg-muted/30 p-6 sm:p-8">
              {/* SCREENSHOT_SLOT: replace .phone-stage with real screenshot <img> when ready */}
              <div
                className="phone-stage flex min-h-[330px] w-full max-w-[320px] flex-col justify-between gap-4 rounded-[28px] border border-border p-5 shadow-sm transition-colors duration-200"
                data-skin={skin}
                data-amoled={String(amoled)}
              >
                <div className="flex justify-center">
                  <span className="rounded-full bg-[#0d0f12] px-3 py-1 text-[11px] font-semibold text-[#f4f6fa]">
                    {livePillText}
                  </span>
                </div>

                <div className="flex flex-1 flex-col gap-3">
                  <div className="flex items-center justify-between gap-2">
                    <span className="text-base font-extrabold">GhostRun</span>
                    <span className="phone-status-pill rounded-full px-2.5 py-0.5 text-[11px] font-semibold">
                      {t(lang, 'skinMockStatus')}
                    </span>
                  </div>

                  <div className="phone-card flex flex-col gap-3 p-4 shadow-xs">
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
              </div>
            </Card>
          </div>
        </div>
      </section>

      {/* 04 // ARCHITECTURE */}
      <section id="architecture" className="py-14 sm:py-18">
        <div className="mx-auto max-w-6xl px-4 sm:px-6">
          <header className="mb-8 max-w-2xl">
            <p className="mb-1.5 font-mono text-xs font-semibold tracking-wider text-telemetry uppercase">
              04 // {t(lang, 'archEyebrow')}
            </p>
            <h2 className="mb-2 text-2xl font-bold tracking-tight sm:text-3xl">{t(lang, 'archTitle')}</h2>
            <p className="text-sm text-muted-foreground">{t(lang, 'archDesc')}</p>
          </header>

          <div className="grid grid-cols-1 items-center gap-3 lg:grid-cols-[1fr_auto_1.1fr_auto_0.85fr]">
            <Card className="p-5">
              <div className="mb-3 flex items-center justify-between">
                <Badge variant="outline" className="font-mono text-[11px]">{t(lang, 'archStage1Badge')}</Badge>
                <Laptop className="h-4 w-4 text-muted-foreground" aria-hidden="true" />
              </div>
              <div className="space-y-2">
                <div className="rounded-lg border border-border bg-muted/40 p-3">
                  <div className="text-xs font-semibold">{t(lang, 'archPcTitle')}</div>
                  <div className="mt-0.5 text-[11px] text-muted-foreground">{t(lang, 'archPcSub')}</div>
                </div>
                <div className="rounded-lg border border-telemetry/40 bg-telemetry/8 p-3">
                  <div className="text-xs font-semibold text-telemetry">{t(lang, 'archEditorTitle')}</div>
                  <div className="mt-0.5 font-mono text-[11px] text-muted-foreground">{t(lang, 'archEditorSub')}</div>
                </div>
              </div>
            </Card>

            <div className="flex justify-center py-1">
              <Badge variant="telemetry" className="gap-1.5 font-mono text-[11px]">
                <ArrowLeftRight className="h-3.5 w-3.5" aria-hidden="true" />
                {t(lang, 'archStepSync')}
              </Badge>
            </div>

            <Card className="p-5">
              <div className="mb-3 flex items-center justify-between">
                <Badge variant="outline" className="font-mono text-[11px]">{t(lang, 'archStage2Badge')}</Badge>
                <Smartphone className="h-4 w-4 text-muted-foreground" aria-hidden="true" />
              </div>
              <div className="space-y-2">
                <div className="rounded-lg border border-border bg-muted/40 px-3 py-2 text-xs font-medium">
                  {t(lang, 'archAppTitle')}
                </div>
                <div className="rounded-lg border border-border bg-muted/40 px-3 py-2 text-xs font-medium">
                  {t(lang, 'archServiceTitle')}
                </div>
                <div className="rounded-lg border border-telemetry/40 bg-telemetry/8 px-3 py-2 text-xs font-semibold text-telemetry">
                  {t(lang, 'archXposedTitle')}
                </div>
              </div>
            </Card>

            <div className="flex justify-center py-1">
              <Badge variant="signal" className="gap-1.5 font-mono text-[11px]">
                <ArrowRight className="h-3.5 w-3.5" aria-hidden="true" />
                {t(lang, 'archStepInject')}
              </Badge>
            </div>

            <Card className="p-5">
              <div className="mb-3 flex items-center justify-between">
                <Badge variant="signal" className="font-mono text-[11px]">{t(lang, 'archStage3Badge')}</Badge>
                <ShieldCheck className="h-4 w-4 text-signal" aria-hidden="true" />
              </div>
              <div className="text-sm font-semibold">{t(lang, 'archTargetTitle')}</div>
              <p className="mt-1 text-xs text-muted-foreground">{t(lang, 'archTargetSub')}</p>
              <p className="mt-3 font-mono text-[11px] text-muted-foreground">{t(lang, 'archZeroFallback')}</p>
            </Card>
          </div>
        </div>
      </section>
    </>
  );
}
