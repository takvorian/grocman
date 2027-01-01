import { nextTick, onBeforeUnmount, watch, type Ref } from 'vue';
import { OUTSIDE_MODALS } from './layers';

const FOCUSABLE = 'a[href], button:not([disabled]), input:not([disabled]), select:not([disabled]), '
  + 'textarea:not([disabled]), [tabindex]:not([tabindex="-1"])';
const INERT = 'inert';

/** Open modals (a question above a dialog counts twice): the page behind does not scroll while any is open. */
let openModals = 0;
let pageOverflow = '';

function lockScroll(): void {
  if (openModals === 0) {
    pageOverflow = document.body.style.overflow;
    document.body.style.overflow = 'hidden';
  }
  openModals += 1;
}

function unlockScroll(): void {
  openModals = Math.max(0, openModals - 1);
  if (openModals === 0) {
    document.body.style.overflow = pageOverflow;
  }
}

/** The open modals, the topmost last, with the element inside that had the focus last. */
interface OpenModal {
  panel: Ref<HTMLElement | null>;
  /** It holds a part of the frame of the application, not a dialog. */
  isFrame: boolean;
  lastFocus: HTMLElement | null;
}

const openStack: OpenModal[] = [];
let trackingFocus = false;

function trackFocus(): void {
  if (!trackingFocus) {
    trackingFocus = true;
    document.addEventListener('focusin', (event) => {
      const top = openStack.at(-1);
      if (top !== undefined && event.target instanceof HTMLElement && top.panel.value?.contains(event.target)) {
        top.lastFocus = event.target;
      }
    });
  }
}

/**
 * Puts the focus back into the topmost open modal – on the element inside that had it last, else on the panel – after
 * something outside it that stays usable (a notice, `OUTSIDE_MODALS`) took it and went away. Without a modal: false.
 */
export function returnFocusToModal(): boolean {
  const top = openStack.at(-1);
  if (top === undefined) {
    return false;
  }
  const target = top.lastFocus?.isConnected === true ? top.lastFocus : top.panel.value;
  target?.focus();
  return true;
}

/**
 * For `mousedown` in something outside the modals that stays usable (`OUTSIDE_MODALS`): while a modal is open, a press
 * on what cannot take the focus, such as the text of a notice, leaves it where it is (Q-UX-1).
 */
export function keepFocusInModal(event: MouseEvent): void {
  if (openStack.length > 0 && !(event.target instanceof Element && event.target.closest(FOCUSABLE) !== null)) {
    event.preventDefault();
  }
}

/** Whether the element is in the uppermost dialog: no question and no other dialog lies above it. */
export function isTopModal(element: HTMLElement | null): boolean {
  return element !== null && openStack.at(-1)?.panel.value?.contains(element) === true;
}

/** Whether a dialog lies above the element; `exceptQuestions`: one that is no question. The drawer of the navigation is none. */
export function isCovered(element: HTMLElement, exceptQuestions = false): boolean {
  const top = openStack.filter(({ panel, isFrame }) => !isFrame
    && !(exceptQuestions && panel.value?.getAttribute('role') === 'alertdialog')).at(-1);
  return top !== undefined && top.panel.value?.contains(element) !== true;
}

export interface ModalOptions {
  /** Whether the modal is shown. */
  open: () => boolean;
  /** The element teleported to the body (everything else becomes inert). */
  root: Ref<HTMLElement | null>;
  /** The dialog element: focus moves into it and stays there. */
  panel: Ref<HTMLElement | null>;
  /** The element to focus first; default the first focusable element of the panel. */
  initialFocus?: () => HTMLElement | null | undefined;
  /** Where the focus goes when the opener cannot take it back (gone or hidden). */
  fallbackFocusId?: () => string | undefined;
  /** It holds a part of the frame of the application (`isCovered`). */
  isFrame?: boolean;
  close: () => void;
}

/**
 * The behaviour of a modal of the UI kit (D10, H4): focus moves into it and stays there (Tab wraps), the page behind
 * is inert (except the notices, `OUTSIDE_MODALS`), Escape closes it, and on closing the focus returns to the element that opened it. Returns the keydown
 * handler for the panel.
 */
export function useModal(options: ModalOptions): (event: KeyboardEvent) => void {
  let opener: HTMLElement | null = null;
  let madeInert: Element[] = [];
  let locked = false;
  const entry: OpenModal = { panel: options.panel, isFrame: options.isFrame === true, lastFocus: null };

  function register(open: boolean): void {
    const index = openStack.indexOf(entry);
    if (index >= 0) {
      openStack.splice(index, 1);
    }
    if (open) {
      trackFocus();
      entry.lastFocus = null;
      openStack.push(entry);
    }
  }

  function lock(next: boolean): void {
    if (next !== locked) {
      locked = next;
      (next ? lockScroll : unlockScroll)();
    }
  }

  const focusables = (): HTMLElement[] => [...(options.panel.value?.querySelectorAll<HTMLElement>(FOCUSABLE) ?? [])];

  function setBackgroundInert(inert: boolean): void {
    if (!inert) {
      madeInert.forEach((element) => element.removeAttribute(INERT));
      madeInert = [];
      return;
    }
    madeInert = [...document.body.children].filter((element) => element !== options.root.value
      && !element.hasAttribute(INERT) && !element.hasAttribute(OUTSIDE_MODALS));
    madeInert.forEach((element) => element.setAttribute(INERT, ''));
  }

  function returnFocus(): void {
    const target = opener;
    opener = null;
    if (target !== null && target.isConnected && target.checkVisibility?.() !== false) {
      target.focus();
    }
    const fallback = options.fallbackFocusId?.();
    if ((target === null || document.activeElement !== target) && fallback !== undefined) {
      document.getElementById(fallback)?.focus();
    }
  }

  async function opened(): Promise<void> {
    opener = document.activeElement instanceof HTMLElement ? document.activeElement : null;
    register(true);
    lock(true);
    await nextTick();
    setBackgroundInert(true);
    (options.initialFocus?.() ?? focusables()[0] ?? options.panel.value)?.focus();
  }

  watch(options.open, (open) => {
    if (open) {
      void opened();
      return;
    }
    register(false);
    lock(false);
    setBackgroundInert(false);
    returnFocus();
  }, { immediate: false });

  if (options.open()) {
    void opened();
  }

  onBeforeUnmount(() => {
    register(false);
    lock(false);
    if (options.open()) {
      setBackgroundInert(false);
      returnFocus();
    }
  });

  function keepFocusInside(event: KeyboardEvent): void {
    const elements = focusables();
    const first = elements[0];
    const last = elements[elements.length - 1];
    if (first === undefined || last === undefined) {
      event.preventDefault();
      return;
    }
    if (event.shiftKey && document.activeElement === first) {
      event.preventDefault();
      last.focus();
    } else if (!event.shiftKey && document.activeElement === last) {
      event.preventDefault();
      first.focus();
    }
  }

  return (event: KeyboardEvent) => {
    if (event.key === 'Escape') {
      event.preventDefault();
      event.stopPropagation();
      options.close();
    } else if (event.key === 'Tab') {
      keepFocusInside(event);
    }
  };
}
