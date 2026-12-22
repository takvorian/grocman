import { onBeforeUnmount, onMounted, type Ref } from 'vue';

export interface PopupOptions {
  /** The element around the control that opens the popup and the popup itself. */
  root: Readonly<Ref<HTMLElement | null>>;
  isOpen: () => boolean;
  close: () => void;
  /** The control that opens the popup: Escape puts the focus back on it. */
  opener: () => HTMLElement | null | undefined;
}

/**
 * W00.6, Q-UX-1: how a popup that a control unfolds beside itself closes (the column choice, a folded multi-choice
 * filter): Escape (the focus returns to the control), a press beside it, and the focus moving to a control outside.
 * A press on a text inside closes nothing, although the focus then goes nowhere or to an element around the popup
 * (`main`). Bind the handlers to `root`.
 */
export function usePopupClosing(options: PopupOptions): {
  onFocusout: (event: FocusEvent) => void;
  onKeydown: (event: KeyboardEvent) => void;
} {
  function isOutside(target: EventTarget | null): boolean {
    return target instanceof Node && options.root.value?.contains(target) !== true;
  }

  function closeFrom(target: EventTarget | null): void {
    if (options.isOpen() && isOutside(target)) {
      options.close();
    }
  }

  const onPress = (event: Event): void => closeFrom(event.target);
  onMounted(() => document.addEventListener('pointerdown', onPress, true));
  onBeforeUnmount(() => document.removeEventListener('pointerdown', onPress, true));

  return {
    onFocusout({ relatedTarget }) {
      const around = relatedTarget instanceof Node && relatedTarget.contains(options.root.value);
      if (!around) {
        closeFrom(relatedTarget);
      }
    },
    onKeydown(event) {
      if (event.key === 'Escape' && options.isOpen()) {
        event.stopPropagation(); // it closes the popup, not a dialog around it
        options.close();
        options.opener()?.focus();
      }
    },
  };
}
