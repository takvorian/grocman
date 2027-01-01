import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { PROGRESS_REFRESH_MS, REGULAR_REFRESH_MS, startRegularRefresh } from './regularRefresh';

const show = (state: DocumentVisibilityState): void => {
  vi.spyOn(document, 'visibilityState', 'get').mockReturnValue(state);
  document.dispatchEvent(new Event('visibilitychange'));
};

beforeEach(() => vi.useFakeTimers());
afterEach(() => {
  vi.useRealTimers();
  vi.restoreAllMocks();
});

describe('reading again regularly (W00.5, W02)', () => {
  it('W00.5: all parts read at the same moment, with one timer, until they are removed', () => {
    const [first, second] = [vi.fn(), vi.fn()];
    const stopFirst = startRegularRefresh(first);
    vi.advanceTimersByTime(REGULAR_REFRESH_MS / 2);
    const stopSecond = startRegularRefresh(second);
    expect(vi.getTimerCount()).toBe(1);
    vi.advanceTimersByTime(REGULAR_REFRESH_MS / 2);
    expect([first, second].map(({ mock }) => mock.calls.length)).toEqual([1, 1]);
    stopFirst();
    vi.advanceTimersByTime(REGULAR_REFRESH_MS);
    expect([first, second].map(({ mock }) => mock.calls.length)).toEqual([1, 2]);
    stopSecond();
    expect(vi.getTimerCount()).toBe(0);
    show('visible');
    expect(second).toHaveBeenCalledTimes(2);
  });

  it('W00.5: a hidden tab has no timer, also when the reading starts there; seen again it reads at once', () => {
    show('hidden');
    const read = vi.fn();
    const stop = startRegularRefresh(read);
    expect(vi.getTimerCount()).toBe(0);
    show('visible');
    expect(read).toHaveBeenCalledTimes(1);
    expect(vi.getTimerCount()).toBe(1);
    show('hidden');
    expect(vi.getTimerCount()).toBe(0);
    stop();
  });

  it('W26.4: what is under way is read at an interval of its own, beside the others', () => {
    const [progress, page] = [vi.fn(), vi.fn()];
    const stopProgress = startRegularRefresh(progress, PROGRESS_REFRESH_MS);
    const stopPage = startRegularRefresh(page);
    vi.advanceTimersByTime(3 * PROGRESS_REFRESH_MS);
    expect([progress, page].map(({ mock }) => mock.calls.length)).toEqual([3, 0]);
    show('hidden');
    vi.advanceTimersByTime(REGULAR_REFRESH_MS);
    expect([progress, page].map(({ mock }) => mock.calls.length)).toEqual([3, 0]);
    show('visible');
    stopProgress();
    vi.advanceTimersByTime(PROGRESS_REFRESH_MS);
    expect([progress, page].map(({ mock }) => mock.calls.length)).toEqual([4, 1]);
    stopPage();
    expect(vi.getTimerCount()).toBe(0);
  });
});
