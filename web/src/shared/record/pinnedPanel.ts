import type { ComputedRef, InjectionKey } from 'vue';

/** What `ListAndPanel` offers to a `PinnedPanel` anywhere in its second column. */
export interface PinnedPlace {
  /** The place below the first column; `null` while the columns stand one above the other. */
  readonly target: ComputedRef<HTMLElement | null>;
  /** A panel is there as long as it is on the page; returns the removal. */
  occupy(): () => void;
}

export const PINNED_PLACE: InjectionKey<PinnedPlace> = Symbol('place of a pinned panel');
