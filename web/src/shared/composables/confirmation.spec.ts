import { describe, expect, it } from 'vitest';
import { textKey } from '@/shared/i18n';
import { confirm, dismissQuestions, openConfirmation, resetConfirmation, type ConfirmationRequest } from './confirmation';

const QUESTION: ConfirmationRequest = {
  title: textKey('web.form.unsavedTitle'), message: textKey('web.form.unsavedMessage'),
  confirm: textKey('web.form.discard'), cancel: textKey('web.form.keepEditing'),
};

async function shown(): Promise<void> {
  for (let round = 0; round < 5 && openConfirmation().value === null; round += 1) {
    await Promise.resolve();
  }
}

describe('questions (W00.7)', () => {
  it('W00.7: questions wait for the open one; each gets its own answer', async () => {
    resetConfirmation();
    const first = confirm(QUESTION);
    const second = confirm({ ...QUESTION, destructive: true });
    await shown();
    expect(openConfirmation().value?.request.destructive).toBeUndefined();
    openConfirmation().value?.answer(true);
    expect(await first).toBe(true);
    await shown();
    expect(openConfirmation().value?.request.destructive).toBe(true);
    openConfirmation().value?.answer(false);
    expect(await second).toBe(false);
    expect(openConfirmation().value).toBeNull();
  });

  it('W00.7: an ended session answers the open question and the waiting ones "cancel" without showing them', async () => {
    resetConfirmation();
    const open = confirm(QUESTION);
    const waiting = confirm(QUESTION);
    await shown();
    dismissQuestions();
    expect(await open).toBe(false);
    expect(await waiting).toBe(false);
    expect(openConfirmation().value).toBeNull();
    const later = confirm(QUESTION); // asked after the session ended: shown normally
    await shown();
    expect(openConfirmation().value).not.toBeNull();
    openConfirmation().value?.answer(true);
    expect(await later).toBe(true);
  });

  it('W00.7: dismissing without an open question does nothing', () => {
    resetConfirmation();
    dismissQuestions();
    expect(openConfirmation().value).toBeNull();
  });
});
