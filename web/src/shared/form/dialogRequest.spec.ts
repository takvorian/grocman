import { describe, expect, it, vi } from 'vitest';
import { useDialogRequest } from './dialogRequest';

function request(abortable: boolean) {
  const close = vi.fn();
  let finish: () => void = () => undefined;
  const signals: AbortSignal[] = [];
  const action = vi.fn((signal: AbortSignal) => new Promise<void>((resolve, reject) => {
    signals.push(signal);
    finish = resolve;
    signal.addEventListener('abort', () => reject(new Error('aborted')));
  }));
  return { ...useDialogRequest({ messageId: 'message', refused: () => false, close, abortable }), closed: close, action,
    signals, finish: () => finish() };
}

describe('the request of a dialog without form (W00.7, W25.4)', () => {
  it('M1-W0b (N8) W00.7: a second request while one runs is dropped; afterwards the next one runs', async () => {
    const { run, action, finish, busy } = request(false);
    const first = run(action);
    await run(action);
    expect(action).toHaveBeenCalledTimes(1);
    expect(busy.value).toBe(true);
    finish();
    await first;
    expect(busy.value).toBe(false);
    const next = run(action);
    expect(action).toHaveBeenCalledTimes(2);
    finish();
    await next;
  });

  it('M1-W0b (N6) W00.7: closing waits for the answer, and is refused until then', async () => {
    const { run, action, finish, close, closed, signals } = request(false);
    const running = run(action);
    close();
    expect(closed).not.toHaveBeenCalled();
    expect(signals[0]?.aborted).toBe(false);
    finish();
    await running;
    close();
    expect(closed).toHaveBeenCalledTimes(1);
  });

  it('M1-W0b (N6) W25.4: an abortable request ends with the dialog, without a failure; other failures are thrown on',
    async () => {
      const { run, action, close, closed, signals, busy } = request(true);
      const running = run(action);
      close();
      expect(closed).toHaveBeenCalledTimes(1);
      expect(signals[0]?.aborted).toBe(true);
      await expect(running).resolves.toBeUndefined();
      expect(busy.value).toBe(false);
      await expect(run(() => Promise.reject(new Error('broken')))).rejects.toThrow('broken');
    });
});
