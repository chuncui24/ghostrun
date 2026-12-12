import { Alert } from '@heroui/react';
import { Warning } from '@phosphor-icons/react';
import { t } from '../lib/i18n.js';

interface FooterProps {
  lang: 'zh' | 'en';
}

export function Footer({ lang }: FooterProps) {
  return (
    <footer className="border-t border-border/70 py-10 sm:py-12">
      <div className="mx-auto max-w-6xl px-4 sm:px-6">
        <Alert status="warning" className="mb-6">
          <Alert.Indicator>
            <Warning size={18} weight="fill" aria-hidden="true" />
          </Alert.Indicator>
          <Alert.Content>
            <Alert.Title className="text-sm font-bold">{t(lang, 'footerDisclaimerTitle')}</Alert.Title>
            <Alert.Description className="text-xs leading-relaxed sm:text-sm">
              {t(lang, 'footerDisclaimerBody')}
            </Alert.Description>
          </Alert.Content>
        </Alert>

        <div className="flex flex-col justify-between gap-6 sm:flex-row sm:items-start">
          <div className="max-w-2xl space-y-1.5 text-xs text-muted">
            <p>{t(lang, 'footerLicense')}</p>
            <p>{t(lang, 'footerThirdParty')}</p>
          </div>

          <nav className="flex flex-wrap gap-4 text-xs font-semibold sm:text-sm" aria-label="Footer links">
            <a href="https://github.com/chuncui24/ghostrun" target="_blank" rel="noopener noreferrer" className="text-accent hover:underline">
              {t(lang, 'footerRepo')}
            </a>
            <a href="https://github.com/chuncui24/ghostrun/releases" target="_blank" rel="noopener noreferrer" className="text-accent hover:underline">
              {t(lang, 'footerReleases')}
            </a>
            <a href="https://github.com/chuncui24/ghostrun/issues" target="_blank" rel="noopener noreferrer" className="text-accent hover:underline">
              {t(lang, 'footerIssues')}
            </a>
            <a href="https://github.com/chuncui24/ghostrun/blob/main/SECURITY.md" target="_blank" rel="noopener noreferrer" className="text-accent hover:underline">
              {t(lang, 'footerSecurity')}
            </a>
            <a href="https://github.com/chuncui24/ghostrun/blob/main/CONTRIBUTORS.md" target="_blank" rel="noopener noreferrer" className="text-accent hover:underline">
              {t(lang, 'footerContributors')}
            </a>
          </nav>
        </div>
      </div>
    </footer>
  );
}
