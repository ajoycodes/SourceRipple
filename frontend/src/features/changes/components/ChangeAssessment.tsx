import { Sparkles } from 'lucide-react';

import { Badge } from '@/components/ui/display/badge';
import type { components } from '@/lib/api/schema';

type Assessment = components['schemas']['ChangeAssessment'];

const LABELS = {
  BREAKING: { text: 'Breaking', variant: 'rose' },
  BEHAVIOUR_CHANGE: { text: 'Behaviour change', variant: 'amber' },
  COSMETIC: { text: 'Cosmetic', variant: 'zinc' },
} as const;

export function AssessmentBadge({ assessment }: { assessment?: Assessment }) {
  const label = assessment?.label ? LABELS[assessment.label] : undefined;
  if (!label) return null;

  return (
    <Badge variant={label.variant} title={'AI label: ' + (assessment?.summary ?? '')}>
      {label.text}
    </Badge>
  );
}

/** One line under a change in the list: the label and the model's summary. */
export function AssessmentLine({ assessment }: { assessment?: Assessment }) {
  if (!assessment?.label) return null;

  return (
    <p className="mt-2 flex items-start gap-2 text-xs text-muted-foreground">
      <AssessmentBadge assessment={assessment} />
      <span className="pt-0.5">{assessment.summary}</span>
    </p>
  );
}

/** The model's reading of a change, shown above the diff with a reminder that the diff is the record. */
export function AssessmentCard({ assessment }: { assessment?: Assessment }) {
  if (!assessment?.label) return null;

  return (
    <section aria-label="AI summary" className="rounded-xl border bg-card p-4">
      <div className="flex flex-wrap items-center gap-2">
        <Sparkles aria-hidden="true" className="size-4 text-primary" />
        <h2 className="text-sm font-semibold">AI summary</h2>
        <AssessmentBadge assessment={assessment} />
      </div>
      <p className="mt-2 text-sm">{assessment.summary}</p>
      <p className="mt-2 text-xs text-muted-foreground">
        Written by {assessment.model ?? 'a language model'} from the changed text. Check the diff
        before you act on it.
      </p>
    </section>
  );
}
