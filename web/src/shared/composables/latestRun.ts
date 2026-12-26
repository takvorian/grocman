/**
 * Reading the same thing again before the previous reading has answered: only the latest counts, and whoever waits for
 * an earlier one waits for the latest. Without the second half an action would call itself done, and give the focus back
 * to a row, while the page still shows the state before it (Q-UX-1). `run` asks `isLatest()` after every wait. A failure
 * goes to the caller whose own run failed.
 */
export function latestRun(run: (isLatest: () => boolean) => Promise<void>): () => Promise<void> {
  let count = 0;
  let latest: Promise<void> | undefined;
  return async () => {
    count += 1;
    const number = count;
    let awaited = run(() => number === count);
    latest = awaited;
    await awaited;
    while (awaited !== latest) {
      awaited = latest;
      await awaited.catch(() => undefined);
    }
  };
}
