import { onBeforeUnmount, onMounted } from 'vue';
import { contentOf, putBack, scannerInput, wouldPress, type InputContent, type ScannerKey, type ScannerOptions } from '@/shared/composables/scannerInput';
import { isCovered } from '@/shared/ui';
import { sayNotUsed } from './scanNotice';

export interface PlaceScannerOptions<S> extends ScannerOptions<S> {
  /** The page or dialog that takes the scans, or only says that it does not use them. */
  place: () => HTMLElement | null;
  /** A key pressed in the place, or with the focus on nothing, that belongs to no scan as far as is known. */
  keyInPlace?: (event: KeyboardEvent, kind: ScannerKey) => void;
  /** A question above the place does not keep the scans from it. */
  belowQuestions?: boolean;
}

/** The dialog an element stands in, else the page with the tabs above it. */
export const placeAround = (element: HTMLElement | null): HTMLElement | null =>
  element?.closest<HTMLElement>('[role="dialog"], main') ?? null;

const PASSWORD_FIELD = 'input[type="password"]';
/**
 * Q-SEC-9: while a password can be entered beside what is in a place, what is typed as fast as a scan may be one, wherever it
 * arrives. The place does not get it then, because places name the code they were given; its keys keep their rules. A field below
 * the dialog of the place cannot be reached and does not count.
 */
const asksForPassword = (belowQuestions: boolean): boolean =>
  [...document.querySelectorAll<HTMLElement>(PASSWORD_FIELD)].some((field) => !isCovered(field, belowQuestions));

/** The scan is not used: the field it was typed into gets back what it had, and the notice area says so without the code. */
function refuse(content: InputContent | undefined): void {
  if (content !== undefined) {
    putBack(content);
  }
  sayNotUsed();
}

/** The places there are, each with whether the keys go to it now. */
const places = new Set<() => boolean>();

/** Hears every key before the field or button with the focus gets it. */
function useKeys(keyPressed: (event: KeyboardEvent) => void): void {
  onMounted(() => document.addEventListener('keydown', keyPressed, true));
  onBeforeUnmount(() => document.removeEventListener('keydown', keyPressed, true));
}

function pressNothing(event: KeyboardEvent): void {
  event.preventDefault();
  event.stopPropagation();
}

/**
 * W04.4, W27.1, Q-UX-1: the scans of a hand scanner that belong to a page or a dialog. They do wherever the focus is: in the
 * place, on nothing, or beside it, in the frame of the application (navigation, header, notices) and in what is unfolded there
 * (the menu of the user, the list of the bell, the drawer of the navigation), which stays open. Only a modal dialog above the
 * place keeps them from it. The keys of a scan press nothing, wherever they arrive; everything else pressed beside the place is
 * none of its business, also while scans are blocked: Enter typed by a person follows a link of the navigation as ever.
 */
export function usePlaceScanner<S>({ place, keyInPlace, belowQuestions = false, before, scanned, isBlocked, dropped }: PlaceScannerOptions<S>): void {
  let isBeside = false;
  const isRefused = (): boolean => !isBeside && isBlocked();
  function drop(code: string): void {
    if (asksForPassword(belowQuestions)) {
      sayNotUsed();
    } else {
      dropped?.(code);
    }
  }
  const noticeScan = scannerInput<{ state: S; content: InputContent | undefined; wasBlocked: boolean }>({
    isBlocked: isRefused,
    before: (target) => ({ state: before(target), content: contentOf(target), wasBlocked: isBlocked() }),
    scanned(code, { state, content, wasBlocked }) {
      if (asksForPassword(belowQuestions)) {
        refuse(content);
      } else if (wasBlocked || isBlocked()) { // begun beside the place, where no key is refused
        drop(code);
      } else {
        scanned(code, state);
      }
    },
    dropped: drop,
  });

  const takenHere = (): HTMLElement | undefined => {
    const element = place();
    return element === null || isCovered(element, belowQuestions) ? undefined : element;
  };
  const isTaken = (): boolean => takenHere() !== undefined;
  onMounted(() => places.add(isTaken));
  onBeforeUnmount(() => places.delete(isTaken));

  useKeys((event) => {
    const { target } = event;
    const element = takenHere();
    if (element === undefined) {
      return;
    }
    isBeside = target !== document.body && !(target instanceof Node && element.contains(target));
    // a password is no scan, however fast a program types it
    const kind = target instanceof Element && target.matches(PASSWORD_FIELD) ? (isRefused() ? 'blocked' : undefined) : noticeScan(event);
    if (wouldPress(kind, event)) {
      pressNothing(event);
    } else if (!isBeside) {
      keyInPlace?.(event, kind);
    }
  });
}

/**
 * Fields the keys of a scan go into as they do for a person, Enter included: a search, which finds a barcode, a field that asks for
 * a code (`data-takes-scans`), and a password, which a program may type as fast as a scanner.
 */
const FIELDS_OF_THEIR_OWN = `input[type="search"], ${PASSWORD_FIELD}, [data-takes-scans]`;

/**
 * W04.4, W00.7, W00.8, Q-UX-1: the frame of the application, for every key that no place takes (`usePlaceScanner`): on a page
 * without one, on the pages before sign-in, and in a question or a dialog above a place. A scan presses nothing there either, a field
 * it was typed into gets back what it had, and the notice area says once that it was not used. It hears every key, so that a
 * scan is known as one also when its place went or was covered meanwhile.
 */
export function useFrameScanGuard(): void {
  const isTaken = (): boolean => [...places].some((takes) => takes());
  const noticeScan = scannerInput<InputContent | undefined>({
    isBlocked: () => false,
    before: contentOf,
    scanned(_code, before) {
      if (isTaken()) {
        return;
      }
      refuse(before);
    },
  });

  useKeys((event) => {
    if (event.target instanceof Element && event.target.matches(FIELDS_OF_THEIR_OWN)) {
      return;
    }
    if (wouldPress(noticeScan(event), event) && !isTaken()) {
      pressNothing(event);
    }
  });
}
