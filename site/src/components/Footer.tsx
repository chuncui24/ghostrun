import { AlertTriangle } from 'lucide-react';
import { Alert, AlertDescription, AlertTitle } from '@/components/ui/alert';
import { Separator } from '@/components/ui/separator';
import { t } from '@/lib/i18n.js';

interface FooterProps {
  lang: 'zh' | 'en';
}

export function Footer({ lang }: FooterProps) {
  return (
    <footer className="border-t border-border py-10 sm:py-12">
      <div className="mx-auto max-w-6xl px-4 sm:px-6">
        <Alert variant="caution">
          <AlertTriangle className="h-4 w-4" aria-hidden="true" />
          <AlertTitle>{t(lang, 'footerDisclaimerTitle')}</AlertTitle>
          <AlertDescription>{t(lang, 'footerDisclaimerBody')}</AlertDescription>
        </Alert>

        <Separator className="my-8" />

        <div className="flex flex-col justify-between gap-6 sm:flex-row sm:items-start">
          <div className="max-w-2xl space-y-1.5 text-xs text-muted-foreground">
            <p>{t(lang, 'footerLicense')}</p>
            <p>{t(lang, 'footerThirdParty')}</p>
          </div>

          <nav className="flex flex-wrap gap-4 text-xs font-medium" aria-label="Footer links">
            <a href="https://github.com/chuncui24/ghostrun" target="_blank" rel="noopener noreferrer" className="text-telemetry hover:underline">
              {t(lang, 'footerRepo')}
            </a>
            <a href="https://github.com/chuncui24/ghostrun/releases" target="_blank" rel="noopener noreferrer" className="text-telemetry hover:underline">
              {t(lang, 'footerReleases')}
            </a>
            <a href="https://github.com/chuncui24/ghostrun/issues" target="_blank" rel="noopener noreferrer" className="text-telemetry hover:underline">
              {t(lang, 'footerIssues')}
            </a>
            <a href="https://github.com/chuncui24/ghostrun/blob/main/SECURITY.md" target="_blank" rel="noopener noreferrer" className="text-telemetry hover:underline">
              {t(lang, 'footerSecurity')}
            </a>
            <a href="https://github.com/chuncui24/ghostrun/blob/main/CONTRIBUTORS.md" target="_blank" rel="noopener noreferrer" className="text-telemetry hover:underline">
              {t(lang, 'footerContributors')}
            </a>
          </nav>
        </div>
      </div>
    </footer>
  );
}
