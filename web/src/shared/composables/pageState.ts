import { readonly, shallowRef, type ShallowRef } from 'vue';
import type { TextKey } from '@/shared/i18n';

/**
 * W00.7, H5: the state a page shows in place of its content ("not found", "could not be loaded"). Its title replaces
 * the page's own title at the end of the breadcrumb and in the document title, as the route title of the router's
 * "page not found" does, so that all three say the same. One page is shown at a time: the latest state wins.
 */
const shown = shallowRef<TextKey>();

/** Shows the state's title; returns its removal (which leaves a later state alone). */
export function showPageState(title: TextKey): () => void {
  shown.value = title;
  return () => {
    if (shown.value === title) {
      shown.value = undefined;
    }
  };
}

/** The title of the state the page shows now, if any (for the breadcrumb and the document title). */
export function pageStateTitle(): Readonly<ShallowRef<TextKey | undefined>> {
  return readonly(shown);
}
