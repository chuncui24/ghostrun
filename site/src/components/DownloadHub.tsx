import { useEffect, useState } from 'react';
import { Alert, Button, Card, Chip } from '@heroui/react';
import { Check, Copy, DownloadSimple, ShieldCheck } from '@phosphor-icons/react';
import { FALLBACK_RELEASE, detectPlatform, fetchLatestRelease } from '../lib/releases.js';
import { t } from '../lib/i18n.js';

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
      } catch {
        // Ignore
      }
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
    },
    {
      key: 'win-x64',
      title: t(lang, 'dlWinX64Title'),
      desc: t(lang, 'dlWinX64Desc'),
      btn: t(lang, 'dlWinX64Btn'),
      asset: release.assets.winX64,
    },
    {
      key: 'win-arm64',
      title: t(lang, 'dlWinArmTitle'),
      desc: t(lang, 'dlWinArmDesc'),
      btn: t(lang, 'dlWinArmBtn'),
      asset: release.assets.winArm64,
    },
  ];

  return (
    <section id="download" className="py-14 sm:py-18">
      <div className="mx-auto max-w-6xl px-4 sm:px-6">
        <header className="mb-8 max-w-2xl">
          <p className="mb-1.5 text-xs font-bold tracking-wider text-accent uppercase">
            {t(lang, 'dlEyebrow')}
          </p>
          <h2 className="mb-2 text-2xl font-bold tracking-tight sm:text-3xl">{t(lang, 'dlTitle')}</h2>
          <p className="text-sm text-muted sm:text-base">{t(lang, 'dlDesc')}</p>
        </header>

        <Card className="mb-4 flex flex-col justify-between gap-3 border border-border/80 bg-surface p-4 sm:flex-row sm:items-center">
          <div className="flex flex-wrap items-center gap-2.5">
            <span className="text-xs font-medium text-muted">{t(lang, 'dlLatestLabel')}</span>
            <Chip size="sm" variant="soft" color="accent" className="tabular font-bold">
              {release.tag}
            </Chip>
            {release.publishedAt && (
              <span className="tabular text-xs text-muted">{release.publishedAt.slice(0, 10)}</span>
            )}
          </div>
          <div className="flex flex-wrap gap-4 text-xs font-semibold sm:text-sm">
            <a
              href={release.assets.checksums?.url ?? release.htmlUrl}
              target="_blank"
              rel="noopener noreferrer"
              className="text-accent hover:underline"
            >
              {t(lang, 'dlChecksums')}
            </a>
            <a
              href={release.htmlUrl}
              target="_blank"
              rel="noopener noreferrer"
              className="text-accent hover:underline"
            >
              {t(lang, 'dlReleaseNotes')}
            </a>
          </div>
        </Card>

        <div className="grid grid-cols-1 gap-4 sm:grid-cols-2 lg:grid-cols-4">
          {cards.map((c) => {
            const isRec = platform === c.key;
            return (
              <Card
                key={c.key}
                className={`flex flex-col justify-between gap-4 border p-5 ${
                  isRec ? 'border-accent ring-1 ring-accent' : 'border-border/80'
                } bg-surface`}
              >
                <div>
                  <div className="mb-2 flex items-start justify-between gap-2">
                    <h3 className="text-base font-bold">{c.title}</h3>
                    {isRec && (
                      <Chip size="sm" variant="soft" color="accent">
                        {t(lang, 'dlRecommendedBadge')}
                      </Chip>
                    )}
                  </div>
                  <p className="text-xs leading-relaxed text-muted sm:text-sm">{c.desc}</p>
                </div>

                <a
                  href={c.asset?.url ?? release.htmlUrl}
                  target="_blank"
                  rel="noopener noreferrer"
                  className="inline-flex h-10 w-full items-center justify-between rounded-xl bg-accent px-3.5 text-xs font-semibold text-accent-foreground transition-opacity hover:opacity-90"
                >
                  <span className="inline-flex items-center gap-1.5">
                    <DownloadSimple size={16} weight="bold" aria-hidden="true" />
                    <span>{c.btn}</span>
                  </span>
                  {c.asset?.sizeText && <span className="tabular opacity-90">{c.asset.sizeText}</span>}
                </a>
              </Card>
            );
          })}

          <Card
            className={`flex flex-col justify-between gap-4 border p-5 ${
              platform === 'linux' ? 'border-accent ring-1 ring-accent' : 'border-border/80'
            } bg-surface`}
          >
            <div>
              <div className="mb-2 flex items-start justify-between gap-2">
                <h3 className="text-base font-bold">{t(lang, 'dlLinuxTitle')}</h3>
                {platform === 'linux' && (
                  <Chip size="sm" variant="soft" color="accent">
                    {t(lang, 'dlRecommendedBadge')}
                  </Chip>
                )}
              </div>
              <p className="text-xs leading-relaxed text-muted sm:text-sm">{t(lang, 'dlLinuxDesc')}</p>
            </div>

            <div className="flex items-center justify-between gap-2 rounded-xl border border-border bg-default/50 px-3 py-2">
              <code className="font-mono text-xs">make editor-linux</code>
              <Button
                size="sm"
                variant="outline"
                onPress={async () => {
                  try {
                    await navigator.clipboard.writeText('make editor-linux');
                    setCopied(true);
                    setTimeout(() => setCopied(false), 1800);
                  } catch {
                    // Ignore
                  }
                }}
                className="h-7 rounded-lg px-2 text-xs"
              >
                {copied ? <Check size={14} aria-hidden="true" /> : <Copy size={14} aria-hidden="true" />}
                <span>{t(lang, copied ? 'dlLinuxCopied' : 'dlLinuxCopy')}</span>
              </Button>
            </div>
          </Card>
        </div>

        <Alert status="accent" className="mt-4">
          <Alert.Indicator>
            <ShieldCheck size={18} weight="duotone" aria-hidden="true" />
          </Alert.Indicator>
          <Alert.Content>
            <Alert.Description className="text-xs leading-relaxed sm:text-sm">
              {t(lang, 'dlSecurityBanner')}
            </Alert.Description>
          </Alert.Content>
        </Alert>
      </div>
    </section>
  );
}
