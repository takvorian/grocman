import { afterEach, vi } from 'vitest';

/** Test support only: how fast the keys of `user.keyboard` follow each other, a hand scanner or a person. */
const PAUSE = 1000;
const SCANNER_GAP = 1;
const PERSON_GAP = 200;

/** Call it once in a test file; between two speeds some time passes. */
export function simulateKeys() {
  let gap = PERSON_GAP;
  let time = 0;
  afterEach(() => {
    vi.restoreAllMocks();
    gap = PERSON_GAP;
    time = 0;
  });
  function every(milliseconds: number): void {
    gap = milliseconds;
    time = Math.max(time, new Event('now').timeStamp) + PAUSE; // after the keys pressed before
    vi.spyOn(Event.prototype, 'timeStamp', 'get').mockImplementation(() => (time += gap));
  }
  /** The same without a pause before: a person goes on right after the keys before. */
  function goOnLikePerson(): void {
    gap = PERSON_GAP;
    vi.spyOn(Event.prototype, 'timeStamp', 'get').mockImplementation(() => (time += gap));
  }
  /**
   * Keys with exactly these gaps, `[key, milliseconds since the one before]`, whoever listens; the first comes after a pause.
   * `pressed`: what each waits for, where the clock of the test is faked.
   */
  async function withGaps(user: { keyboard: (text: string) => Promise<void> }, keys: readonly (readonly [key: string, gap: number])[],
    pressed: () => Promise<void> = () => Promise.resolve()): Promise<void> {
    time = Math.max(time, new Event('now').timeStamp) + PAUSE;
    vi.spyOn(Event.prototype, 'timeStamp', 'get').mockImplementation(() => time);
    for (const [key, milliseconds] of keys) {
      time += milliseconds;
      await user.keyboard(key);
      await pressed();
    }
    goOnLikePerson();
  }
  return { goOnLikePerson, withGaps, likeScanner: () => every(SCANNER_GAP), likePerson: () => every(PERSON_GAP) };
}
