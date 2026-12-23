import { describe, expect, it, vi } from 'vitest';
import { latestRun } from './latestRun';

interface Held {
  isLatest: () => boolean;
  resolve: () => void;
  reject: (error: Error) => void;
}

function heldRuns() {
  const runs: Held[] = [];
  const start = latestRun((isLatest) => new Promise<void>((resolve, reject) => {
    runs.push({ isLatest, resolve, reject });
  }));
  return { runs, start };
}

const turn = () => new Promise<void>((resolve) => {
  setTimeout(resolve, 0);
});

describe('overlapping readings (W00.6, Q-UX-1)', () => {
  it('Q-UX-1: an overtaken run is not the latest any more and is done only when the latest is', async () => {
    const { runs, start } = heldRuns();
    const done = vi.fn();
    const first = start().then(done);
    const second = start();
    expect(runs.map((run) => run.isLatest())).toEqual([false, true]);
    runs[0]?.resolve();
    await turn();
    expect(done).not.toHaveBeenCalled();
    runs[1]?.resolve();
    await Promise.all([first, second]);
    expect(done).toHaveBeenCalledTimes(1);
  });

  it('W00.7: a failure is reported once, to the caller whose run failed', async () => {
    const { runs, start } = heldRuns();
    const first = start();
    const second = start();
    runs[0]?.resolve();
    runs[1]?.reject(new Error('down'));
    await expect(second).rejects.toThrow('down');
    await expect(first).resolves.toBeUndefined();
  });
});
