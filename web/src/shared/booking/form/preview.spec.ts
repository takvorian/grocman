import { flushPromises } from '@vue/test-utils';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { ref } from 'vue';
import { ApiError, ErrorCode } from '@/api';
import { setUpApp, withSetup } from '@/test/app';
import { stockChanged } from '../stockRevision';
import { PREVIEW_DELAY_MS, useBookingPreview } from './preview';

beforeEach(() => {
  setUpApp();
  vi.useFakeTimers();
});
afterEach(() => vi.useRealTimers());

function previewing(read: (signal: AbortSignal) => Promise<string>) {
  const subject = ref<string | undefined>('milk');
  const input = ref('1');
  return { subject, input, preview: withSetup(() => useBookingPreview({ subject: () => subject.value, input: () => input.value, read })) };
}

describe('the preview of a booking (W19, D58)', () => {
  it('W19: asks at once, then when the input has rested, and when the stock has changed', async () => {
    const read = vi.fn().mockImplementation(() => Promise.resolve(`answer ${read.mock.calls.length}`));
    const { input, preview } = previewing(read);
    await flushPromises();
    expect(preview.value.value).toBe('answer 1');
    input.value = '12';
    await flushPromises();
    await vi.advanceTimersByTimeAsync(PREVIEW_DELAY_MS - 1);
    input.value = '123';
    await flushPromises();
    await vi.advanceTimersByTimeAsync(PREVIEW_DELAY_MS - 1);
    expect(read).toHaveBeenCalledTimes(1);
    expect(preview.value.value).toBe('answer 1');
    await vi.advanceTimersByTimeAsync(1);
    expect(preview.value.value).toBe('answer 2');
    stockChanged();
    await flushPromises();
    expect(preview.value.value).toBe('answer 3');
  });

  it('W19: only the latest question counts, and nothing said of one product is shown for another', async () => {
    const answers: ((value: string) => void)[] = [];
    const { subject, preview } = previewing(() => new Promise((resolve) => { answers.push(resolve); }));
    subject.value = 'flour';
    await flushPromises();
    answers[1]?.('flour');
    answers[0]?.('milk');
    await flushPromises();
    expect(preview.value.value).toBe('flour');
    subject.value = 'cheese';
    expect(preview.value.value).toBeUndefined();
    subject.value = undefined;
    await flushPromises();
    expect(preview.loading.value).toBe(false);
  });

  it('W19: an input that was not asked about yet is pending; a refusal of the one before is not said of it', async () => {
    const answers: { resolve: (value: string) => void; reject: (error: unknown) => void }[] = [];
    const { subject, input, preview } = previewing(() => new Promise((resolve, reject) => { answers.push({ resolve, reject }); }));
    expect([preview.pending.value, preview.outdated.value]).toEqual([true, false]);
    answers[0]?.reject(new ApiError(422, 'RULE', 'Not this.'));
    await flushPromises();
    expect([preview.pending.value, preview.refusal.value.length]).toEqual([false, 1]);
    input.value = '12';
    expect([preview.pending.value, preview.outdated.value, preview.refusal.value]).toEqual([true, false, []]);
    await flushPromises();
    await vi.advanceTimersByTimeAsync(PREVIEW_DELAY_MS);
    expect(preview.refusal.value).toEqual([]);
    answers[1]?.resolve('taken');
    await flushPromises();
    expect([preview.pending.value, preview.value.value]).toEqual([false, 'taken']);
    input.value = '1';
    expect([preview.pending.value, preview.outdated.value]).toEqual([true, true]);
    subject.value = undefined;
    expect(preview.pending.value).toBe(false);
  });

  it('FM-U-5: a refusal says why; no answer is a failure that can be tried again', async () => {
    const read = vi.fn<() => Promise<string>>()
      .mockRejectedValueOnce(new ApiError(400, 'VALIDATION_FAILED', 'Invalid.', [{ field: 'lines[0].unit', code: 'X', message: 'No conversion.' }]))
      .mockRejectedValueOnce(new ApiError(422, 'STOCK_ENTRY_CLOSED', 'Used up.')).mockRejectedValueOnce(new ApiError(0, 'NETWORK', ''))
      .mockResolvedValue('there');
    const { preview } = previewing(read);
    await flushPromises();
    expect(preview.refusal.value).toEqual([{ text: 'No conversion.', language: 'en' }]);
    await preview.load();
    expect(preview.refusal.value).toEqual([{ text: 'Used up.', language: 'en' }]);
    await preview.load();
    expect([preview.failed.value, preview.refusal.value]).toEqual([true, []]);
    await preview.load();
    expect([preview.failed.value, preview.value.value]).toEqual([false, 'there']);
  });

  it('W19.5: a booking gets the answer that is there, asks at once for a newer input, and hears what is refused', async () => {
    const read = vi.fn().mockImplementation(() => Promise.resolve(`answer ${read.mock.calls.length}`));
    const { input, preview } = previewing(read);
    await flushPromises();
    expect(await preview.answer()).toEqual({ state: 'answered', value: 'answer 1' });
    expect(read).toHaveBeenCalledTimes(1);
    input.value = '12';
    expect(await preview.answer()).toEqual({ state: 'answered', value: 'answer 2' }); // the input has not rested yet
    expect(preview.value.value).toBe('answer 2');
    const refusal = new ApiError(400, 'VALIDATION_FAILED', 'No.', []);
    read.mockRejectedValue(refusal);
    input.value = '13';
    await expect(preview.answer()).rejects.toBe(refusal);
    read.mockRejectedValue(new ApiError(503, 'UNAVAILABLE', ''));
    expect(await preview.answer()).toEqual({ state: 'failed' });
    const ended = new ApiError(401, ErrorCode.UNAUTHENTICATED, '');
    read.mockRejectedValue(ended);
    await expect(preview.answer()).rejects.toBe(ended);
  });

  it('W19.5: a booking waits for a question about the same input that is on its way, and for the newer one if the stock changes', async () => {
    const answers: ((value: string) => void)[] = [];
    const { subject, preview } = previewing(() => new Promise((resolve) => { answers.push(resolve); }));
    const answer = preview.answer();
    const heard = vi.fn();
    void answer.then(heard);
    expect(answers).toHaveLength(1);
    stockChanged();
    await flushPromises();
    answers[0]?.('before');
    await flushPromises();
    expect(heard).not.toHaveBeenCalled(); // the newer question has no answer yet
    answers[1]?.('now');
    expect(await answer).toEqual({ state: 'answered', value: 'now' });
    subject.value = undefined;
    expect(await preview.answer()).toEqual({ state: 'none' });
  });

  it('W19.5: what is refused of several lines alike is said once', async () => {
    const violation = (index: number) => ({ field: `lines[${index}].purchasedOn`, code: 'DATE_IN_FUTURE', message: 'Not in the future.' });
    const { preview } = previewing(() => Promise.reject(new ApiError(400, 'VALIDATION_FAILED', 'No.', [violation(0), violation(1)])));
    await flushPromises();
    expect(preview.refusal.value).toEqual([{ text: 'Not in the future.', language: 'en' }]);
  });
});
