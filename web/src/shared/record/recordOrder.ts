import { computed, type ComputedRef, type Ref } from 'vue';
import { useText } from '@/shared/i18n';
import { moveItem, type OrderableTexts } from '@/shared/ui';
import type { RecordChanges } from './recordChanges';

export interface RecordOrderOptions<R> {
  /** All records in their order, as the page shows them. */
  records: Ref<R[]>;
  /** The changes of the same records: the order is one of them, so they never overtake each other. */
  changes: RecordChanges;
  /** Sends the complete new order with the versions read; answers all records in it. */
  save: (reordered: readonly R[]) => Promise<R[]>;
  /** After a saved order: the records before it and as saved (with new versions). */
  saved?: (before: readonly R[], saved: readonly R[]) => void;
}

export interface RecordOrder {
  /** For `UiOrderableList`: `:texts="order.texts.value" @move="order.move"`. */
  readonly texts: ComputedRef<OrderableTexts>;
  move(from: number, to: number): Promise<void>;
}

/**
 * W08.1, W10.3, W22.2: the order of records by dragging, saved when dropped. The new order is shown at once. A refusal
 * (someone else changed, added or deleted one) says so and shows the records as they are now (`changes.refresh`); any
 * other failure puts the previous order back.
 */
export function useRecordOrder<R>({ records, changes, save, saved }: RecordOrderOptions<R>): RecordOrder {
  const { t } = useText();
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

  async function move(from: number, to: number): Promise<void> {
    if (changes.busy.value) {
      return; // the list refuses moves while busy; the page does not rely on it
    }
    const previous = records.value;
    const reordered = moveItem(previous, from, to);
    records.value = reordered;
    await changes.run(async () => {
      try {
        records.value = await save(reordered);
      } catch (error) {
        records.value = previous;
        throw error;
      }
      saved?.(previous, records.value);
    });
  }

  return { texts, move };
}
