import { createBrowserRouter } from 'react-router';

import { features } from '@/app/features';
import { RequireAuth } from '@/app/guards/RequireAuth';
import { RequireRole } from '@/app/guards/RequireRole';
import { NotFoundPage } from '@/app/pages/NotFoundPage';
import { RouteErrorBoundary } from '@/app/pages/RouteErrorBoundary';
import type { CrumbHandle } from '@/hooks/useRouteCrumbs';
import { RouteFallback } from '@/components/shared/RouteFallback';
// Public pages ship in the entry chunk: a lazy hop would hold back their first paint on slow phones.
import { MarketingShell } from '@/components/layout/MarketingShell';
import { LandingPage } from '@/marketing/pages/LandingPage';
import { ContactPage } from '@/marketing/pages/ContactPage';
import { PrivacyPage } from '@/marketing/pages/PrivacyPage';
import { RadarPage } from '@/marketing/pages/RadarPage';
import { TermsPage } from '@/marketing/pages/TermsPage';

const crumb = (label: string): CrumbHandle => ({ crumb: label });

export const router = createBrowserRouter([
  {
    HydrateFallback: RouteFallback,
    ErrorBoundary: RouteErrorBoundary,
    children: [
      {
        Component: MarketingShell,
        children: [
          {
            index: true,
            Component: LandingPage,
          },
          ...(features.legalPages
            ? [
                { path: 'privacy', Component: PrivacyPage },
                { path: 'terms', Component: TermsPage },
              ]
            : []),
          { path: 'contact', Component: ContactPage },
          { path: 'radar', Component: RadarPage },
        ],
      },
      {
        path: 'login',
        lazy: () =>
          import('@/features/auth/pages/LoginPage').then((m) => ({ Component: m.LoginPage })),
      },
      {
        path: 'register',
        lazy: () =>
          import('@/features/auth/pages/RegisterPage').then((m) => ({ Component: m.RegisterPage })),
      },
      {
        path: 'app',
        Component: RequireAuth,
        children: [
          {
            lazy: () =>
              import('@/components/layout/AppShell').then((m) => ({ Component: m.AppShell })),
            ErrorBoundary: RouteErrorBoundary,
            children: [
              {
                index: true,
                handle: crumb('Overview'),
                lazy: () =>
                  import('@/features/overview/pages/OverviewPage').then((m) => ({
                    Component: m.OverviewPage,
                  })),
              },
              {
                path: 'onboarding',
                handle: crumb('Get started'),
                lazy: () =>
                  import('@/features/onboarding/pages/OnboardingPage').then((m) => ({
                    Component: m.OnboardingPage,
                  })),
              },
              {
                path: 'projects',
                handle: crumb('Projects'),
                children: [
                  {
                    index: true,
                    lazy: () =>
                      import('@/features/projects/pages/ProjectsPage').then((m) => ({
                        Component: m.ProjectsPage,
                      })),
                  },
                  {
                    path: ':projectId',
                    handle: crumb('Project'),
                    lazy: () =>
                      import('@/features/projects/pages/ProjectDetailPage').then((m) => ({
                        Component: m.ProjectDetailPage,
                      })),
                  },
                ],
              },
              {
                path: 'watches',
                handle: crumb('Sources'),
                children: [
                  {
                    index: true,
                    lazy: () =>
                      import('@/features/watches/pages/WatchesPage').then((m) => ({
                        Component: m.WatchesPage,
                      })),
                  },
                  {
                    path: 'new',
                    handle: crumb('New watch'),
                    lazy: () =>
                      import('@/features/watches/pages/NewWatchPage').then((m) => ({
                        Component: m.NewWatchPage,
                      })),
                  },
                  {
                    path: ':watchId',
                    handle: crumb('Watch'),
                    lazy: () =>
                      import('@/features/watches/pages/WatchDetailPage').then((m) => ({
                        Component: m.WatchDetailPage,
                      })),
                  },
                ],
              },
              {
                path: 'changes',
                handle: crumb('Changes'),
                children: [
                  {
                    index: true,
                    lazy: () =>
                      import('@/features/changes/pages/ChangesPage').then((m) => ({
                        Component: m.ChangesPage,
                      })),
                  },
                  {
                    path: ':changeId',
                    handle: crumb('Change'),
                    lazy: () =>
                      import('@/features/changes/pages/ChangeDetailPage').then((m) => ({
                        Component: m.ChangeDetailPage,
                      })),
                  },
                ],
              },
              {
                path: 'dependencies',
                handle: crumb('Dependency Map'),
                lazy: () =>
                  import('@/features/dependencies/pages/DependencyMapPage').then((m) => ({
                    Component: m.DependencyMapPage,
                  })),
              },
              {
                path: 'impacts',
                handle: crumb('Impact Inbox'),
                lazy: () =>
                  import('@/features/impacts/pages/ImpactInboxPage').then((m) => ({
                    Component: m.ImpactInboxPage,
                  })),
              },
              {
                path: 'integrations',
                handle: crumb('Integrations'),
                lazy: () =>
                  import('@/features/integrations/pages/IntegrationsPage').then((m) => ({
                    Component: m.IntegrationsPage,
                  })),
              },
              ...(features.inAppNotifications
                ? [
                    {
                      path: 'notifications',
                      handle: crumb('Notifications'),
                      lazy: () =>
                        import('@/features/notifications/pages/NotificationsPage').then((m) => ({
                          Component: m.NotificationsPage,
                        })),
                    },
                  ]
                : []),
              {
                path: 'settings',
                handle: crumb('Settings'),
                lazy: () =>
                  import('@/features/settings/pages/SettingsPage').then((m) => ({
                    Component: m.SettingsPage,
                  })),
              },
              {
                path: 'admin',
                handle: crumb('Admin'),
                element: <RequireRole role="ADMIN" />,
                children: [
                  {
                    index: true,
                    lazy: () =>
                      import('@/features/admin/pages/AdminPage').then((m) => ({
                        Component: m.AdminPage,
                      })),
                  },
                ],
              },
              { path: '*', Component: NotFoundPage },
            ],
          },
        ],
      },
      { path: '*', Component: NotFoundPage },
    ],
  },
]);
