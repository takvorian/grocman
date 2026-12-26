import { describe, expect, it } from 'vitest';
import { installFakeCamera } from '@/test/scan/fakeCamera';
import { framesOf } from './frames';

describe('the pictures of a camera one after another (W04.4)', () => {
  it.each([['a browser that announces every picture', true], ['an older browser', false]])(
    'W04.4: an end while the camera stalls leaves nothing waiting: %s', async (_what, announcesFrames) => {
      const camera = installFakeCamera({ announcesFrames });
      const running = new AbortController();
      const next = framesOf(document.createElement('video'), running.signal);
      camera.stallsAfter(1);
      await next();
      let isOver = false;
      const waiting = next().then(() => {
        isOver = true;
      });
      await new Promise((resolve) => setTimeout(resolve, 200));
      expect(isOver).toBe(false);
      running.abort();
      await waiting; // else the test ends with its time limit
      expect(isOver).toBe(true);
    });
});
