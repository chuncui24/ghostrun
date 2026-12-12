import { useEffect, useState } from 'react';
import { Check, Copy, Download, ShieldCheck } from 'lucide-react';
import { Alert, AlertDescription } from '@/components/ui/alert';
import { Badge } from '@/components/ui/badge';
import { Button } from '@/components/ui/button';
import { Card } from '@/components/ui/card';
import { FALLBACK_RELEASE, detectPlatform, fetchLatestRelease } from '@/lib/releases.js';
import { t } from '@/lib/i18n.js';

interface ReleaseAssetInfo {
  name: string;
  url: string;
  size: number;
  sizeText: string;
}

interface ReleaseInfo {
  tag: string;
  version: string;
  publishedAt: string | null;
  htmlUrl: string;
  assets: {
    androidApk: ReleaseAssetInfo | null;
    winX64: ReleaseAssetInfo | null;
    winArm64: ReleaseAssetInfo | null;
    checksums: ReleaseAssetInfo | null;
  };
}

interface DownloadHubProps {
  lang: 'zh' | 'en';
  onVersionResolved?: (tag: string) => void;
}

export function DownloadHub({ lang, onVersionResolved }: DownloadHubProps) {
  const [release, setRelease] = useState<ReleaseInfo>(FALLBACK_RELEASE as ReleaseInfo);
  const [platform, setPlatform] = useState('unknown');
  const [copied, setCopied] = useState(false);

  useEffect(() => {
    let active = true;
    (async () => {
      let arch = '';
      try {
        const nav = navigator as Navigator & {
          userAgentData?: { getHighEntropyValues?: (hints: string[]) => Promise<{ architecture?: string }> };
        };
        if (nav.userAgentData?.getHighEntropyValues) {
          const hints = await nav.userAgentData.getHighEntropyValues(['architecture']);
          arch = hints.architecture || '';
        }
      } catch {}
      if (!active) return;
      setPlatform(detectPlatform({ userAgent: navigator.userAgent, platform: navigator.platform, architecture: arch }));

      const { release: latest } = await fetchLatestRelease();
      if (!active) return;
      const typedLatest = latest as ReleaseInfo;
      setRelease(typedLatest);
      onVersionResolved?.(typedLatest.tag);
    })();
    return () => {
      active = false;
    };
  }, [onVersionResolved]);

  const cards = [
    {
      key: 'android',
      title: t(lang, 'dlAndroidTitle'),
      desc: t(lang, 'dlAndroidDesc'),
      btn: t(lang, 'dlAndroidBtn'),
      asset: release.assets.androidApk,
      warnChip: null,
    },
    {
      key: 'win-x64',
      title: t(lang, 'dlWinX64Title'),
      desc: t(lang, 'dlWinX64Desc'),
      btn: t(lang, 'dlWinX64Btn'),
      asset: release.assets.winX64,
      warnChip: null,
    },
    {
      key: 'win-arm64',
      title: t(lang, 'dlWinArmTitle'),
      desc: t(lang, 'dlWinArmDesc'),
      btn: t(lang, 'dlWinArmBtn'),
      asset: release.assets.winArm64,
      warnChip: 'Snapdragon X · #96',
    },
  ];

  return (
    <section id="releases" className="py-14 sm:py-18">
      <div className="mx-auto max-w-6xl px-4 sm:px-6">
        <header className="mb-8 max-w-2xl">
          <p className="mb-1.5 font-mono text-xs font-semibold tracking-wider text-telemetry uppercase">
            05 // RELEASES
          </p>
          <h2 className="mb-2 text-2xl font-bold tracking-tight sm:text-3xl">{t(lang, 'dlTitle')}</h2>
          <p className="text-sm text-muted-foreground">{t(lang, 'dlDesc')}</p>
        </header>

        <Card className="mb-4 flex flex-col justify-between gap-3 p-4 sm:flex-row sm:items-center">
          <div className="flex flex-wrap items-center gap-2.5">
            <span className="font-mono text-xs text-muted-foreground">{t(lang, 'dlLatestLabel')}</span>
            <Badge variant="telemetry" className="tabular font-mono">{release.tag}</Badge>
            {release.publishedAt && (
              <span className="tabular font-mono text-xs text-muted-foreground">
                {release.publishedAt.slice(0, 10)}
              </span>
            )}
          </div>
          <div className="flex flex-wrap gap-2">
            <Button variant="outline" size="sm" asChild>
              <a href={release.assets.checksums?.url ?? release.htmlUrl} target="_blank" rel="noopener noreferrer">
                {t(lang, 'dlChecksums')}
              </a>
            </Button>
            <Button variant="outline" size="sm" asChild>
              <a href={release.htmlUrl} target="_blank" rel="noopener noreferrer">
                {t(lang, 'dlReleaseNotes')}
              </a>
            </Button>
          </div>
        </Card>

        <div className="grid grid-cols-1 gap-4 sm:grid-cols-2 lg:grid-cols-4">
          {cards.map((c) => {
            const isRec = platform === c.key;
            return (
              <Card
                key={c.key}
                className={`flex flex-col justify-between gap-4 p-5 ${isRec ? 'border-foreground ring-1 ring-foreground' : ''}`}
              >
                <div>
                  <div className="mb-2 flex items-start justify-between gap-2">
                    <h3 className="text-sm font-bold">{c.title}</h3>
                    {isRec && <Badge>{t(lang, 'dlRecommendedBadge')}</Badge>}
                  </div>
                  {c.warnChip && (
                    <Badge variant="caution" className="mb-2 font-mono text-[11px]">{c.warnChip}</Badge>
                  )}
                  <p className="text-xs leading-relaxed text-muted-foreground">{c.desc}</p>
                </div>

                <Button variant={isRec ? 'default' : 'outline'} className="w-full justify-between" asChild>
                  <a href={c.asset?.url ?? release.htmlUrl} target="_blank" rel="noopener noreferrer">
                    <span className="inline-flex items-center gap-1.5">
                      <Download className="h-3.5 w-3.5" aria-hidden="true" />
                      <span>{c.btn}</span>
                    </span>
                    {c.asset?.sizeText && <span className="tabular font-mono text-xs opacity-80">{c.asset.sizeText}</span>}
                  </a>
                </Button>
              </Card>
            );
          })}

          <Card className={`flex flex-col justify-between gap-4 p-5 ${platform === 'linux' ? 'border-foreground ring-1 ring-foreground' : ''}`}>
            <div>
              <div className="mb-2 flex items-start justify-between gap-2">
                <h3 className="text-sm font-bold">{t(lang, 'dlLinuxTitle')}</h3>
                {platform === 'linux' && <Badge>{t(lang, 'dlRecommendedBadge')}</Badge>}
              </div>
              <p className="text-xs leading-relaxed text-muted-foreground">{t(lang, 'dlLinuxDesc')}</p>
            </div>

            <div className="flex items-center justify-between gap-2 rounded-lg border border-border bg-muted/50 px-3 py-1.5">
              <code className="font-mono text-xs font-semibold">make editor-linux</code>
              <Button
                size="sm"
                variant="ghost"
                className="h-7 px-2 text-xs"
                onClick={async () => {
                  try {
                    await navigator.clipboard.writeText('make editor-linux');
                    setCopied(true);
                    setTimeout(() => setCopied(false), 1800);
                  } catch {}
                }}
              >
                {copied ? <Check className="h-3.5 w-3.5 text-signal" /> : <Copy className="h-3.5 w-3.5" />}
                <span>{t(lang, copied ? 'dlLinuxCopied' : 'dlLinuxCopy')}</span>
              </Button>
            </div>
          </Card>
        </div>

        <Alert variant="telemetry" className="mt-4">
          <ShieldCheck className="h-4 w-4" aria-hidden="true" />
          <AlertDescription>{t(lang, 'dlSecurityBanner')}</AlertDescription>
        </Alert>
      </div>
    </section>
  );
}
