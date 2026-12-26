import { watch, type Ref } from 'vue';
import type { RoutedRecord } from './routedRecord';
import type { Form } from './useForm';

export interface RecordRefreshOptions<R, V extends object> {
  routed: Pick<RoutedRecord, 'state' | 'run'>;
  /** The record as shown; `undefined` until it is loaded. */
  record: Ref<R | undefined>;
  form: Pick<Form<V, R>, 'dirty' | 'rebase'>;
  read: () => Promise<R>;
  /** The values of a record as the form edits them. */
  values: (record: R) => V;
  /** What the form does not edit (use counts): taken from the current state also while the form has input. */
  counts: (current: R) => Partial<R>;
}

/**
 * W00.7: reads a shown record again, after a change on the page or a deletion that did not happen, without losing
 * input or the page. A form without input follows what someone else changed meanwhile. One with input keeps its
 * values and its version, so that saving it is answered with the conflict instead of replacing the other change
 * unseen; only the counts are taken, and the rest once the input is gone. An answer older than the state shown
 * changes nothing. A record that is gone makes the page say so (`RoutedRecord.run`); any other failure is thrown on
 * and leaves the page as it is.
 */
export function useRecordRefresh<R extends { version: number }, V extends object>(
  options: RecordRefreshOptions<R, V>): () => Promise<void> {
  const { routed, record, form } = options;
  /** The newest version read; newer than the one shown while the form has input. */
  let newest = 0;

  async function refresh(): Promise<void> {
    if (routed.state.value !== 'ready') {
      return;
    }
    const current = await routed.run(options.read);
    if (current === undefined || record.value === undefined || current.version < record.value.version) {
      return;
    }
    newest = current.version;
    if (form.dirty.value) {
      record.value = { ...record.value, ...options.counts(current) };
      return;
    }
    record.value = current;
    form.rebase(options.values(current), current.version);
  }

  watch(() => form.dirty.value, async (dirty) => {
    if (!dirty && record.value !== undefined && newest > record.value.version) {
      await refresh();
    }
  });

  return refresh;
}
