import { computed, toValue, watch, type ComputedRef, type MaybeRefOrGetter } from 'vue';
import { api, call, type BookingTypeResponse } from '@/api';
import { instantOf, installationTimeZone } from '@/shared/format';
import { useReferenceList, type ReferenceList } from '@/shared/record';
import type { ChoiceOption } from '@/shared/ui';

/** The longest note of a booking the server takes. */
export const NOTE_MAX_LENGTH = 500;

/** FM-BK-4, FM-BK-5: what every booking has, named as the server names the fields, so that its errors land there. */
export interface BookingHeadValues {
  /** Id of the key, `''`: none. */
  keyId: string;
  note: string;
  /** `YYYY-MM-DDTHH:MM` in the installation's time zone; `''`: now, as the server's clock says (D52). */
  occurredAt: string;
}

export const EMPTY_HEAD: Readonly<BookingHeadValues> = { keyId: '', note: '', occurredAt: '' };

/** The part of a request every booking type has. */
export interface BookingHeadRequest {
  keyId?: number;
  note?: string;
  occurredAt?: string;
}

/** What is empty is absent: no key, no note, now. */
export function headRequest({ keyId, note, occurredAt }: BookingHeadValues): BookingHeadRequest {
  return {
    ...(keyId === '' ? {} : { keyId: Number(keyId) }),
    ...(note.trim() === '' ? {} : { note: note.trim() }),
    ...(occurredAt === '' ? {} : { occurredAt: instantOf(installationTimeZone.value, occurredAt).toISOString() }),
  };
}

export type BookingType = BookingTypeResponse['bookingType'];

export interface BookingHead {
  readonly types: ReferenceList<BookingTypeResponse>;
  /** The booking type has a key type; without one no key is asked for. */
  readonly hasKeys: ComputedRef<boolean>;
  /** FM-BK-4: the booking is refused without a key. */
  readonly keyRequired: ComputedRef<boolean>;
  readonly keys: ComputedRef<readonly ChoiceOption[]>;
  /** FM-P-6: the key the first stock of a new product gets when none is chosen, and whether it still can; only for the types it is booked as. */
  readonly initialStockKey: ComputedRef<BookingTypeResponse['initialStockKey']>;
}

const loadBookingTypes = async (signal: AbortSignal): Promise<BookingTypeResponse[]> =>
  (await call(api.listBookingTypes({ signal }))).content;

/**
 * FM-BK-4, FM-K: the keys of a booking type, which may change (a getter); `propose` gets the default key, whenever the keys have
 * been read. Without it none is proposed: the server chooses where none is sent (FM-P-6).
 */
export function useBookingHead(type: MaybeRefOrGetter<BookingType>, propose: (keyId: string) => void = () => undefined): BookingHead {
  const types = useReferenceList(loadBookingTypes);
  const setup = computed(() => types.records.value?.find(({ bookingType }) => bookingType === toValue(type)));
  watch(setup, (read) => {
    if (read !== undefined) {
      propose(String(read.keys.find(({ isDefault }) => isDefault)?.id ?? ''));
    }
  });
  return {
    types,
    hasKeys: computed(() => setup.value?.keyType !== undefined),
    keyRequired: computed(() => setup.value?.required === true),
    keys: computed(() => (setup.value?.keys ?? []).map(({ id, name }) => ({ value: String(id), label: name }))),
    initialStockKey: computed(() => setup.value?.initialStockKey),
  };
}
