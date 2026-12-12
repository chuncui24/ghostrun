import { useEffect, useState } from 'react';
import { Navbar } from './components/Navbar';
import { HeroSection } from './components/HeroSection';
import { FeaturesBento } from './components/FeaturesBento';
import { SimLab } from './components/SimLab';
import { SkinShowcase } from './components/SkinShowcase';
import { ArchitectureSection } from './components/ArchitectureSection';
import { DownloadHub } from './components/DownloadHub';
import { QuickstartAndFaq } from './components/QuickstartAndFaq';
import { Footer } from './components/Footer';
import { resolveInitialLang, t } from './lib/i18n.js';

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
    } catch {
      // Ignore
    }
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
        className="sr-only focus:not-sr-only focus:fixed focus:top-3 focus:left-3 focus:z-[200] focus:rounded-lg focus:bg-accent focus:px-3.5 focus:py-2 focus:text-sm focus:font-semibold focus:text-accent-foreground"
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
        <FeaturesBento lang={lang} />

        <section id="lab" className="py-14 sm:py-18">
          <div className="mx-auto max-w-6xl px-4 sm:px-6">
            <header className="mb-8 max-w-2xl">
              <p className="mb-1.5 text-xs font-bold tracking-wider text-accent uppercase">
                {t(lang, 'labEyebrow')}
              </p>
              <h2 className="mb-2 text-2xl font-bold tracking-tight sm:text-3xl">
                {t(lang, 'labTitle')}
              </h2>
              <p className="text-sm text-muted sm:text-base">{t(lang, 'labDesc')}</p>
            </header>

            <div className="grid grid-cols-1 items-start gap-5 lg:grid-cols-[1.25fr_0.75fr]">
              <SimLab lang={lang} />
              <SkinShowcase lang={lang} />
            </div>
          </div>
        </section>

        <ArchitectureSection lang={lang} />
        <DownloadHub lang={lang} onVersionResolved={setVersionTag} />
        <QuickstartAndFaq lang={lang} />
      </main>

      <Footer lang={lang} />
    </div>
  );
}
