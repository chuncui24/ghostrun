import { useEffect, useState } from 'react';
import { Alert, Button, Card, Chip, buttonVariants } from '@heroui/react';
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
    <section id="download" className="py-14 sm:py-20">
      <div className="mx-auto max-w-6xl px-4 sm:px-6">
        <header className="mb-8 max-w-2xl">
          <p className="mb-2 text-xs font-bold tracking-wider text-accent uppercase">
            {t(lang, 'dlEyebrow')}
          </p>
          <h2 className="mb-3 text-2xl font-bold tracking-tight sm:text-3xl">{t(lang, 'dlTitle')}</h2>
          <p className="text-sm text-muted sm:text-base">{t(lang, 'dlDesc')}</p>
        </header>

        <Card className="mb-5 flex flex-col justify-between gap-3 p-4 sm:flex-row sm:items-center sm:px-6">
          <div className="flex flex-wrap items-center gap-2.5">
            <span className="text-xs font-medium text-muted">{t(lang, 'dlLatestLabel')}</span>
            <Chip size="sm" variant="soft" color="accent" className="tabular font-bold">
              {release.tag}
            </Chip>
            {release.publishedAt && (
              <span className="tabular text-xs text-muted">{release.publishedAt.slice(0, 10)}</span>
            )}
          </div>
          <div className="flex flex-wrap gap-2">
            <a
              href={release.assets.checksums?.url ?? release.htmlUrl}
              target="_blank"
              rel="noopener noreferrer"
              className={buttonVariants({ variant: 'tertiary', size: 'sm' })}
            >
              {t(lang, 'dlChecksums')}
            </a>
            <a
              href={release.htmlUrl}
              target="_blank"
              rel="noopener noreferrer"
              className={buttonVariants({ variant: 'tertiary', size: 'sm' })}
            >
              {t(lang, 'dlReleaseNotes')}
            </a>
          </div>
        </Card>

        <div className="grid grid-cols-1 gap-5 sm:grid-cols-2 lg:grid-cols-4">
          {cards.map((c) => {
            const isRec = platform === c.key;
            return (
              <Card
                key={c.key}
                className={`justify-between gap-4 p-5 ${isRec ? 'ring-2 ring-accent' : ''}`}
              >
                <div>
                  <div className="mb-2 flex items-start justify-between gap-2">
                    <h3 className="text-base font-bold">{c.title}</h3>
                    {isRec && (
                      <Chip size="sm" variant="primary" color="accent">
                        {t(lang, 'dlRecommendedBadge')}
                      </Chip>
                    )}
                  </div>
                  {c.warnChip && (
                    <Chip size="sm" variant="soft" color="warning" className="mb-2">
                      {c.warnChip}
                    </Chip>
                  )}
                  <p className="text-xs leading-relaxed text-muted sm:text-sm">{c.desc}</p>
                </div>

                <a
                  href={c.asset?.url ?? release.htmlUrl}
                  target="_blank"
                  rel="noopener noreferrer"
                  className={buttonVariants({ variant: isRec ? 'primary' : 'secondary', fullWidth: true })}
                >
                  <DownloadSimple size={16} weight="bold" aria-hidden="true" />
                  <span>{c.btn}</span>
                  {c.asset?.sizeText && <span className="tabular ml-auto opacity-85">{c.asset.sizeText}</span>}
                </a>
              </Card>
            );
          })}

          <Card
            className={`justify-between gap-4 p-5 ${platform === 'linux' ? 'ring-2 ring-accent' : ''}`}
          >
            <div>
              <div className="mb-2 flex items-start justify-between gap-2">
                <h3 className="text-base font-bold">{t(lang, 'dlLinuxTitle')}</h3>
                {platform === 'linux' && (
                  <Chip size="sm" variant="primary" color="accent">
                    {t(lang, 'dlRecommendedBadge')}
                  </Chip>
                )}
              </div>
              <p className="text-xs leading-relaxed text-muted sm:text-sm">{t(lang, 'dlLinuxDesc')}</p>
            </div>

            <div className="flex items-center justify-between gap-2 rounded-2xl bg-fill px-3 py-2">
              <code className="font-mono text-xs font-semibold">make editor-linux</code>
              <Button
                size="sm"
                variant="tertiary"
                onPress={async () => {
                  try {
                    await navigator.clipboard.writeText('make editor-linux');
                    setCopied(true);
                    setTimeout(() => setCopied(false), 1800);
                  } catch {
                    // Ignore
                  }
                }}
              >
                {copied ? <Check size={14} aria-hidden="true" /> : <Copy size={14} aria-hidden="true" />}
                <span>{t(lang, copied ? 'dlLinuxCopied' : 'dlLinuxCopy')}</span>
              </Button>
            </div>
          </Card>
        </div>

        <Alert status="accent" className="mt-5">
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
