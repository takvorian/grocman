import { computed, onScopeDispose, readonly, shallowRef, type ComputedRef, type ShallowRef } from 'vue';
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

/** The page that shows a record, and how the record is called now (`undefined` until it is loaded). */
const named = shallowRef<() => string | undefined>();

/**
 * W00.1, H5: the page shows the record of this name (a product): while the page is there, the name stands in place of
 * the page's own title at the end of the breadcrumb and in the document title, and follows when it is changed. The state
 * of a page (`showPageState`) comes first: a record that is gone is not named.
 */
export function useRecordTitle(name: () => string | undefined): void {
  named.value = name;
  onScopeDispose(() => {
    if (named.value === name) { // the next page may have named its record already
      named.value = undefined;
    }
  });
}

/** The name of the record the page shows, if it shows one (for the breadcrumb and the document title). */
export function recordTitle(): ComputedRef<string | undefined> {
  return computed(() => (shown.value === undefined ? named.value?.() : undefined));
}
