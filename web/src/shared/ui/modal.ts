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
    lock(false);
    setBackgroundInert(false);
    returnFocus();
  }, { immediate: false });

  if (options.open()) {
    void opened();
  }

  onBeforeUnmount(() => {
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
