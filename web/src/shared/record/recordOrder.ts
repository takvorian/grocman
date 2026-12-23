import { computed, ref, shallowRef, type ComputedRef, type ShallowRef } from 'vue';
import { latestRun } from '@/shared/composables/latestRun';
import { useText } from '@/shared/i18n';
import { moveItem, type OrderableTexts } from '@/shared/ui';
import { isAnswerLost, type RecordChanges } from './recordChanges';

export interface RecordOrderOptions<R> {
  /** The changes of the same records: the order is one of them, so they never overtake each other. */
  changes: RecordChanges;
  /** All records in their order; `undefined` leaves those shown (the page said itself what is wrong). */
  load: () => Promise<R[] | undefined>;
  /** Sends the complete new order with the versions read; answers all records in it. */
  save: (reordered: readonly R[]) => Promise<R[]>;
  /** After a saved order: the records before it and as saved (with new versions). */
  saved?: (before: readonly R[], saved: readonly R[]) => void;
  /** The answer to an order was lost: the server may have saved it, so what shows the records reads them again. */
  answerLost?: () => void;
}

/** What a page may ask of its `RecordOrderList`: `useTemplateRef<OrderListHandle>('order')`. */
export interface OrderListHandle {
  /** Resolves (never rejects) once the list has read the records again after the latest `revision`. */
  settled(): Promise<void>;
}

export interface RecordOrder<R> {
  /** All records in their order. */
  readonly records: Readonly<ShallowRef<readonly R[]>>;
  /** The records were read at least once. */
  readonly loaded: ComputedRef<boolean>;
  /** A change runs or the records are being read: `:busy` of the list, which shows its controls as blocked. */
  readonly busy: ComputedRef<boolean>;
  /** For `UiOrderableList`: `:texts="order.texts.value" @move="order.move"`. */
  readonly texts: ComputedRef<OrderableTexts>;
  /**
   * Reads the records (again); while an order is being saved it waits for the answer, else it would read the old one.
   */
  readonly read: () => Promise<void>;
  move(from: number, to: number): Promise<void>;
}

/**
 * W08.1, W10.3, W22.2: the order of records by dragging, saved when dropped. The new order is shown at once. A refusal
 * (someone else changed, added or deleted one) says so and `changes.refresh` shows the records as they are now; any
 * other failure puts the previous order back, and a lost answer is told to `answerLost`. Reading and moving never
 * overlap: while the records are being read moves are blocked (`busy`), because their versions may be outdated, and so
 * no late answer can put the old order back.
 */
export function useRecordOrder<R>({ changes, load, save, saved, answerLost }: RecordOrderOptions<R>):
  RecordOrder<R> {
  const { t } = useText();
  const records = shallowRef<readonly R[]>([]);
  const loaded = ref(false);
  const reading = ref(0);
  /** The order being saved; settles with the answer. */
  let saving: Promise<unknown> = Promise.resolve();
  const busy = computed(() => changes.busy.value || reading.value > 0);
  const texts = computed<OrderableTexts>(() => ({
    handle: (name) => t('web.order.handle', [name]),
    moveUp: (name) => t('web.order.moveUp', [name]),
    moveDown: (name) => t('web.order.moveDown', [name]),
    instructions: t('web.order.instructions'),
    picked: (name, position, count) => t('web.order.picked', [name, position, count]),
    moved: (name, position, count) => t('web.order.moved', [name, position, count]),
    dropped: (name, position, count) => t('web.order.dropped', [name, position, count]),
    cancelled: (name, position, count) => t('web.order.cancelled', [name, position, count]),
  }));

  const read = latestRun(async (isLatest) => {
    reading.value += 1;
    try {
      await saving;
      const current = isLatest() ? await load() : undefined;
      if (current !== undefined && isLatest()) {
        records.value = current;
        loaded.value = true;
      }
    } finally {
      reading.value -= 1;
    }
  });

  /** Shows and sends the new order; whatever fails, the previous one is back before anything is read again. */
  async function send(previous: readonly R[], reordered: readonly R[]): Promise<void> {
    records.value = reordered;
    try {
      records.value = await save(reordered);
    } catch (error) {
      records.value = previous;
      throw error;
    }
  }

  async function move(from: number, to: number): Promise<void> {
    if (busy.value) {
      return; // the list refuses moves while busy; the page does not rely on it
    }
    const previous = records.value;
    try {
      await changes.run(async () => {
        const sending = send(previous, moveItem(previous, from, to));
        saving = sending.catch(() => undefined);
        await sending;
        saved?.(previous, records.value);
      });
    } catch (error) {
      if (isAnswerLost(error)) {
        answerLost?.();
      }
      throw error;
    }
  }

  return { records, loaded: computed(() => loaded.value), busy, texts, read, move };
}
