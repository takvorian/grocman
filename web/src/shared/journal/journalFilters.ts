import { watch } from 'vue';
import type { PageAccess } from '@/shared/composables/pageAccess';
import { dayRangeInstants, installationTimeZone } from '@/shared/format';
import { enumKey, textKey, useText } from '@/shared/i18n';
import { BOOKING_SOURCES, BOOKING_TYPES } from '@/shared/i18n/dynamicKeys';
import {
  choiceFilter, dateRangeFilter, multiChoiceFilter, recordFilter, type FilterDefinitions, type FilterValues,
} from '@/shared/list';
import { useCombinedFailure, useReferenceList } from '@/shared/record';
import type { ChoiceOption } from '@/shared/ui';
import { findProducts, loadBookingKeys, loadLocations, loadUsers, nameOfProduct } from './journalApi';

/**
 * W21.3: what to do with reversed bookings. The sums count neither them nor their reversals, so both go together: what is left
 * then is exactly what the sums are about.
 */
const REVERSALS = {
  hidden: { reversed: false, reversal: false },
  reversed: { reversed: true },
  reversals: { reversal: true },
} as const;
type Reversals = keyof typeof REVERSALS;
const REVERSAL_LABELS: Readonly<Record<Reversals, ReturnType<typeof textKey>>> = {
  hidden: textKey('web.journal.reversals.hidden'), reversed: textKey('web.journal.reversals.onlyReversed'),
  reversals: textKey('web.journal.reversals.onlyReversals'),
};
const isReversals = (value: string): value is Reversals => Object.hasOwn(REVERSALS, value);

const LABELS = {
  key: textKey('web.journal.key'), location: textKey('web.journal.location'), user: textKey('web.journal.user'),
};

/** W04.6: what links from other pages call the filters by these records; every other filter is called by its key. */
export const ADDRESS_NAMES = { product: 'productId', location: 'locationId' } as const;

/** What the list is about besides its filters: one booking (`?transactionId=`), or one product (W04.6). */
export interface JournalSubject {
  readonly transactionId?: number | undefined;
  readonly productId?: number | undefined;
}

/** W21.1, FM-BK-18. One booking has one time, so there is no period; where the product is fixed it is no filter. */
export function useJournalFilters(access: PageAccess, subject: JournalSubject) {
  const { t } = useText();
  /** Q-SEC-7, D63: what the contract asks for locations and products; without it none can be chosen and nothing is read. */
  const readsRecords = (): boolean => access.holdsAny(['MASTERDATA_READ', 'STOCK_READ']);
  const lists = {
    key: useReferenceList(loadBookingKeys),
    location: useReferenceList(async (signal) => (readsRecords() ? loadLocations(signal) : [])), user: useReferenceList(loadUsers),
  };
  watch(readsRecords, () => void lists.location.refresh());
  const named = (name: string, active: boolean): string => (active ? name : t('web.journal.inactiveChoice', [name]));

  const keyOptions = (): readonly ChoiceOption[] => (lists.key.records.value ?? []).map(({ id, name, keyType, active }) =>
    ({ value: String(id), label: named(t('web.journal.keyChoice', [name, keyType.name]), active) }));
  const locationOptions = (): readonly ChoiceOption[] => (lists.location.records.value ?? [])
    .map(({ id, name, active }) => ({ value: String(id), label: named(name, active) }));
  const userOptions = (): readonly ChoiceOption[] => (lists.user.records.value ?? [])
    .map(({ id, name }) => ({ value: String(id), label: name ?? t('web.journal.deletedUser', [String(id)]) }));

  const filters = {
    period: { ...dateRangeFilter(textKey('web.journal.period')), offered: () => subject.transactionId === undefined },
    type: multiChoiceFilter(textKey('web.journal.type'),
      () => BOOKING_TYPES.map((type) => ({ value: type, label: t(enumKey('BookingType', type)) }))),
    product: { ...recordFilter(textKey('web.journal.product'), { search: findProducts, nameOf: nameOfProduct }),
      choosable: readsRecords,
      offered: () => subject.productId === undefined },
    key: { ...choiceFilter(LABELS.key, keyOptions), complete: () => lists.key.records.value !== undefined },
    location: { ...choiceFilter(LABELS.location, locationOptions), complete: () => lists.location.records.value !== undefined,
      choosable: readsRecords },
    user: { ...choiceFilter(LABELS.user, userOptions), complete: () => lists.user.records.value !== undefined },
    source: choiceFilter(textKey('web.journal.source'),
      () => BOOKING_SOURCES.map((source) => ({ value: source, label: t(enumKey('BookingSource', source)) }))),
    reversals: choiceFilter(textKey('web.journal.reversals.label'),
      () => Object.entries(REVERSAL_LABELS).map(([value, label]) => ({ value, label: t(label) }))),
  } satisfies FilterDefinitions;

  const choices = useCombinedFailure((Object.keys(lists) as (keyof typeof lists)[])
    .map((name) => ({ label: LABELS[name], list: lists[name] })));
  return { filters, choices };
}

/**
 * Rows of the same value stand like the bookings themselves: the latest first, but the first one first where the list is in the order
 * of time. The server would put the first one first everywhere.
 */
export const inLatestFirst = (sort: string[]): string[] =>
  (['occurredAt,asc', 'createdAt,asc'].includes(sort[0] ?? '') ? sort : [...sort, 'id,desc']);

export type JournalFilterValues = FilterValues<ReturnType<typeof useJournalFilters>['filters']>;

const idOf = (value: string): number | undefined => (value === '' ? undefined : Number(value));

/** The filter parameters of the list, its sums and its export: one and the same for all three. */
export function journalParams({ period, type, product, key, location, user, source, reversals }: JournalFilterValues,
  { transactionId, productId }: JournalSubject) {
  const types = BOOKING_TYPES.filter((name) => type.includes(name));
  return {
    ...dayRangeInstants(installationTimeZone.value, period.from, period.to),
    type: types.length === 0 ? undefined : types,
    keyId: idOf(key), productId: productId ?? idOf(product), locationId: idOf(location), userId: idOf(user),
      transactionId,
    source: BOOKING_SOURCES.find((name) => name === source),
    ...(isReversals(reversals) ? REVERSALS[reversals] : {}),
  };
}
export type JournalParams = ReturnType<typeof journalParams>;
