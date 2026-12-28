import { shallowRef, watch, type ShallowRef } from 'vue';
import { api, call, ErrorCode, isApiError, type ApiError, type StockEntryPatchRequest, type StockEntryResponse } from '@/api';
import type { BookedEntry, BookingResult } from '@/shared/booking';
import { useStockEntry, type FollowedEntry } from '@/shared/booking/form';
import { showPageNotice } from '@/shared/composables/pageNotices';
import { textKey } from '@/shared/i18n';
import { useRecordDialog, type RecordDialogOptions, type RecordDialogState } from '@/shared/record';

export type EntryDetailsOptions<V extends object> =
  Pick<RecordDialogOptions<StockEntryResponse, V>, 'id' | 'initial' | 'rules' | 'labels' | 'values'> & {
    entry: BookedEntry;
    /** What the server is sent; the version is added. */
    changed: (values: V) => StockEntryPatchRequest;
    /** The server refused it: choices it names are read again. */
    refused?: (error: ApiError) => void;
    events: { booked: (result: BookingResult) => void; changed: () => void; close: () => void };
  };

export interface EntryDetails<V extends object> {
  readonly dialog: RecordDialogState<StockEntryResponse, V>;
  readonly entry: FollowedEntry;
  /** The state of the entry the form holds, apart from the input: it can be newer or older than `entry` while that is read. */
  readonly base: Readonly<ShallowRef<StockEntryResponse>>;
}

/**
 * W03.7, FM-CT-2: a dialog that changes what an entry says about itself, its container or its note. That is no booking: it is saved
 * at once with the version of the entry, there is no transaction, and so nothing to undo. Without input the form follows the entry.
 */
export function useEntryDetails<V extends object>({ entry: { entry: handedOver }, changed, refused, events, ...options }: EntryDetailsOptions<V>):
  EntryDetails<V> {
  const entry = useStockEntry(handedOver);
  const dialog = useRecordDialog<StockEntryResponse, V>({
    ...options, record: handedOver,
    load: (id, signal) => call(api.getStockEntry({ path: { id }, signal })),
    create: () => Promise.reject(new Error('an entry is made by a booking only')),
    async update(id, values, version) {
      try {
        return await call(api.patchStockEntry({ path: { id }, body: { ...changed(values), ...(version === undefined ? {} : { version }) } }));
      } catch (error) {
        if (isApiError(error)) {
          refused?.(error);
          if (isApiError(error, ErrorCode.CONCURRENT_MODIFICATION)) {
            events.changed(); // the page shows an older state, whatever becomes of the dialog
          }
        }
        throw error;
      }
    },
    events: {
      close: events.close, changed: events.changed,
      saved: () => events.booked({}),
      gone() {
        showPageNotice({ key: textKey('web.booking.entry.missing'), args: [] });
        events.changed();
        events.close();
      },
    },
  });
  const { form } = dialog;
  const base = shallowRef(handedOver);
  watch(dialog.record, (loaded) => {
    base.value = loaded ?? base.value;
  }, { flush: 'sync' });
  watch(entry.current, (now) => {
    if (!form.dirty.value && !form.busy.value) {
      base.value = now;
      form.rebase(options.values(now), now.version);
    }
  });
  return { dialog, entry, base };
}
