import type { ImportCountsResponse, ImportRunResponse } from '@/api';
import { enumKey, textKey, type TextKey, type Translate } from '@/shared/i18n';
import type { BadgeTone } from '@/shared/ui';

type RunStatus = ImportRunResponse['status'];
type EndedStatus = Exclude<RunStatus, 'RUNNING'>;

/** W26.4: how a run ended and what the user can do now. */
export const RESULT_TEXTS: Readonly<Record<EndedStatus, TextKey>> = {
  COMPLETED: textKey('web.import.result.completed'),
  COMPLETED_WITH_WARNINGS: textKey('web.import.result.completedWithWarnings'),
  FAILED: textKey('web.import.result.failed'),
  INTERRUPTED: textKey('web.import.result.interrupted'),
};

export const RUN_TONES: Readonly<Record<RunStatus, BadgeTone>> = {
  RUNNING: 'accent', COMPLETED: 'neutral', COMPLETED_WITH_WARNINGS: 'neutral', FAILED: 'warning', INTERRUPTED: 'warning',
};
export const STAGE_TONES: Readonly<Record<ImportRunResponse['stages'][number]['status'], BadgeTone>> = {
  PENDING: 'muted', RUNNING: 'accent', COMPLETED: 'neutral', FAILED: 'warning', NOT_RUN: 'muted', INTERRUPTED: 'warning',
};

/** Several scopes in one line. */
export const scopeText = (scope: ImportRunResponse['scope'], t: Translate): string =>
  scope.map((value) => t(enumKey('ImportScope', value))).join(', ');

export type Counters = Omit<ImportCountsResponse, 'entity'>;

/** All kinds of records together. */
export function sumOf(counts: readonly ImportCountsResponse[]): Counters {
  const sum: Counters = { read: 0, created: 0, updated: 0, unchanged: 0, skipped: 0, failed: 0 };
  for (const count of counts) {
    for (const counter of Object.keys(sum) as (keyof Counters)[]) {
      sum[counter] += count[counter];
    }
  }
  return sum;
}

/**
 * Whether an import that has ended may have saved something, so that a preview from before may no longer be true (FM-IMP-5). A
 * stage that did not run has saved nothing. Nor has a failed one that counts no record as created or changed; one that saves
 * record by record keeps those counts when it fails. Of a stage that was interrupted the counts can be older than what it has
 * saved, so nobody knows.
 */
export const mayHaveSaved = ({ stages }: Pick<ImportRunResponse, 'stages'>): boolean => stages.some(({ status, counts }) => {
  const { created, updated } = sumOf(counts);
  return status !== 'NOT_RUN' && status !== 'PENDING' && (status !== 'FAILED' || created + updated > 0);
});

/** How many of the records read have been decided about. */
export const decided = ({ created, updated, unchanged, skipped, failed }: Counters): number =>
  created + updated + unchanged + skipped + failed;
