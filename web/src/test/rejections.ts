import process from 'node:process';
import { onTestFinished } from 'vitest';

/**
 * Test support only: a browser tells the window about a promise nobody awaited (a failed action of a row menu), which
 * the global error handler listens to; jsdom does not, and vitest fails the run instead. For the rest of the test the
 * window is told; what nobody handles there still fails the run.
 */
export function reportRejectionsToWindow(): void {
  const runner = process.listeners('unhandledRejection');
  const tellWindow = (reason: unknown, promise: Promise<unknown>) => {
    const event = Object.assign(new Event('unhandledrejection', { cancelable: true }), { reason, promise });
    if (window.dispatchEvent(event)) {
      runner.forEach((listener) => listener(reason, promise));
    }
  };
  runner.forEach((listener) => process.off('unhandledRejection', listener));
  process.on('unhandledRejection', tellWindow);
  onTestFinished(() => {
    process.off('unhandledRejection', tellWindow);
    runner.forEach((listener) => process.on('unhandledRejection', listener));
  });
}
