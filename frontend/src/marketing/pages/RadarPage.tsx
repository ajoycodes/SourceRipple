import { useQuery } from '@tanstack/react-query';
import { ExternalLink } from 'lucide-react';

import { RelativeTime } from '@/components/shared/data/RelativeTime';
import { AssessmentBadge } from '@/features/changes/components/ChangeAssessment';
import { api } from '@/lib/api/client';
import { ApiError } from '@/lib/api/api-error';
import type { components } from '@/lib/api/schema';
import { PageMeta } from '@/marketing/components/PageMeta';

type Radar = components['schemas']['RadarResponse'];

const LABELS = [
  { key: 'BREAKING', text: 'Breaking', hint: 'Code written for the old docs would fail.' },
  {
    key: 'BEHAVIOUR_CHANGE',
    text: 'Behaviour change',
    hint: 'Code keeps working but acts differently.',
  },
  { key: 'COSMETIC', text: 'Cosmetic', hint: 'Wording or examples, the API did not change.' },
] as const;

const STATUS_TEXT: Record<string, string> = {
  ACTIVE: 'Checked',
  WAITING: 'First check pending',
  ERROR: 'Failing',
  UNSUPPORTED: 'Needs JavaScript',
  PAUSED: 'Paused',
  PAUSED_BY_ADMIN: 'Paused',
};

const radarQuery = {
  queryKey: ['public', 'radar'] as const,
  queryFn: async () => (await api.GET('/api/v1/public/radar')).data ?? null,
  retry: (count: number, error: Error) =>
    !(error instanceof ApiError && error.status === 404) && count < 2,
  staleTime: 60_000,
};

export function RadarPage() {
  const radar = useQuery(radarQuery);
  const notRunning = radar.error instanceof ApiError && radar.error.status === 404;

  return (
    <div className="m-wrap py-16 sm:py-20">
      <PageMeta
        title="Public radar · SourceRipple"
        description="SourceRipple watching real vendor API docs and changelogs, with every change it found."
        path="/radar"
      />

      {radar.isPending && <p className="text-muted-foreground">Loading the radar…</p>}
      {notRunning && (
        <Intro
          title="The public radar is not running here"
          text="This copy of SourceRipple does not watch the public vendor pages. The live site does."
        />
      )}
      {radar.isError && !notRunning && (
        <Intro title="The radar could not load" text="Try again in a minute." />
      )}
      {radar.data && <RadarReport radar={radar.data} />}
    </div>
  );
}

function Intro({ title, text }: { title: string; text: string }) {
  return (
    <header className="max-w-3xl">
      <h1 className="text-3xl font-semibold tracking-tight text-balance sm:text-4xl">{title}</h1>
      <p className="mt-4 text-base text-muted-foreground">{text}</p>
    </header>
  );
}

function RadarReport({ radar }: { radar: Radar }) {
  const changes = radar.changesDetected ?? 0;
  const pages = radar.pagesWatched ?? 0;
  const since = radar.since ? new Date(radar.since) : null;
  const hours = radar.intervalHours ?? 12;
  const labelled = radar.labelsEnabled ?? false;

  return (
    <>
      <header className="max-w-3xl">
        <h1 className="text-3xl font-semibold tracking-tight text-balance sm:text-4xl">
          {changes === 1 ? '1 real change' : `${changes.toLocaleString()} real changes`} detected
          across {pages} vendor docs pages
        </h1>
        <p className="mt-4 text-base text-muted-foreground">
          {since
            ? `SourceRipple has checked these API docs and changelogs every ${hours} hours since ${since.toLocaleDateString(undefined, { dateStyle: 'long' })}.`
            : `SourceRipple checks these API docs and changelogs every ${hours} hours.`}{' '}
          It honours robots.txt, waits between requests to the same site and keeps no page text
          here.
          {labelled
            ? ' Claude labels each change and writes the summary from the changed sections.'
            : ''}
        </p>
      </header>

      {labelled && (
        <section aria-label="Changes by label" className="mt-10 grid gap-3 sm:grid-cols-3">
          {LABELS.map((label) => (
            <div key={label.key} className="rounded-xl border bg-card p-4">
              <AssessmentBadge assessment={{ label: label.key }} />
              <p className="mt-3 text-3xl font-semibold tabular-nums">
                {(radar.labels?.[label.key] ?? 0).toLocaleString()}
              </p>
              <p className="mt-1 text-xs text-muted-foreground">{label.hint}</p>
            </div>
          ))}
        </section>
      )}

      <section aria-labelledby="radar-recent" className="mt-14">
        <h2 id="radar-recent" className="text-xl font-semibold">
          Latest changes
        </h2>
        {radar.recent?.length ? (
          <ol className="mt-4 divide-y rounded-xl border bg-card">
            {radar.recent.map((change) => (
              <li key={change.changeId} className="p-4">
                <div className="flex flex-wrap items-center gap-x-3 gap-y-1">
                  <a
                    href={change.url}
                    target="_blank"
                    rel="noreferrer noopener"
                    className="inline-flex items-center gap-1 font-medium hover:underline"
                  >
                    {change.pageName}
                    <ExternalLink aria-hidden="true" className="size-3.5 text-muted-foreground" />
                  </a>
                  <AssessmentBadge assessment={change} />
                  <span className="text-xs text-muted-foreground">
                    <RelativeTime at={change.occurredAt} />
                  </span>
                </div>
                <p className="mt-1.5 text-sm">
                  {change.summary ?? (
                    <span className="text-muted-foreground">
                      {change.sectionsChanged === 1
                        ? '1 section changed.'
                        : `${change.sectionsChanged} sections changed.`}
                      {labelled ? ' Not labelled yet.' : ''}
                    </span>
                  )}
                </p>
                {change.sectionTitles?.length ? (
                  <p className="mt-1.5 text-xs text-muted-foreground">
                    In {change.sectionTitles.join(', ')}
                    {(change.sectionsChanged ?? 0) > change.sectionTitles.length ? ' and more' : ''}
                  </p>
                ) : null}
              </li>
            ))}
          </ol>
        ) : (
          <p className="mt-4 text-sm text-muted-foreground">
            No changes yet. The first check of each page records it as it is, and later checks
            compare against that.
          </p>
        )}
      </section>

      <section aria-labelledby="radar-pages" className="mt-14">
        <h2 id="radar-pages" className="text-xl font-semibold">
          Pages on the radar
        </h2>
        <p className="mt-1 text-sm text-muted-foreground">
          {radar.pagesChecked ?? 0} of {pages} checked so far.
        </p>
        <div className="mt-4 overflow-x-auto rounded-xl border bg-card">
          <table className="w-full text-left text-sm">
            <thead className="border-b text-xs text-muted-foreground">
              <tr>
                <th scope="col" className="px-4 py-2.5 font-medium">
                  Page
                </th>
                <th scope="col" className="px-4 py-2.5 font-medium">
                  Status
                </th>
                <th scope="col" className="px-4 py-2.5 font-medium">
                  Last check
                </th>
                <th scope="col" className="px-4 py-2.5 text-right font-medium">
                  Changes
                </th>
              </tr>
            </thead>
            <tbody className="divide-y">
              {radar.pages?.map((page) => (
                <tr key={page.url}>
                  <td className="px-4 py-2.5">
                    <a
                      href={page.url}
                      target="_blank"
                      rel="noreferrer noopener"
                      className="hover:underline"
                    >
                      {page.name}
                    </a>
                  </td>
                  <td className="px-4 py-2.5 whitespace-nowrap text-muted-foreground">
                    {STATUS_TEXT[page.status ?? ''] ?? page.status}
                  </td>
                  <td className="px-4 py-2.5 whitespace-nowrap text-muted-foreground">
                    {page.lastCheckedAt ? <RelativeTime at={page.lastCheckedAt} /> : 'Not yet'}
                  </td>
                  <td className="px-4 py-2.5 text-right tabular-nums">{page.changes ?? 0}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </section>
    </>
  );
}
