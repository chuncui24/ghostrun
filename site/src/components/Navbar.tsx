import { useState } from 'react';
import { Button, Card, Chip, Separator, buttonVariants } from '@heroui/react';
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
    { href: '#cockpit', label: t(lang, 'navLab') },
    { href: '#features', label: t(lang, 'navFeatures') },
    { href: '#skins', label: t(lang, 'skinTitle') },
    { href: '#architecture', label: t(lang, 'navArch') },
    { href: '#download', label: t(lang, 'navDownload') },
    { href: '#faq', label: t(lang, 'navFaq') },
  ];

  return (
    <header className="sticky top-0 z-50 bg-background/75 backdrop-blur-xl">
      <div className="mx-auto flex max-w-6xl items-center justify-between gap-3 px-4 py-3 sm:px-6">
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
          <Chip size="sm" variant="soft" color="accent" className="tabular hidden font-semibold sm:inline-flex">
            {versionTag}
          </Chip>
        </a>

        <nav
          className="hidden items-center gap-0.5 rounded-full bg-fill p-1 lg:flex"
          aria-label={t(lang, 'navAria')}
        >
          {navItems.map((item) => (
            <a
              key={item.href}
              href={item.href}
              className="rounded-full px-3 py-1 text-xs font-medium text-muted transition-all hover:bg-surface hover:text-foreground hover:shadow-surface"
            >
              {item.label}
            </a>
          ))}
        </nav>

        <div className="flex shrink-0 items-center gap-1.5 sm:gap-2">
          <Button
            size="sm"
            variant="tertiary"
            onPress={onToggleLang}
            aria-pressed={lang === 'en'}
            aria-label={t(lang, 'langToggleAria')}
            className="font-semibold"
          >
            中 / EN
          </Button>

          <Button
            size="sm"
            variant="tertiary"
            isIconOnly
            onPress={onToggleTheme}
            aria-label={t(lang, isDark ? 'themeToLight' : 'themeToDark')}
          >
            {isDark ? <Sun size={18} weight="duotone" aria-hidden="true" /> : <Moon size={18} weight="duotone" aria-hidden="true" />}
          </Button>

          <a
            href="https://github.com/chuncui24/ghostrun"
            target="_blank"
            rel="noopener noreferrer"
            className={`${buttonVariants({ variant: 'secondary', size: 'sm' })} hidden sm:inline-flex`}
          >
            <GithubLogo size={15} weight="fill" aria-hidden="true" />
            <span>{t(lang, 'githubLabel')}</span>
          </a>

          <Button
            size="sm"
            variant="tertiary"
            isIconOnly
            onPress={() => setMenuOpen((prev) => !prev)}
            aria-expanded={menuOpen}
            aria-label={t(lang, 'menuOpen')}
            className="lg:hidden"
          >
            {menuOpen ? <X size={18} aria-hidden="true" /> : <List size={18} aria-hidden="true" />}
          </Button>
        </div>
      </div>
      <Separator />

      {menuOpen && (
        <div className="px-4 py-3 lg:hidden">
          <Card className="p-2">
            <nav aria-label={t(lang, 'navAria')}>
              <ul className="grid grid-cols-2 gap-1">
                {navItems.map((item) => (
                  <li key={item.href}>
                    <a
                      href={item.href}
                      onClick={() => setMenuOpen(false)}
                      className="block rounded-2xl px-3 py-2 text-sm font-medium text-foreground transition-colors hover:bg-default"
                    >
                      {item.label}
                    </a>
                  </li>
                ))}
              </ul>
            </nav>
          </Card>
        </div>
      )}
    </header>
  );
}
