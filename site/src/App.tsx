import { useEffect, useState } from 'react';
import { Navbar } from '@/components/Navbar';
import { HeroSection } from '@/components/HeroSection';
import { PhysiologyWorkbench } from '@/components/PhysiologyWorkbench';
import { CapabilitiesGrid } from '@/components/CapabilitiesGrid';
import { SkinsAndPipeline } from '@/components/SkinsAndPipeline';
import { DownloadHub } from '@/components/DownloadHub';
import { SetupAndFaq } from '@/components/SetupAndFaq';
import { Footer } from '@/components/Footer';
import { resolveInitialLang, t } from '@/lib/i18n.js';

const THEME_KEY = 'ghostrun-theme';
const LANG_KEY = 'ghostrun-lang';

function getStoredTheme(): 'light' | 'dark' | null {
  try {
    const v = localStorage.getItem(THEME_KEY);
    return v === 'light' || v === 'dark' ? v : null;
  } catch {
    return null;
  }
}

export function App() {
  const [lang, setLang] = useState<'zh' | 'en'>(() => {
    try {
      return resolveInitialLang(localStorage.getItem(LANG_KEY)) as 'zh' | 'en';
    } catch {
      return 'zh';
    }
  });

  const [isDark, setIsDark] = useState<boolean>(() => {
    const stored = getStoredTheme();
    if (stored) return stored === 'dark';
    return typeof window !== 'undefined' && window.matchMedia('(prefers-color-scheme: dark)').matches;
  });

  const [versionTag, setVersionTag] = useState('v0.6.16');

  useEffect(() => {
    document.documentElement.lang = lang === 'en' ? 'en' : 'zh-CN';
    document.title = t(lang, 'pageTitle');
    try {
      localStorage.setItem(LANG_KEY, lang);
    } catch {}
  }, [lang]);

  const toggleTheme = () => {
    const mediaDark = window.matchMedia('(prefers-color-scheme: dark)').matches;
    const nextDark = !isDark;
    const target = nextDark ? 'dark' : 'light';
    const meta = document.querySelector('meta[name="color-scheme"]');

    if (nextDark === mediaDark) {
      try {
        localStorage.removeItem(THEME_KEY);
      } catch {}
      if (meta) meta.setAttribute('content', 'light dark');
      delete document.documentElement.dataset.theme;
    } else {
      try {
        localStorage.setItem(THEME_KEY, target);
      } catch {}
      if (meta) meta.setAttribute('content', target);
      document.documentElement.dataset.theme = target;
    }
    document.documentElement.classList.toggle('dark', nextDark);
    setIsDark(nextDark);
  };

  return (
    <div className="min-h-screen bg-background text-foreground">
      <a
        href="#main-content"
        className="sr-only focus:not-sr-only focus:fixed focus:top-3 focus:left-3 focus:z-[200] focus:rounded-md focus:bg-primary focus:px-3.5 focus:py-2 focus:text-xs focus:font-semibold focus:text-primary-foreground"
      >
        {t(lang, 'skipLink')}
      </a>

      <Navbar
        lang={lang}
        isDark={isDark}
        versionTag={versionTag}
        onToggleLang={() => setLang((prev) => (prev === 'zh' ? 'en' : 'zh'))}
        onToggleTheme={toggleTheme}
      />

      <main id="main-content">
        <HeroSection lang={lang} isDark={isDark} />
        <PhysiologyWorkbench lang={lang} />
        <CapabilitiesGrid lang={lang} />
        <SkinsAndPipeline lang={lang} />
        <DownloadHub lang={lang} onVersionResolved={setVersionTag} />
        <SetupAndFaq lang={lang} />
      </main>

      <Footer lang={lang} />
    </div>
  );
}
