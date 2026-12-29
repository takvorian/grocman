import { onBeforeUpdate, onUpdated } from 'vue';
import { isFocusLost } from '@/shared/composables/focusReturn';

/**
 * Q-UX-1: in a group of boxes or radio buttons one that goes, or can no longer be used, hands the focus to the next usable one, the last
 * to the one before it. The focus alone: what is chosen stays as it is. Call it in setup.
 */
export function useFocusHandOver(root: () => HTMLElement | null, selector: string): void {
  const inputs = (): HTMLInputElement[] => [...root()?.querySelectorAll<HTMLInputElement>(selector) ?? []];
  /** The place of the one with the focus before the options change; -1: it is elsewhere. */
  let place = -1;
  onBeforeUpdate(() => {
    place = inputs().findIndex((input) => input === document.activeElement);
  });
  onUpdated(() => {
    if (place >= 0 && isFocusLost()) {
      const usable = (input: HTMLInputElement): boolean => !input.disabled;
      const [before, after] = [inputs().slice(0, place), inputs().slice(place)];
      (after.find(usable) ?? before.reverse().find(usable))?.focus();
    }
  });
}
