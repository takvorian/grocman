import { computed, onScopeDispose, readonly, ref, shallowRef, type ComputedRef, type Ref, type ShallowRef } from 'vue';
import { ErrorCode, isApiError, type ApiError, type UnitResponse } from '@/api';
import { serverFieldMessage, type StoredFieldMessage, type StoredText } from '@/shared/form';
import { useFormat } from '@/shared/format';
import { textKey, useText } from '@/shared/i18n';
import type { ReferenceList } from '@/shared/record';
import {
  defaultPeriod, firstDay, periodQuery, rangeProblems, type PricePeriod, type PriceRange,
} from './pricePeriod';
import { loadPriceHistory, type PriceHistory, type PriceHistoryEntry } from './pricesApi';
import { arePricesTooSmall, findLargerUnit } from './priceUnit';
import { CONVERSION_NOT_FOUND } from './productConversionsApi';
import { loadSettings, type Product } from './productsApi';

const CLIENT_ERROR_MIN = 400;
const CLIENT_ERROR_MAX = 499;

export type PriceStore = NonNullable<PriceHistoryEntry['entry']['store']>;

/** The fields above the history whose value the server can refuse. */
export type PriceHistoryField = 'from' | 'to' | 'unit';

export interface PriceHistoryState {
  /**
   * What was read last, for the choices made then; `undefined` before the first answer, after a failure and while the
   * period entered is none.
   */
  readonly history: Readonly<ShallowRef<PriceHistory | undefined>>;
  /** The days it was asked for; an absent one is open. */
  readonly shownPeriod: Readonly<ShallowRef<{ from?: string | undefined; to?: string | undefined }>>;
  readonly loading: Readonly<Ref<boolean>>;
  /** `undefined` until the setting is read. */
  readonly period: Readonly<Ref<PricePeriod | undefined>>;
  readonly range: Readonly<Ref<Readonly<PriceRange>>>;
  /**
   * The id of the unit; `''`: the stock unit. Until the user chooses one, prices too small to be told apart in the stock
   * unit are shown in one 1,000 times as large, if there is one: decided once, with the first prices that count.
   */
  readonly unitId: Readonly<Ref<string>>;
  /** The id of the store; `''`: all. */
  readonly storeId: Readonly<Ref<string>>;
  /** Every store seen so far, in the order it was first seen: its place decides how its line looks. */
  readonly stores: Readonly<ShallowRef<readonly PriceStore[]>>;
  readonly fieldMessages: ComputedRef<Record<PriceHistoryField, readonly StoredFieldMessage[]>>;
  /** Why the history could not be read, unless a field says it. */
  readonly failure: ComputedRef<StoredText | undefined>;
  choosePeriod(period: PricePeriod): void;
  enterRange(range: PriceRange): void;
  chooseUnit(id: string): void;
  chooseStore(id: string): void;
  /** Reads the history (again); the latest reading counts. */
  load(): Promise<void>;
  /** The entries, once the readings running now are done; none when they failed. */
  entries(): Promise<readonly PriceHistoryEntry[]>;
}

/**
 * W04.9, FM-PR-6: the price history of a product with the choices that decide what is read. Chart, key figures and table
 * show this one answer, so they never tell different things.
 */
export function usePriceHistory(product: () => Product, units: ReferenceList<UnitResponse>): PriceHistoryState {
  const format = useFormat();
  const { locale } = useText();
  const history = shallowRef<PriceHistory>();
  const shownPeriod = shallowRef<{ from?: string | undefined; to?: string | undefined }>({});
  const loading = ref(true);
  const period = ref<PricePeriod>();
  const range = ref<PriceRange>({ from: '', to: '' });
  const unitId = ref('');
  const storeId = ref('');
  let isUnitDecided = false;
  const stores = shallowRef<readonly PriceStore[]>([]);
  const refusal = shallowRef<{ error: ApiError; language: string }>();
  /** Of the settings; a reading of the history does not end it. */
  const closed = new AbortController();
  let running = new AbortController();
  let latest: Promise<void> = Promise.resolve();
  onScopeDispose(() => {
    closed.abort();
    running.abort();
  });

  const problems = computed(() => (period.value === 'CUSTOM' ? rangeProblems(range.value) : { from: [], to: [] }));
  const isRangeValid = (): boolean => problems.value.from.length + problems.value.to.length === 0;

  function nameStores(entries: readonly PriceHistoryEntry[]): void {
    const known = new Map(stores.value.map((store) => [store.id, store]));
    entries.forEach(({ entry: { store } }) => store !== undefined && known.set(store.id, store));
    stores.value = [...known.values()];
  }

  /** The same history in a larger unit, if the prices need it; when there is none, or it fails, the stock unit stays. */
  async function inLargerUnit(answer: PriceHistory, ask: (unit: string) => Promise<PriceHistory>, signal: AbortSignal):
    Promise<PriceHistory | undefined> {
    if (isUnitDecided || !arePricesTooSmall(answer)) {
      return undefined;
    }
    try {
      if (units.records.value === undefined) {
        await units.load();
      }
      const larger = await findLargerUnit(units.records.value ?? [], answer.unit.id, signal);
      return larger === undefined ? undefined : await ask(String(larger.id));
    } catch (error) {
      if (!isApiError(error)) {
        throw error;
      }
      return undefined;
    }
  }

  async function read(chosen: PricePeriod, current: AbortController): Promise<void> {
    const language = locale.value;
    const today = format.today();
    try {
      const query = { ...periodQuery(chosen, range.value, today),
        storeId: storeId.value === '' ? undefined : Number(storeId.value) };
      const ask = (unit: string) => loadPriceHistory(product().id, { ...query, unit: unit || undefined }, current.signal);
      const first = await ask(unitId.value);
      const larger = await inLargerUnit(first, ask, current.signal);
      const answer = larger ?? first;
      if (current === running) {
        isUnitDecided ||= answer.statistics !== undefined;
        unitId.value = larger === undefined ? unitId.value : String(larger.unit.id);
        nameStores(answer.entries);
        shownPeriod.value = { from: firstDay(chosen, range.value, today),
          to: chosen === 'CUSTOM' && range.value.to !== '' ? range.value.to : today };
        history.value = answer;
        refusal.value = undefined;
      }
    } catch (error) {
      if (!isApiError(error)) {
        throw error;
      }
      if (current === running && error.code !== ErrorCode.ABORTED) {
        history.value = undefined;
        refusal.value = { error, language };
      }
    } finally {
      if (current === running) {
        loading.value = false;
      }
    }
  }

  function load(): Promise<void> {
    if (period.value !== undefined) { // else `start` reads it in a moment
      running.abort();
      running = new AbortController();
      if (!isRangeValid()) { // what was shown belongs to other days than the fields name
        history.value = undefined;
        refusal.value = undefined;
        loading.value = false;
        latest = Promise.resolve();
        return latest;
      }
      loading.value = true;
      latest = read(period.value, running);
    }
    return latest;
  }

  /** The period of the setting is only the default: when it cannot be read, the shipped one is as good. */
  async function start(): Promise<void> {
    const settings = await loadSettings(closed.signal).catch((error: unknown) => {
      if (!isApiError(error)) {
        throw error;
      }
      return [];
    });
    if (period.value === undefined && !closed.signal.aborted) {
      period.value = defaultPeriod(settings);
      await load();
    }
  }
  latest = start();

  function change(set: () => void): void {
    set();
    void load();
  }

  const fieldMessages = computed(() => {
    const refused = (field: PriceHistoryField): StoredFieldMessage[] => (refusal.value?.error.errorsOf(field) ?? [])
      .map((error) => serverFieldMessage(error, refusal.value?.language ?? ''));
    const noConversion: StoredFieldMessage[] = refusal.value?.error.code === CONVERSION_NOT_FOUND
      ? [{ code: CONVERSION_NOT_FOUND, key: textKey('web.products.prices.noConversion'), args: [product().stockUnit.name] }] : [];
    return { from: [...problems.value.from, ...refused('from')], to: [...problems.value.to, ...refused('to')],
      unit: [...refused('unit'), ...noConversion] };
  });

  return {
    history, shownPeriod, loading: readonly(loading), period: readonly(period), range: readonly(range),
    unitId: readonly(unitId), storeId: readonly(storeId), stores, fieldMessages,
    failure: computed(() => {
      if (refusal.value === undefined || Object.values(fieldMessages.value).some((messages) => messages.length > 0)) {
        return undefined;
      }
      const { error, language } = refusal.value;
      return error.status >= CLIENT_ERROR_MIN && error.status <= CLIENT_ERROR_MAX && error.detail !== ''
        ? { text: error.detail, language } : { key: textKey('web.products.prices.failed') };
    }),
    choosePeriod: (chosen) => change(() => {
      if (chosen === 'CUSTOM') { // starts with the days shown
        range.value = { from: shownPeriod.value.from ?? '', to: shownPeriod.value.to ?? '' };
      }
      period.value = chosen;
    }),
    enterRange: (entered) => change(() => {
      range.value = entered;
    }),
    chooseUnit: (id) => change(() => {
      unitId.value = id;
      isUnitDecided = true;
    }),
    chooseStore: (id) => change(() => {
      storeId.value = id;
    }),
    load,
    async entries() {
      let awaited: Promise<void>;
      do {
        awaited = latest;
        await awaited.catch(() => undefined); // whoever started it handles its failure
      } while (awaited !== latest);
      return history.value?.entries ?? [];
    },
  };
}
