import { nextTick, onBeforeUnmount, watch, type Ref } from 'vue';

const FOCUSABLE = 'a[href], button:not([disabled]), input:not([disabled]), select:not([disabled]), '
  + 'textarea:not([disabled]), [tabindex]:not([tabindex="-1"])';
const INERT = 'inert';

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
 * is inert, Escape closes it, and on closing the focus returns to the element that opened it. Returns the keydown
 * handler for the panel.
 */
export function useModal(options: ModalOptions): (event: KeyboardEvent) => void {
  let opener: HTMLElement | null = null;
  let madeInert: Element[] = [];

  const focusables = (): HTMLElement[] => [...(options.panel.value?.querySelectorAll<HTMLElement>(FOCUSABLE) ?? [])];

  function setBackgroundInert(inert: boolean): void {
    if (!inert) {
      madeInert.forEach((element) => element.removeAttribute(INERT));
      madeInert = [];
      return;
    }
    madeInert = [...document.body.children].filter((element) => element !== options.root.value
      && !element.hasAttribute(INERT));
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
    await nextTick();
    setBackgroundInert(true);
    (options.initialFocus?.() ?? focusables()[0] ?? options.panel.value)?.focus();
  }

  watch(options.open, (open) => {
    if (open) {
      void opened();
      return;
    }
    setBackgroundInert(false);
    returnFocus();
  }, { immediate: false });

  if (options.open()) {
    void opened();
  }

  onBeforeUnmount(() => {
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
