/** The most time between two characters of a hand scanner; a person needs longer. */
const MAX_GAP_MS = 50;
/** Shorter than any code of a package: so few keys can be pressed at once by accident. */
const MIN_LENGTH = 6;
/** Keys that belong to the character after them. */
const MODIFIERS: readonly string[] = ['Shift', 'AltGraph', 'Control', 'Alt', 'CapsLock'];

export interface ScannerOptions<S> {
  /** The state before the first character, which is typed wherever the focus is. */
  before: () => S;
  /** `target`: where the characters arrived. */
  scanned: (code: string, before: S, target: EventTarget | null) => void;
}

/** What a key turned out to be: the Enter of a scan, a character of one, or neither. */
export type ScannerKey = 'scanned' | 'character' | undefined;

/**
 * W04.4, FM-P-4: tells a hand scanner from typing: it sends the characters faster than anyone types, then Enter. Give
 * it every `keydown`; at the Enter of a scan it calls `scanned` with the code and the state before the scan.
 */
export function scannerInput<S>({ before, scanned }: ScannerOptions<S>): (event: KeyboardEvent) => ScannerKey {
  let scan: { code: string; last: number; before: S; target: EventTarget | null } | undefined;

  const goesOn = (event: KeyboardEvent): boolean => scan !== undefined && event.target === scan.target
    && event.timeStamp - scan.last <= MAX_GAP_MS;

  return (event) => {
    if (MODIFIERS.includes(event.key)) {
      return undefined;
    }
    const running = !event.repeat && goesOn(event) ? scan : undefined;
    scan = undefined;
    if (event.key === 'Enter') {
      if (running === undefined || running.code.length < MIN_LENGTH) {
        return undefined;
      }
      scanned(running.code, running.before, running.target);
      return 'scanned';
    }
    const shortcut = (event.ctrlKey || event.altKey || event.metaKey) && !event.getModifierState('AltGraph');
    if (event.key.length !== 1 || event.repeat || shortcut) {
      return undefined;
    }
    scan = { code: (running?.code ?? '') + event.key, last: event.timeStamp, target: event.target,
      before: running?.before ?? before() };
    return running === undefined ? undefined : 'character';
  };
}
