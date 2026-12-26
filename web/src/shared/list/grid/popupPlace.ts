import { onBeforeUnmount, onMounted, ref, watch, type Ref } from 'vue';
import { LAYER } from '@/shared/ui';

/** The space in px a popup should find below its cell, or it opens above. */
const WANTED_HEIGHT = 260;
/** The width in px a popup may take; where the window has no room for it, it ends where its cell ends. */
const WIDEST = 400;
const GAP = 2;

/** Scrolls a list of options as far as its marked one needs, and nothing around the list. */
export function showOption(list: HTMLElement | null, index: number): void {
  const option = list?.children[index];
  if (list !== null && option instanceof HTMLElement) {
    const end = option.offsetTop + option.offsetHeight;
    list.scrollTop = Math.min(option.offsetTop, Math.max(list.scrollTop, end - list.clientHeight));
  }
}

/**
 * Places what a cell unfolds (a list of choices, a message) beside it in the window, outside the scrolling region
 * that would cut it off, and keeps it there while something scrolls or `moved` changes (its row got another place).
 * `anchor` is read again each time.
 */
export function usePopupPlace(anchor: () => HTMLElement | null | undefined, moved: () => unknown = () => undefined): {
  style: Ref<Record<string, string>>;
  place: () => void;
} {
  const style = ref<Record<string, string>>({});

  function place(): void {
    const box = anchor()?.getBoundingClientRect();
    if (box === undefined) {
      return;
    }
    const below = window.innerHeight - box.bottom;
    const above = below < WANTED_HEIGHT && box.top > below;
    style.value = {
      position: 'fixed',
      zIndex: String(LAYER.popups),
      ...(box.left + WIDEST > window.innerWidth && box.right > WIDEST ? { insetInlineEnd: `${window.innerWidth - box.right}px` }
        : { insetInlineStart: `${Math.max(0, box.left)}px` }),
      minWidth: `${box.width}px`,
      maxHeight: `${Math.max(0, (above ? box.top : below) - GAP)}px`,
      ...(above ? { bottom: `${window.innerHeight - box.top + GAP}px` } : { top: `${box.bottom + GAP}px` }),
    };
  }

  watch(moved, place, { flush: 'post' });
  onMounted(() => {
    place();
    window.addEventListener('scroll', place, true);
    window.addEventListener('resize', place);
  });
  onBeforeUnmount(() => {
    window.removeEventListener('scroll', place, true);
    window.removeEventListener('resize', place);
  });
  return { style, place };
}
