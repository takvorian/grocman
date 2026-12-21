import { setFlagsFromString } from 'node:v8';
import { runInNewContext } from 'node:vm';
import { describe, expect, it } from 'vitest';
import { FakeServer } from './fakeServer';

/** A full garbage collection without `--expose-gc` (the flag set at run time exposes `gc` to a new context). */
function collectGarbage(): Promise<void> {
  setFlagsFromString('--expose-gc');
  const gc = runInNewContext('gc') as () => void;
  gc();
  return new Promise((resolve) => {
    setTimeout(() => {
      gc();
      resolve();
    }, 0);
  });
}

describe('fake server (test support)', () => {
  it('a recorded request reports the abort of the request the client sent, also after a garbage collection',
    async () => {
      const server = new FakeServer();
      const rounds = 20;
      for (let round = 0; round < rounds; round += 1) {
        const controller = new AbortController();
        await server.fetch(new Request('http://localhost/api/v1/unknown', { signal: controller.signal }));
        await collectGarbage();
        controller.abort();
        expect(server.requests.at(-1)?.signal.aborted).toBe(true);
      }
    });
});
