import { onScopeDispose, readonly, ref, type Ref } from 'vue';

/**
 * M1-W0 (3): how long a live region stays empty before the next announcement. Screen readers read a live region when
 * its content changes; the same text twice is no change. So every announcement first empties the region and sets
 * the text in a later task, long enough for the empty state to be noticed (100 ms, as common live announcers do).
 */
export const ANNOUNCEMENT_DELAY_MS = 100;

/** Says something to screen-reader users through a `UiLiveRegion`; the same text again is read again. */
export interface Announcer {
  /** The text of the live region now (empty between two announcements). */
  readonly text: Readonly<Ref<string>>;
  announce(message: string): void;
  /** Empties the region; an announcement still waiting is dropped. */
  clear(): void;
}

/** An announcer for one live region (`<UiLiveRegion :announcer>`); call it in a component's setup. */
export function useAnnouncer(): Announcer {
  const text = ref('');
  let timer: ReturnType<typeof setTimeout> | undefined;

  function clear(): void {
    clearTimeout(timer);
    timer = undefined;
    text.value = '';
  }

  function announce(message: string): void {
    clear();
    timer = setTimeout(() => {
      text.value = message;
    }, ANNOUNCEMENT_DELAY_MS);
  }

  onScopeDispose(clear);
  return { text: readonly(text), announce, clear };
}
