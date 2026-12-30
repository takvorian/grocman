/** The most time between two characters of a hand scanner; a person needs longer. */
const MAX_GAP_MS = 50;
/**
 * No key came for this long before a scan. A shorter pause is one inside a scan that stalled: what follows is the rest
 * of a code, never a code. Only right after the Enter of a whole scan nothing is left to come: there the next scan may
 * follow at once.
 */
const QUIET_BEFORE_MS = 500;
/** Shorter than any code of a package: so few keys can be pressed at once by accident. */
const MIN_LENGTH = 6;
/** Keys that belong to the character after them. */
const MODIFIERS: readonly string[] = ['Shift', 'AltGraph', 'Control', 'Alt', 'CapsLock'];

export interface ScannerOptions<S> {
  /** The state before the first character, which is typed into `target`, wherever the focus is. */
  before: (target: EventTarget | null) => S;
  scanned: (code: string, before: S) => void;
  /** While it says so, no key counts; nor does the rest of a scan that began meanwhile. */
  isBlocked: () => boolean;
  /** A whole scan came of which at least a part did not count (`isBlocked`): nothing was taken, and the page can say so. */
  dropped?: (code: string) => void;
}

/**
 * What a key turned out to be: the Enter of a scan; one that shortly follows characters on the same element of which two came
 * faster than anyone types, perhaps of a scan that stalled; one that does not count (`isBlocked`); or none of these.
 */
export type ScannerKey = 'scanned' | 'following' | 'blocked' | undefined;

type InputElement = HTMLInputElement | HTMLTextAreaElement | HTMLSelectElement;

export function isInput(target: EventTarget | null): target is InputElement {
  return target instanceof HTMLInputElement || target instanceof HTMLTextAreaElement
    || target instanceof HTMLSelectElement;
}

/** What stands in a field, as typed: also what is no number yet. */
export interface InputContent {
  element: InputElement;
  text: string;
}

/** For `before`: what the field had that a scan was typed into; `undefined` when it was none. */
export function contentOf(target: EventTarget | null): InputContent | undefined {
  return isInput(target) ? { element: target, text: target.value } : undefined;
}

/** Keys that press the button or link with the focus, change a check box or open a calendar; codes can have a space. */
const PRESSING_KEYS: readonly string[] = ['Enter', ' '];

/** Inputs a space goes into as text. In a date it opens the calendar, which then takes the rest of the scan. */
const TEXT_TYPES: readonly string[] = ['text', 'search', 'email', 'password', 'tel', 'url'];

/** Whether a space goes into the element as text, or chooses in a list. */
function isTypedInto(target: EventTarget | null): boolean {
  return target instanceof HTMLInputElement ? TEXT_TYPES.includes(target.type) : isInput(target);
}

/**
 * W04.4: whether a key belongs to a scan and would press something: its Enter anywhere, and Enter or a space that
 * follow a character on what has the focus, unless that is a field. The page then prevents what the key does; `kind` is
 * what `scannerInput` said of it.
 */
export function wouldPress(kind: ScannerKey, { key, target }: KeyboardEvent): boolean {
  return kind === 'scanned' || (kind === 'following' && PRESSING_KEYS.includes(key) && !isTypedInto(target));
}

/**
 * Gives a field back what it had before a scan, as if the user had typed it: the field tells its form. A date that is
 * typed only in part has no value (`badInput`), like an empty one, but is seen.
 */
export function putBack({ element, text }: InputContent): void {
  if (element.value !== text || element.validity.badInput) {
    element.value = text;
    element.dispatchEvent(new Event(element instanceof HTMLSelectElement ? 'change' : 'input', { bubbles: true }));
  }
}

/**
 * W04.4, FM-P-4: tells a hand scanner from typing: it sends the characters faster than anyone types, then Enter. Give
 * it every `keydown`; at the Enter of a scan it calls `scanned` with the code and the state before the scan. It takes
 * the whole scan or nothing: one that stalled is not recognised, and what arrived stays where it was typed. Pages and dialogs
 * use it through `usePlaceScanner` (`@/shared/scan`), which knows what belongs to them.
 */
export function scannerInput<S>({ before, scanned, isBlocked, dropped }: ScannerOptions<S>): (event: KeyboardEvent) => ScannerKey {
  let burst: { code: string; target: EventTarget | null; before: S } | undefined;
  /** What came of a scan that does not count. */
  let ignored = '';
  let lastKey = Number.NEGATIVE_INFINITY;
  /** `isFast`: it, or one shortly before it, came as fast after another one as only a scanner sends them. */
  let lastCharacter: { time: number; target: EventTarget | null; isFast: boolean } | undefined;
  let wasBlocked = false;
  /** Nothing but Enter came since the Enter of a scan (some scanners send two). */
  let isScanOver = false;

  return (event) => {
    if (MODIFIERS.includes(event.key)) {
      return undefined;
    }
    const { key, target, timeStamp: time } = event;
    const pause = time - lastKey;
    lastKey = time;
    const mayBegin = pause > QUIET_BEFORE_MS || isScanOver;
    isScanOver &&= key === 'Enter';
    wasBlocked = isBlocked() || (wasBlocked && pause <= MAX_GAP_MS);
    const running = !wasBlocked && !event.repeat && pause <= MAX_GAP_MS && burst?.target === target ? burst : undefined;
    const begun = burst?.code ?? '';
    burst = undefined;
    if (wasBlocked) {
      ignored = pause <= MAX_GAP_MS ? ignored + begun : '';
      if (key === 'Enter' && ignored.length >= MIN_LENGTH) {
        dropped?.(ignored);
        isScanOver = true;
      }
      ignored = key.length !== 1 || event.repeat || event.ctrlKey || event.metaKey || (ignored === '' && !mayBegin) ? '' : ignored + key;
      return 'blocked';
    }
    ignored = '';
    const previous = lastCharacter?.target === target && time - lastCharacter.time <= QUIET_BEFORE_MS ? lastCharacter : undefined;
    const kind = previous?.isFast === true ? 'following' : undefined;
    const shortcut = (event.ctrlKey || event.altKey || event.metaKey) && !event.getModifierState('AltGraph');
    if (key === 'Enter' && !shortcut) {
      if (running === undefined || running.code.length < MIN_LENGTH) {
        return kind;
      }
      isScanOver = true;
      scanned(running.code, running.before);
      return 'scanned';
    }
    if (key.length !== 1 || event.repeat || shortcut) {
      lastCharacter = undefined; // no scanner sends it: what came before is no part of a code
      return undefined;
    }
    if (key !== ' ' || previous !== undefined) { // no code begins with a space: a person presses it, perhaps several times
      lastCharacter = { time, target, isFast: previous !== undefined && (previous.isFast || time - previous.time <= MAX_GAP_MS) };
    }
    if (running !== undefined) {
      burst = { ...running, code: running.code + key };
    } else if (mayBegin) {
      burst = { code: key, target, before: before(target) };
    }
    return kind;
  };
}
