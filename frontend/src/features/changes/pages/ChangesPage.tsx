import { useQueries } from '@tanstack/react-query';
import { ChevronLeft, ChevronRight } from 'lucide-react';
import { useState } from 'react';
import { Link } from 'react-router';

import { DataState } from '@/components/shared/data/DataState';
import { RelativeTime } from '@/components/shared/data/RelativeTime';
import { StatusBadge } from '@/components/shared/data/StatusBadge';
import { Button } from '@/components/ui/form/button';
import { Input } from '@/components/ui/form/input';
import { projectWatches } from '@/features/projects/api';
import { useProjectScope } from '@/features/projects/useProjectScope';
import type { components } from '@/lib/api/schema';

import { changeDetail, projectChanges } from '../api';
import { AssessmentLine } from '../components/ChangeAssessment';

const pageSize = 20;
const selectClass = 'rounded-md border border-input bg-card px-2 py-1.5 text-sm';
const reviewStatuses = ['NEW', 'INVESTIGATING', 'RESOLVED', 'DISMISSED'] as const;

export function ChangesPage() {
  const { projectId, projects, activeProjects } = useProjectScope();
  const projectIds = projectId ? [projectId] : activeProjects.flatMap((item) => item.id ?? []);

  return (
    <section className="mx-auto w-full max-w-[1440px] space-y-4 px-4 py-5 lg:px-8 lg:py-6">
      <h1 className="text-[22px] font-semibold">Changes</h1>
      {projects.isLoading ? (
        <DataState kind="loading" />
      ) : projects.isError ? (
        <DataState
          kind="error"
          title="Could not load projects"
          detail={projects.error.message}
          onRetry={() => void projects.refetch()}
        />
      ) : projectIds.length ? (
        <ChangesTable key={projectIds.join(',')} projectIds={projectIds} />
      ) : (
        <DataState
          kind="empty"
          title="No changes yet"
          detail="Add a watch to start detecting changes."
        />
      )}
    </section>
  );
}

function ChangesTable({ projectIds }: { projectIds: string[] }) {
  const [page, setPage] = useState(0);
  const [search, setSearch] = useState('');
  const [source, setSource] = useState('');
  const [hasImpacts, setHasImpacts] = useState('');
  const [type, setType] = useState('');
  const [recent, setRecent] = useState('30');
  const [loadedOn] = useState(Date.now);
  const results = useQueries({ queries: projectIds.map(projectChanges) });
  const watchResults = useQueries({ queries: projectIds.map(projectWatches) });
  const watchNames = new Map(
    watchResults.flatMap((result) =>
      (result.data ?? []).flatMap((watch) =>
        watch.sourceId && watch.name ? [[watch.sourceId, watch.name] as const] : [],
      ),
    ),
  );
  const failed = results.filter((result) => result.isError);
  const projectsByChange = new Map<string, string>();
  const items = results
    .flatMap((result, index) =>
      (result.data ?? []).filter((change) => {
        const id = change.changeId;
        const projectId = projectIds[index];
        if (!id || !projectId || projectsByChange.has(id)) return false;
        projectsByChange.set(id, projectId);
        return true;
      }),
    )
    .sort((a, b) => (Date.parse(b.occurredAt ?? '') || 0) - (Date.parse(a.occurredAt ?? '') || 0));
  const sources = new Map(
    items.flatMap((item) =>
      item.canonicalUrl
        ? [[item.canonicalUrl, watchNames.get(item.sourceId ?? '') ?? item.canonicalUrl] as const]
        : [],
    ),
  );
  const cutoff = recent ? loadedOn - Number(recent) * 86_400_000 : 0;
  const term = search.trim().toLowerCase();
  const candidates = items.filter(
    (change) =>
      (!source || change.canonicalUrl === source) &&
      (!recent || (change.occurredAt && Date.parse(change.occurredAt) >= cutoff)),
  );
  const needsEvidence = Boolean(term || type || hasImpacts);
  const visible = needsEvidence
    ? candidates
    : candidates.slice(page * pageSize, (page + 1) * pageSize);
  const details = useQueries({ queries: visible.map((item) => changeDetail(item.changeId ?? '')) });
  const matched = visible.flatMap((change, index) => {
    const detail = details[index];
    const sections = detail?.data?.sections ?? [];
    const impactCount = detail?.data?.affectedDependencies?.length;
    if (type && !sections.some((section) => section.type === type)) return [];
    if (hasImpacts && (impactCount === undefined || impactCount > 0 !== (hasImpacts === 'yes')))
      return [];
    if (
      term &&
      ![
        change.canonicalUrl,
        watchNames.get(change.sourceId ?? ''),
        ...sections.flatMap((section) => [section.key, section.title]),
      ].some((value) => value?.toLowerCase().includes(term))
    )
      return [];
    return [
      {
        change,
        section: sections.find((section) => section.type === type) ?? sections[0],
        impacts: detail?.data?.affectedDependencies ?? [],
        sectionCount: sections.length,
        detail,
      },
    ];
  });
  const rows = needsEvidence ? matched.slice(page * pageSize, (page + 1) * pageSize) : matched;
  const count = needsEvidence ? matched.length : candidates.length;
  const failedEvidence = needsEvidence && details.some((result) => result.isError);

  function update(set: (value: string) => void, value: string) {
    set(value);
    setPage(0);
  }

  return (
    <>
      <div className="flex flex-wrap items-center gap-2">
        <Input
          className="w-full sm:w-64"
          aria-label="Search changes"
          placeholder="Search by source or section"
          value={search}
          onChange={(event) => update(setSearch, event.target.value)}
        />
        <select
          className={selectClass}
          aria-label="Source"
          value={source}
          onChange={(event) => update(setSource, event.target.value)}
        >
          <option value="">Source</option>
          {[...sources].map(([url, label]) => (
            <option key={url} value={url}>
              {label}
            </option>
          ))}
        </select>
        <select
          className={selectClass}
          aria-label="Detected"
          value={recent}
          onChange={(event) => update(setRecent, event.target.value)}
        >
          <option value="">Any date</option>
          <option value="30">Last 30 days</option>
          <option value="7">Last 7 days</option>
        </select>
        <select
          className={selectClass}
          aria-label="Change type"
          value={type}
          onChange={(event) => update(setType, event.target.value)}
        >
          <option value="">Change type</option>
          <option value="ADDED">Added</option>
          <option value="MODIFIED">Modified</option>
          <option value="REMOVED">Removed</option>
        </select>
        <select
          className={selectClass}
          aria-label="Has impacts"
          value={hasImpacts}
          onChange={(event) => update(setHasImpacts, event.target.value)}
        >
          <option value="">Has impacts</option>
          <option value="yes">Yes</option>
          <option value="no">No</option>
        </select>
        <span className="ml-auto text-xs text-muted-foreground">
          {count} changes ·{' '}
          {
            new Set(
              (needsEvidence ? matched.map(({ change }) => change) : candidates).map(
                (change) => change.sourceId,
              ),
            ).size
          }{' '}
          sources
        </span>
      </div>
      {failedEvidence && (
        <DataState
          kind="error"
          title="Some evidence could not load"
          detail="Filtered results may be incomplete."
          onRetry={() =>
            details.filter((result) => result.isError).forEach((result) => void result.refetch())
          }
        />
      )}
      {failed.length > 0 && (
        <DataState
          kind="error"
          title="Could not load changes for every project"
          detail="Some changes may be missing."
          onRetry={() => failed.forEach((result) => void result.refetch())}
        />
      )}
      {results.some((result) => result.isLoading) ||
      (needsEvidence && details.some((result) => result.isLoading)) ? (
        <DataState kind="loading" />
      ) : !rows.length ? (
        <DataState
          kind="empty"
          title="No changes found"
          detail="Try a different search or filter."
        />
      ) : (
        <div className="relative overflow-x-auto rounded-xl border bg-card">
          <table className="w-full min-w-[46rem] text-left text-sm">
            <thead className="border-b font-mono text-[11px] text-muted-foreground uppercase">
              <tr>
                {[
                  'Source',
                  'Change and evidence',
                  'Impacts',
                  'Versions',
                  'Detected',
                  'Actions',
                ].map((label) => (
                  <th key={label} scope="col" className="h-9 px-4 font-medium">
                    {label === 'Actions' ? <span className="sr-only">{label}</span> : label}
                  </th>
                ))}
              </tr>
            </thead>
            <tbody className="divide-y">
              {rows.map(({ change, section, sectionCount, impacts, detail }) => (
                <tr key={change.changeId}>
                  <td className="max-w-56 px-4 py-3 break-all">
                    <p className="font-medium">
                      {watchNames.get(change.sourceId ?? '') ?? change.canonicalUrl ?? '—'}
                    </p>
                    {change.changeId && (
                      <p
                        className="font-mono text-xs text-muted-foreground"
                        title={change.changeId}
                      >
                        {change.changeId.slice(0, 8)}
                      </p>
                    )}
                  </td>
                  <td className="px-4 py-3">
                    <div className="flex flex-wrap items-center gap-2">
                      {section?.type && <StatusBadge status={section.type} />}
                      <span className="font-mono text-xs">
                        {section?.key ??
                          section?.title ??
                          (change.sectionsChanged ?? 0) + ' sections changed'}
                      </span>
                      {section?.matchState === 'UNCERTAIN' && <StatusBadge status="UNCERTAIN" />}
                      {sectionCount > 1 && (
                        <span className="font-mono text-xs text-muted-foreground">
                          +{sectionCount - 1}
                        </span>
                      )}
                    </div>
                    {section && <ChangeExcerpt section={section} />}
                    <AssessmentLine assessment={change.assessment} />
                    {detail?.isError && (
                      <button className="text-xs text-rose" onClick={() => void detail.refetch()}>
                        Retry evidence
                      </button>
                    )}
                  </td>
                  <td className="px-4 py-3">
                    <div className="flex flex-wrap gap-1">
                      {reviewStatuses.map((status) => {
                        const total = impacts.filter(
                          (impact) => impact.reviewStatus === status,
                        ).length;
                        return total ? (
                          <StatusBadge key={status} status={status} count={total} />
                        ) : null;
                      })}
                      {!impacts.length && (
                        <span className="font-mono text-muted-foreground">—</span>
                      )}
                    </div>
                  </td>
                  <td
                    className="px-4 py-3 font-mono text-xs whitespace-nowrap"
                    title={(change.fromVersionId ?? '—') + ' → ' + (change.toVersionId ?? '—')}
                  >
                    {change.fromVersionId?.slice(0, 8) ?? '—'} →{' '}
                    {change.toVersionId?.slice(0, 8) ?? '—'}
                  </td>
                  <td className="px-4 py-3 whitespace-nowrap">
                    <RelativeTime at={change.occurredAt} />
                  </td>
                  <td className="px-4 py-3">
                    {change.changeId && (
                      <Link
                        className="inline-flex items-center"
                        to={
                          '/app/changes/' +
                          change.changeId +
                          '?project=' +
                          projectsByChange.get(change.changeId)
                        }
                        aria-label="View change"
                      >
                        <ChevronRight className="size-4" />
                      </Link>
                    )}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
          <div className="flex items-center justify-end gap-2 border-t px-4 py-2">
            <span className="font-mono text-xs text-muted-foreground">
              {page * pageSize + 1}–{Math.min((page + 1) * pageSize, count)} of {count}
            </span>
            <Button
              variant="secondary"
              size="icon"
              className="size-8"
              aria-label="Previous page"
              disabled={page === 0}
              onClick={() => setPage(page - 1)}
            >
              <ChevronLeft />
            </Button>
            <Button
              variant="secondary"
              size="icon"
              className="size-8"
              aria-label="Next page"
              disabled={(page + 1) * pageSize >= count}
              onClick={() => setPage(page + 1)}
            >
              <ChevronRight />
            </Button>
          </div>
        </div>
      )}
    </>
  );
}

function ChangeExcerpt({ section }: { section: components['schemas']['Evidence'] }) {
  const removed = section.diffOps?.find((operation) => operation.op === 'DELETE')?.text?.trim();
  const added = section.diffOps?.find((operation) => operation.op === 'INSERT')?.text?.trim();
  if (!removed && !added) return null;

  return (
    <p className="mt-1 max-w-96 truncate font-mono text-xs text-muted-foreground">
      {removed && <del className="text-rose">{removed}</del>}
      {removed && added && ' → '}
      {added && <ins className="text-emerald no-underline">{added}</ins>}
    </p>
  );
}
