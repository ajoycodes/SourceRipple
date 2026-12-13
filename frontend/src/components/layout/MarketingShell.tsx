import { useEffect, useState } from 'react';
import { Link, Outlet, useLocation } from 'react-router';

import { features } from '@/app/features';
import { BrandIcon } from '@/components/shared/BrandIcon';
import { ThemeMenu } from '@/components/shared/ThemeMenu';
import { Button } from '@/components/ui/form/button';
import { useMe } from '@/features/auth/api';
import { hasSessionHint } from '@/lib/session-hint';
import { GitHubIcon, GitHubStarsBadge } from '@/marketing/components/GitHubStars';
import { REPO_URL, useGitHubRepo } from '@/marketing/hooks/useGitHubRepo';

import { MarketingMenu } from './MarketingMenu';
import { SECTION_LINKS } from './marketing-links';

import '@/styles/marketing/base.css';
import '@/styles/marketing/landing.css';
import '@/styles/marketing/sections.css';

const FOOTER_COLUMNS = [
  {
    title: 'Product',
    links: [
      { label: 'Features', to: { pathname: '/', hash: '#product' } },
      { label: 'How it works', to: { pathname: '/', hash: '#how' } },
      { label: 'Public radar', to: { pathname: '/radar' } },
    ],
  },
  {
    title: 'Developers',
    links: [
      { label: 'Docs', href: `${REPO_URL}#readme` },
      { label: 'REST API', to: { pathname: '/', hash: '#developers' } },
      { label: 'Webhooks', to: { pathname: '/', hash: '#developers' } },
      ...(features.mcpOnLandingPage
        ? [{ label: 'MCP', to: { pathname: '/', hash: '#developers' } }]
        : []),
    ],
  },
  {
    title: 'Project',
    links: [
      { label: 'GitHub', href: REPO_URL },
      { label: 'Contributing', href: `${REPO_URL}/blob/develop/CONTRIBUTING.md` },
      { label: 'Security', href: `${REPO_URL}/blob/develop/SECURITY.md` },
    ],
  },
  {
    title: 'Legal',
    links: [
      ...(features.legalPages
        ? [
            { label: 'Privacy', to: { pathname: '/privacy' } },
            { label: 'Terms', to: { pathname: '/terms' } },
          ]
        : []),
      { label: 'Contact', to: { pathname: '/contact' } },
    ],
  },
];

function useHashScroll() {
  const { hash, key } = useLocation();
  useEffect(() => {
    if (hash) {
      document.getElementById(hash.slice(1))?.scrollIntoView();
    }
  }, [hash, key]);
}

export function MarketingShell() {
  const stars = useGitHubRepo()?.stars ?? null;
  const [askForSession] = useState(hasSessionHint);
  const signedIn = Boolean(useMe({ enabled: askForSession }).data);
  useHashScroll();

  return (
    <div className="m-body flex min-h-screen flex-col">
      <a
        href="#marketing-main"
        className="sr-only focus:not-sr-only focus:fixed focus:top-3 focus:left-3 focus:z-50 focus:rounded-md focus:bg-primary-solid focus:px-3 focus:py-2 focus:text-xs focus:font-medium focus:text-primary-foreground"
      >
        Skip to content
      </a>
      <header className="m-nav">
        <div className="m-wrap">
          <Link to="/" className="m-logo">
            <BrandIcon className="brand" />
            SourceRipple
          </Link>

          <nav className="m-links" aria-label="Main">
            {SECTION_LINKS.map((link) => (
              <Link key={link.hash} to={{ pathname: '/', hash: link.hash }}>
                {link.label}
              </Link>
            ))}
            <a href={`${REPO_URL}#readme`} target="_blank" rel="noreferrer">
              Docs
            </a>
          </nav>

          <div className="m-actions">
            <ThemeMenu className="max-[720px]:hidden" />
            <a
              href={REPO_URL}
              target="_blank"
              rel="noreferrer"
              className="gh-pill"
              aria-label={
                stars === null ? 'SourceRipple on GitHub' : `SourceRipple on GitHub, ${stars} stars`
              }
            >
              <GitHubIcon />
              GitHub
              <GitHubStarsBadge stars={stars} />
            </a>
            {!signedIn && (
              <Button asChild variant="ghost" size="md" className="max-[720px]:hidden">
                <Link to="/login">Log in</Link>
              </Button>
            )}
            <Button
              asChild
              variant="inverse"
              size="md"
              shape="pill"
              className="max-[720px]:h-[44px]"
            >
              {signedIn ? (
                <Link to="/app">Open dashboard</Link>
              ) : (
                <Link to="/register">Get started</Link>
              )}
            </Button>
            <MarketingMenu stars={stars} signedIn={signedIn} />
          </div>
        </div>
      </header>

      <main id="marketing-main" tabIndex={-1} className="flex-1 outline-none">
        <Outlet />
      </main>

      <footer className="m-footer">
        <div className="m-wrap">
          <div className="m-footer-grid">
            <div className="m-footer-brand">
              <Link to="/" className="m-logo">
                <BrandIcon className="brand" />
                SourceRipple
              </Link>
              <p>Change intelligence for the web dependencies of software teams.</p>
            </div>
            {FOOTER_COLUMNS.map((column) => (
              <div key={column.title}>
                <h2>{column.title}</h2>
                <ul>
                  {column.links.map((link) => (
                    <li key={link.label}>
                      {'href' in link ? (
                        <a href={link.href} target="_blank" rel="noreferrer">
                          {link.label}
                        </a>
                      ) : (
                        <Link to={link.to}>{link.label}</Link>
                      )}
                    </li>
                  ))}
                </ul>
              </div>
            ))}
          </div>
          <div className="m-footer-base">
            <span>© 2026 SourceRipple · Apache-2.0</span>
            <span>Public preview</span>
          </div>
        </div>
      </footer>
    </div>
  );
}
