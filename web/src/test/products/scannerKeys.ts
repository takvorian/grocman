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
  return { goOnLikePerson, likeScanner: () => every(SCANNER_GAP), likePerson: () => every(PERSON_GAP) };
}
