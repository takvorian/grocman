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
/** No keys of a scan: those that belong to the character after them, and an event without a key, which browsers send when they fill in a field. */
const MODIFIERS: readonly (string | undefined)[] = ['Shift', 'AltGraph', 'Control', 'Alt', 'CapsLock', undefined];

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
 * What a key turned out to be: the Enter of a scan; one that follows a character on the same element faster than anyone types, or
 * shortly after such a key, perhaps of a scan that stalled; one that does not count (`isBlocked`); or none of these.
 */
export type ScannerKey = 'scanned' | 'following' | 'blocked' | undefined;

type InputElement = HTMLInputElement | HTMLTextAreaElement | HTMLSelectElement;

export function isInput(target: EventTarget | null): target is InputElement {
  return target instanceof HTMLInputElement || target instanceof HTMLTextAreaElement
    || target instanceof HTMLSelectElement;
}

/** What stands in a field, as typed: also what is no number yet. */
export interface InputContent {
  /** `undefined`: a part of an element that gives its content back itself (`keepsContent`). */
  element?: InputElement;
  text: string;
  restore?: () => void;
}

const KEEPER = '[data-keeps-content]';
const keepers = new WeakMap<Element, () => () => void>();
/**
 * For an element whose parts take what is typed in turn, such as a table whose cell opens an editor with the first character: for
 * a scan all of it is one target, and `keep` notes what it has and returns what brings that back. What is held back from a person
 * who types fast goes by the part itself, as everywhere: the character that opens an editor and the one after it are two elements.
 * The element is marked with `data-keeps-content`.
 */
export function keepsContent(element: Element, keep: () => () => void): void {
  keepers.set(element, keep);
}
const keeperOf = (target: EventTarget | null): Element | null => (target instanceof Element ? target.closest(KEEPER) : null);

/** For `before`: what the field had that a scan was typed into; `undefined` when it was none. */
export function contentOf(target: EventTarget | null): InputContent | undefined {
  const keeper = keeperOf(target);
  const restore = keeper === null ? undefined : keepers.get(keeper)?.();
  if (restore !== undefined) {
    return { text: '', restore };
  }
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
export function putBack({ element, text, restore }: InputContent): void {
  restore?.();
  if (element === undefined) {
    return;
  }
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
 *
 * Known limits, accepted: a scanner whose keys come more than `MAX_GAP_MS` apart is not recognised, and its Enter presses like
 * that of a person. A person who types two keys within `MAX_GAP_MS` and shortly after them (each key at most `QUIET_BEFORE_MS`
 * after the one before) Enter or a space, on what is no text field, loses that one key: the next Enter or space presses. A scanner that
 * stalls twice for longer than `MAX_GAP_MS` inside one code, before a space at its end and before the Enter, can press a button once: the
 * space is held back like that of a person, and the Enter after it is no longer. A code that begins with a space presses with it: nobody can know yet that more will follow. One with a
 * control character (Ctrl+], the separator of GS1) is not taken, because its parts would be read as one number; it presses nothing.
 */
export function scannerInput<S>({ before, scanned, isBlocked, dropped }: ScannerOptions<S>): (event: KeyboardEvent) => ScannerKey {
  /** What may be a scan; `place`: where it is typed, for the parts of a `keepsContent` element that element. */
  let burst: { code: string; place: EventTarget | null; before: S } | undefined;
  /** What came of a scan that does not count. */
  let ignored = '';
  let lastKey = Number.NEGATIVE_INFINITY;
  /** The last key of what may be a code. `isFast`: it, or one shortly before it, came as fast after another as only a scanner sends them. */
  let lastCharacter: { time: number; target: EventTarget | null; isFast: boolean } | undefined;
  let wasBlocked = false;
  /** Nothing but Enter came since the Enter of a scan (some scanners send two). */
  let isScanOver = false;

  return (event) => {
    if (MODIFIERS.includes(event.key)) {
      return undefined;
    }
    const { key, target, timeStamp: time } = event;
    const place = keeperOf(target) ?? target;
    const pause = time - lastKey;
    lastKey = time;
    const mayBegin = pause > QUIET_BEFORE_MS || isScanOver;
    isScanOver &&= key === 'Enter';
    wasBlocked = isBlocked() || (wasBlocked && pause <= MAX_GAP_MS);
    const running = !wasBlocked && !event.repeat && pause <= MAX_GAP_MS && burst?.place === place ? burst : undefined;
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
    const isFast = previous !== undefined && (previous.isFast || pause <= MAX_GAP_MS);
    const kind = isFast ? 'following' : undefined;
    // Enter or a space at the speed of a person is held back once: it ends what may have been a code
    const goesOn = isFast && (pause <= MAX_GAP_MS || !PRESSING_KEYS.includes(key));
    const shortcut = (event.ctrlKey || event.altKey || event.metaKey) && !event.getModifierState('AltGraph');
    if (key === 'Enter' && !shortcut) {
      if (running === undefined || running.code.length < MIN_LENGTH) {
        if (isFast && !goesOn) {
          lastCharacter = { time, target, isFast: false };
        }
        return kind;
      }
      isScanOver = true;
      scanned(running.code, running.before);
      return 'scanned';
    }
    if (key.length !== 1 || event.repeat || shortcut) {
      // as fast as a scanner it is a part of the code (a separator); else a person ends with it what may have been one
      const isOfScanner = isFast && pause <= MAX_GAP_MS && !event.repeat;
      lastCharacter = isOfScanner ? { time, target, isFast } : undefined;
      return isOfScanner ? kind : undefined;
    }
    lastCharacter = { time, target, isFast: goesOn };
    if (running !== undefined) {
      burst = { ...running, code: running.code + key };
    } else if (mayBegin) {
      burst = { code: key, place, before: before(target) };
    }
    return kind;
  };
}
