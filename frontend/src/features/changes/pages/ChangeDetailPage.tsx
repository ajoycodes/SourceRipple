import { useQuery } from '@tanstack/react-query';
import { ArrowLeft, ArrowRight, Radar } from 'lucide-react';
import { useState } from 'react';
import { Link, useParams, useSearchParams } from 'react-router';

import { CopyButton } from '@/components/shared/data/CopyButton';
import { DataState } from '@/components/shared/data/DataState';
import { RelativeTime } from '@/components/shared/data/RelativeTime';
import { StatusBadge } from '@/components/shared/data/StatusBadge';
import { Button } from '@/components/ui/form/button';
import { projectWatches } from '@/features/projects/api';
import { watchVersions } from '@/features/watches/api';
import { useMediaQuery } from '@/hooks/useMediaQuery';
import type { components } from '@/lib/api/schema';
import { usePreferencesStore } from '@/stores/preferences-store';

import { changeDetail } from '../api';
import { AssessmentCard } from '../components/ChangeAssessment';

type Evidence = components['schemas']['Evidence'];

export function ChangeDetailPage() {
  const { changeId = '' } = useParams();
  const [params] = useSearchParams();
  const activeProject = usePreferencesStore((state) => state.activeProjectId);
  const projectId = params.get('project') ?? activeProject ?? '';
  const [selected, setSelected] = useState<string>();
  const change = useQuery(changeDetail(changeId));
  const watches = useQuery(projectWatches(projectId));
  const summary = change.data?.change;
  const sections = change.data?.sections ?? [];
  const evidence = sections.find((section) => section.key === selected) ?? sections[0];
  const impacts = change.data?.affectedDependencies ?? [];
  const watch = watches.data?.find((item) => item.sourceId === summary?.sourceId);
  const versions = useQuery(watchVersions(watch?.watchId ?? ''));
  const previous = versions.data?.find((item) => item.versionId === summary?.fromVersionId);
  const current = versions.data?.find((item) => item.versionId === summary?.toVersionId);
  const sourceUrl = summary?.canonicalUrl;
  const scope = projectId ? '?project=' + projectId : '';
  const inbox = (id?: string) =>
    '/app/impacts?' +
    new URLSearchParams({
      change: changeId,
      ...(id ? { selected: id } : {}),
    }).toString();

  if (change.isLoading) return <DataState kind="loading" />;
  if (change.isError)
    return (
      <DataState
        kind="error"
        title="Could not load change"
        detail={change.error.message}
        onRetry={() => void change.refetch()}
      />
    );
  if (!summary)
    return (
      <DataState
        kind="empty"
        title="Change unavailable"
        detail="Return to Changes to select another change."
      />
    );

  return (
    <section className="mx-auto w-full max-w-[1440px] space-y-4 px-4 py-5 lg:px-8 lg:py-6">
      <Link
        className="inline-flex items-center gap-2 text-sm text-muted-foreground hover:text-foreground"
        to={'/app/changes' + scope}
      >
        <ArrowLeft className="size-4" />
        Changes
      </Link>
      <header className="flex flex-wrap items-start justify-between gap-3">
        <div className="min-w-0 space-y-1">
          <h1 className="text-[22px] font-semibold break-all">
            {watch?.name ?? current?.title ?? previous?.title ?? sourceUrl ?? 'Change'}
          </h1>
          <div className="flex flex-wrap items-center gap-2 text-sm text-muted-foreground">
            {sourceUrl && (
              <span className="flex items-center gap-1 font-mono text-xs break-all">
                {sourceUrl}
                <CopyButton value={sourceUrl} label="Copy source URL" />
              </span>
            )}
            <span
              className="font-mono text-xs"
              title={(summary.fromVersionId ?? '—') + ' → ' + (summary.toVersionId ?? '—')}
            >
              {summary.fromVersionId?.slice(0, 8) ?? '—'} →{' '}
              {summary.toVersionId?.slice(0, 8) ?? '—'}
            </span>
            <span>
              Detected <RelativeTime at={summary.occurredAt} absolute /> ·{' '}
              <RelativeTime at={summary.occurredAt} />
            </span>
          </div>
        </div>
        {watch?.watchId && (
          <Button asChild variant="secondary">
            <Link to={'/app/watches/' + watch.watchId}>
              <Radar />
              View source
            </Link>
          </Button>
        )}
      </header>
      <div className="grid min-w-0 gap-4 lg:grid-cols-[minmax(14rem,0.65fr)_minmax(0,1.6fr)]">
        <aside className="self-start overflow-hidden rounded-xl border bg-card">
          <div className="flex justify-between border-b p-4 text-sm font-semibold">
            <span>Sections</span>
            <span className="font-mono font-normal text-muted-foreground">
              {sections.length} changed
            </span>
          </div>
          {sections.map((section, index) => (
            <button
              key={section.key ?? index}
              type="button"
              aria-pressed={section === evidence}
              onClick={() => setSelected(section.key)}
              className="block w-full space-y-1 border-b p-3 text-left last:border-0 aria-pressed:bg-surface-2"
            >
              <span className="flex flex-wrap items-center gap-2">
                {section.type && <StatusBadge status={section.type} />}
                <span className="font-mono text-xs break-all">{section.key}</span>
              </span>
              {section.title && (
                <span className="text-xs text-muted-foreground">{section.title}</span>
              )}
            </button>
          ))}
        </aside>
        <div className="min-w-0 space-y-4">
          <AssessmentCard assessment={summary.assessment} />
          {evidence ? (
            <SectionDiff evidence={evidence} previous={previous} current={current} />
          ) : (
            <DataState
              kind="empty"
              title="No evidence available"
              detail="No section details were recorded for this change."
            />
          )}
          <div className="overflow-hidden rounded-xl border bg-card">
            <div className="flex flex-wrap items-center justify-between gap-2 border-b p-3">
              <h2 className="text-sm font-semibold">
                Affected dependencies{' '}
                <span className="ml-1 font-mono text-muted-foreground">{impacts.length}</span>
              </h2>
              <Button asChild variant="ghost" size="sm">
                <Link to={inbox()}>
                  Open in Inbox
                  <ArrowRight />
                </Link>
              </Button>
            </div>
            {impacts.map((impact) => (
              <div
                key={impact.impactId}
                className="flex flex-wrap items-center gap-3 border-b p-3 text-sm last:border-0"
              >
                {impact.reviewStatus && <StatusBadge status={impact.reviewStatus} />}
                <span className="font-medium">{impact.displayName ?? impact.externalId}</span>
                <span className="text-muted-foreground">{impact.projectName}</span>
                {impact.impactId && (
                  <Button asChild size="sm" variant="secondary" className="ml-auto">
                    <Link to={inbox(impact.impactId)}>Review</Link>
                  </Button>
                )}
              </div>
            ))}
            {!impacts.length && (
              <p className="p-4 text-sm text-muted-foreground">No affected dependencies.</p>
            )}
          </div>
        </div>
      </div>
    </section>
  );
}

function SectionDiff({
  evidence,
  previous,
  current,
}: {
  evidence: Evidence;
  previous?: components['schemas']['Version'];
  current?: components['schemas']['Version'];
}) {
  const preferredMode = usePreferencesStore((state) => state.diffViewMode);
  const setMode = usePreferencesStore((state) => state.setDiffViewMode);
  const canSplit = useMediaQuery('(min-width: 721px)');
  const mode = canSplit ? preferredMode : 'unified';
  const operations = evidence.diffOps ?? [];
  const chunks = (side: 'old' | 'new' | 'both') =>
    operations.map(({ op, text }, index) => {
      if (op === 'INSERT' && side !== 'old')
        return (
          <ins key={index} className="bg-emerald/15 text-emerald no-underline">
            {text}
          </ins>
        );
      if (op === 'DELETE' && side !== 'new')
        return (
          <del key={index} className="bg-rose/15 text-rose">
            {text}
          </del>
        );
      return op === 'EQUAL' ? text : null;
    });

  return (
    <div className="overflow-hidden rounded-xl border bg-card">
      <div className="flex flex-wrap items-center gap-2 border-b p-3">
        <span className="font-mono text-xs break-all">{evidence.key}</span>
        {evidence.type && <StatusBadge status={evidence.type} />}
        {evidence.matchState === 'UNCERTAIN' && <StatusBadge status="UNCERTAIN" />}
        {canSplit && (
          <div className="ml-auto flex gap-1" aria-label="Diff layout" role="group">
            {(['split', 'unified'] as const).map((layout) => (
              <Button
                key={layout}
                size="sm"
                variant={mode === layout ? 'secondary' : 'ghost'}
                aria-pressed={mode === layout}
                onClick={() => setMode(layout)}
              >
                {layout === 'split' ? 'Split' : 'Unified'}
              </Button>
            ))}
          </div>
        )}
      </div>
      {mode === 'split' ? (
        <div className="grid divide-y sm:grid-cols-2 sm:divide-x sm:divide-y-0">
          <div className="min-w-0">
            <p className="flex flex-wrap items-center gap-2 border-b px-3 py-2 text-xs text-muted-foreground">
              <span>− Before</span>
              {previous?.fetchedAt && <RelativeTime at={previous.fetchedAt} absolute />}
            </p>
            <pre className="p-3 font-mono text-xs break-words whitespace-pre-wrap">
              {operations.length ? chunks('old') : evidence.oldText}
            </pre>
          </div>
          <div className="min-w-0">
            <p className="flex flex-wrap items-center gap-2 border-b px-3 py-2 text-xs text-muted-foreground">
              <span>+ After</span>
              {current?.fetchedAt && <RelativeTime at={current.fetchedAt} absolute />}
            </p>
            <pre className="p-3 font-mono text-xs break-words whitespace-pre-wrap">
              {operations.length ? chunks('new') : evidence.newText}
            </pre>
          </div>
        </div>
      ) : (
        <pre className="p-3 font-mono text-xs break-words whitespace-pre-wrap">
          {operations.length
            ? chunks('both')
            : [evidence.oldText, evidence.newText].filter(Boolean).join('\n')}
        </pre>
      )}
    </div>
  );
}
