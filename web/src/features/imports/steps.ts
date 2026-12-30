import { textKey, type TextKey } from '@/shared/i18n';

/** W26.1: the steps of an import, in their order. */
export const STEPS = ['connection', 'preview', 'import', 'log'] as const;
export type StepName = (typeof STEPS)[number];
export const headingIdOf = (step: StepName): string => `import-step-${step}`;

/** `waiting`: still to come. */
export type StepState = 'done' | 'current' | 'waiting';

export const STEP_TITLES: Readonly<Record<StepName, TextKey>> = {
  connection: textKey('web.import.step.connection'),
  preview: textKey('web.import.step.preview'),
  import: textKey('web.import.step.import'),
  log: textKey('web.import.step.log'),
};

export const STEP_STATES: Readonly<Record<StepState, TextKey>> = {
  done: textKey('web.import.step.done'),
  current: textKey('web.import.step.current'),
  waiting: textKey('web.import.step.waiting'),
};

/** What the page knows about the way of an import. */
export interface FlowFacts {
  /** Address and key are saved. */
  isConfigured: boolean;
  /** The check of what is saved failed; without a check nothing speaks against going on. */
  isRefused: boolean;
  hasScope: boolean;
  /** There is a preview and nothing it was asked with has changed since. */
  hasPreview: boolean;
  isRunning: boolean;
  /** The page shows the result of a run that has ended. */
  hasEnded: boolean;
}

/** W26.1: where the user is; exactly one step is the current one. */
export function stepStates(facts: FlowFacts): Readonly<Record<StepName, StepState>> {
  const connected = facts.isConfigured && !facts.isRefused && facts.hasScope ? 'done' : 'waiting';
  const log = facts.hasEnded ? 'done' : 'waiting';
  if (facts.isRunning) {
    return { connection: connected, preview: facts.hasPreview ? 'done' : 'waiting', import: 'current', log: 'waiting' };
  }
  if (facts.hasPreview) {
    return { connection: 'done', preview: 'done', import: 'current', log };
  }
  if (connected === 'waiting') {
    return { connection: 'current', preview: 'waiting', import: 'waiting', log };
  }
  return facts.hasEnded ? { connection: 'done', preview: 'waiting', import: 'waiting', log: 'current' }
    : { connection: 'done', preview: 'current', import: 'waiting', log };
}
