import { useState } from 'react';
import { Button, Chip } from '@heroui/react';
import { GithubLogo, List, Moon, Sun, X } from '@phosphor-icons/react';
import { t } from '../lib/i18n.js';

interface NavbarProps {
  lang: 'zh' | 'en';
  isDark: boolean;
  versionTag: string;
  onToggleLang: () => void;
  onToggleTheme: () => void;
}

export function Navbar({ lang, isDark, versionTag, onToggleLang, onToggleTheme }: NavbarProps) {
  const [menuOpen, setMenuOpen] = useState(false);

  const navItems = [
    { href: '#features', label: t(lang, 'navFeatures') },
    { href: '#lab', label: t(lang, 'navLab') },
    { href: '#architecture', label: t(lang, 'navArch') },
    { href: '#download', label: t(lang, 'navDownload') },
    { href: '#quickstart', label: t(lang, 'navQuickstart') },
    { href: '#faq', label: t(lang, 'navFaq') },
  ];

  return (
    <header className="sticky top-0 z-50 border-b border-border/70 bg-background/80 backdrop-blur-xl">
      <div className="mx-auto flex max-w-6xl items-center justify-between gap-3 px-4 py-2.5 sm:px-6">
        <a href="#hero" className="flex shrink-0 items-center gap-2.5 text-foreground no-underline">
          <img
            src="./assets/ghostrun-icon.png"
            width={28}
            height={28}
            alt=""
            aria-hidden="true"
            className="rounded-lg"
          />
          <span className="text-base font-bold tracking-tight">GhostRun</span>
          <Chip size="sm" variant="soft" color="accent" className="tabular font-semibold">
            {versionTag}
          </Chip>
        </a>

        <nav className="hidden items-center gap-1 lg:flex" aria-label={t(lang, 'navAria')}>
          {navItems.map((item) => (
            <a
              key={item.href}
              href={item.href}
              className="rounded-lg px-3 py-1.5 text-sm font-medium text-muted transition-colors hover:bg-default/60 hover:text-foreground"
            >
              {item.label}
            </a>
          ))}
        </nav>

        <div className="flex shrink-0 items-center gap-2">
          <Button
            size="sm"
            variant="outline"
            onPress={onToggleLang}
            aria-pressed={lang === 'en'}
            aria-label={t(lang, 'langToggleAria')}
            className="rounded-full font-semibold"
          >
            中 / EN
          </Button>

          <Button
            size="sm"
            variant="outline"
            isIconOnly
            onPress={onToggleTheme}
            aria-label={t(lang, isDark ? 'themeToLight' : 'themeToDark')}
            className="rounded-full"
          >
            {isDark ? <Sun size={18} weight="duotone" aria-hidden="true" /> : <Moon size={18} weight="duotone" aria-hidden="true" />}
          </Button>

          <a
            href="https://github.com/chuncui24/ghostrun"
            target="_blank"
            rel="noopener noreferrer"
            className="hidden h-8 items-center gap-1.5 rounded-full border border-border bg-surface px-3 text-xs font-semibold text-foreground transition-colors hover:bg-default sm:inline-flex"
          >
            <GithubLogo size={15} weight="fill" aria-hidden="true" />
            <span>{t(lang, 'githubLabel')}</span>
          </a>

          <Button
            size="sm"
            variant="outline"
            isIconOnly
            onPress={() => setMenuOpen((prev) => !prev)}
            aria-expanded={menuOpen}
            aria-label={t(lang, 'menuOpen')}
            className="rounded-full lg:hidden"
          >
            {menuOpen ? <X size={18} aria-hidden="true" /> : <List size={18} aria-hidden="true" />}
          </Button>
        </div>
      </div>

      {menuOpen && (
        <nav
          aria-label={t(lang, 'navAria')}
          className="border-t border-border/60 bg-background/95 px-4 py-3 backdrop-blur-xl lg:hidden"
        >
          <ul className="grid grid-cols-2 gap-1.5">
            {navItems.map((item) => (
              <li key={item.href}>
                <a
                  href={item.href}
                  onClick={() => setMenuOpen(false)}
                  className="block rounded-lg px-3 py-2 text-sm font-medium text-foreground hover:bg-default"
                >
                  {item.label}
                </a>
              </li>
            ))}
          </ul>
        </nav>
      )}
    </header>
  );
}
