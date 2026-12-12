import { useState } from 'react';
import { ArrowUpRight, Menu, Moon, Sun, X } from 'lucide-react';
import { Badge } from '@/components/ui/badge';
import { Button } from '@/components/ui/button';
import { t } from '@/lib/i18n.js';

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
    { href: '#workbench', label: t(lang, 'navLab') },
    { href: '#capabilities', label: t(lang, 'navFeatures') },
    { href: '#skins', label: t(lang, 'skinTitle') },
    { href: '#architecture', label: t(lang, 'navArch') },
    { href: '#releases', label: t(lang, 'navDownload') },
    { href: '#faq', label: t(lang, 'navFaq') },
  ];

  return (
    <header className="sticky top-0 z-50 border-b border-border bg-background/85 backdrop-blur-md">
      <div className="mx-auto flex h-14 max-w-6xl items-center justify-between gap-3 px-4 sm:px-6">
        <a href="#hero" className="flex shrink-0 items-center gap-2.5 text-foreground no-underline">
          <img
            src="./assets/ghostrun-icon.png"
            width={24}
            height={24}
            alt=""
            aria-hidden="true"
            className="rounded-md border border-border"
          />
          <span className="text-sm font-bold tracking-tight">GhostRun</span>
          <Badge variant="outline" className="tabular hidden font-mono text-[11px] sm:inline-flex">
            {versionTag}
          </Badge>
        </a>

        <nav className="hidden items-center gap-1 lg:flex" aria-label={t(lang, 'navAria')}>
          {navItems.map((item) => (
            <a
              key={item.href}
              href={item.href}
              className="rounded-md px-2.5 py-1.5 text-xs font-medium text-muted-foreground transition-colors hover:bg-accent hover:text-foreground"
            >
              {item.label}
            </a>
          ))}
        </nav>

        <div className="flex shrink-0 items-center gap-1.5">
          <Button
            size="sm"
            variant="ghost"
            onClick={onToggleLang}
            aria-pressed={lang === 'en'}
            aria-label={t(lang, 'langToggleAria')}
            className="font-mono text-xs"
          >
            中 / EN
          </Button>

          <Button
            size="icon"
            variant="ghost"
            onClick={onToggleTheme}
            aria-label={t(lang, isDark ? 'themeToLight' : 'themeToDark')}
          >
            {isDark ? <Sun aria-hidden="true" /> : <Moon aria-hidden="true" />}
          </Button>

          <Button variant="outline" size="sm" asChild className="hidden sm:inline-flex">
            <a href="https://github.com/chuncui24/ghostrun" target="_blank" rel="noopener noreferrer">
              <span>{t(lang, 'githubLabel')}</span>
              <ArrowUpRight className="h-3.5 w-3.5" aria-hidden="true" />
            </a>
          </Button>

          <Button
            size="icon"
            variant="outline"
            onClick={() => setMenuOpen((prev) => !prev)}
            aria-expanded={menuOpen}
            aria-label={t(lang, 'menuOpen')}
            className="lg:hidden"
          >
            {menuOpen ? <X aria-hidden="true" /> : <Menu aria-hidden="true" />}
          </Button>
        </div>
      </div>

      {menuOpen && (
        <nav
          aria-label={t(lang, 'navAria')}
          className="border-t border-border bg-background px-4 py-3 lg:hidden"
        >
          <ul className="grid grid-cols-2 gap-1">
            {navItems.map((item) => (
              <li key={item.href}>
                <a
                  href={item.href}
                  onClick={() => setMenuOpen(false)}
                  className="block rounded-md px-3 py-2 text-xs font-medium text-foreground hover:bg-accent"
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
