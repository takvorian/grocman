import { describe, expect, it } from 'vitest';
import { ApiError } from '@/api';
import { withSetup } from '@/test/app';
import { useReading } from './useReading';

const REFUSED = new ApiError(503, 'INTERNAL_ERROR', 'No.');

/** A reading whose answers the test gives, in the order of the requests. */
function controlled() {
  const requests: { answer: (value: string) => void; fail: (error: unknown) => void }[] = [];
  const reading = withSetup(() => useReading(() => new Promise<string>((answer, fail) => {
    requests.push({ answer, fail });
  })));
  const state = () => [reading.value.value, reading.failed.value, reading.outdated.value];
  return { requests, reading, state };
}

async function shown() {
  const all = controlled();
  const first = all.reading.load();
  all.requests[0]?.answer('old');
  await first;
  return all;
}

describe('one thing that is read again (W00.7, W02)', () => {
  it('W00.7: a failure takes what was shown away', async () => {
    const { requests, reading, state } = await shown();
    const again = reading.load();
    expect(state()).toEqual(['old', false, false]);
    requests[1]?.fail(REFUSED);
    await again;
    expect(state()).toEqual([undefined, true, false]);
  });

  it('W02.1: in the background it leaves it, marked as outdated until it is read again', async () => {
    const { requests, reading, state } = await shown();
    const again = reading.load({ background: true });
    requests[1]?.fail(REFUSED);
    await again;
    expect(state()).toEqual(['old', false, true]);
    const third = reading.load({ background: true });
    requests[2]?.answer('new');
    await third;
    expect(state()).toEqual(['new', false, false]);
  });

  it('W02.1: a failure the user waits for says so also after one in the background', async () => {
    const { requests, reading, state } = await shown();
    const again = reading.load({ background: true });
    requests[1]?.fail(REFUSED);
    await again;
    const asked = reading.load();
    requests[2]?.fail(REFUSED);
    await asked;
    expect(state()).toEqual([undefined, true, false]);
  });

  it('W02.1: without anything to show, a failure in the background is a failure', async () => {
    const { requests, reading, state } = controlled();
    const first = reading.load({ background: true });
    requests[0]?.fail(REFUSED);
    await first;
    expect(state()).toEqual([undefined, true, false]);
  });

  it('W02.1: one in the background that takes the place of one the user waits for fails like that', async () => {
    const { requests, reading, state } = await shown();
    void reading.load();
    const background = reading.load({ background: true });
    requests[2]?.fail(REFUSED);
    await background;
    expect(state()).toEqual([undefined, true, false]);
  });
});
