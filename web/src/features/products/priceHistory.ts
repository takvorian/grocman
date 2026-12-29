import { computed, onScopeDispose, readonly, ref, shallowRef, type ComputedRef, type Ref, type ShallowRef } from 'vue';
import { ErrorCode, isApiError, type ApiError, type UnitResponse } from '@/api';
import type { ReadingOptions } from '@/shared/composables/useReading';
import { serverFieldMessage, type StoredFieldMessage, type StoredText } from '@/shared/form';
import { useFormat } from '@/shared/format';
import { textKey, useText } from '@/shared/i18n';
import type { ReferenceList } from '@/shared/record';
import {
  defaultPeriod, firstDay, periodQuery, rangeProblems, type PricePeriod, type PriceRange,
} from './pricePeriod';
import { loadPriceHistory, type PriceHistory, type PriceHistoryEntry } from './pricesApi';
import { arePricesTooSmall, loadLargerUnits, thousandfold } from './priceUnit';
import { CONVERSION_NOT_FOUND } from './productConversionsApi';
import { loadSettings, type Product } from './productsApi';

const CLIENT_ERROR_MIN = 400;
const CLIENT_ERROR_MAX = 499;
const UNPROCESSABLE = 422;

export type PriceStore = NonNullable<PriceHistoryEntry['entry']['store']>;

/** The fields above the history whose value the server can refuse. */
export type PriceHistoryField = 'from' | 'to' | 'unit';

export interface PriceHistoryState {
  /**
   * What was read last, for the choices made then; `undefined` before the first answer, after a failure (not of a reading
   * in the background) and while the period entered is none.
   */
  readonly history: Readonly<ShallowRef<PriceHistory | undefined>>;
  /** While prices of it are too small to be told apart: the units that show them larger. */
  readonly largerUnits: Readonly<ShallowRef<readonly UnitResponse[]>>;
  /** The days it was asked for; an absent one is open. */
  readonly shownPeriod: Readonly<ShallowRef<{ from?: string | undefined; to?: string | undefined }>>;
  readonly loading: Readonly<Ref<boolean>>;
  /** `undefined` until the setting is read. */
  readonly period: Readonly<Ref<PricePeriod | undefined>>;
  readonly range: Readonly<Ref<Readonly<PriceRange>>>;
  /**
   * The id of the unit; `''`: the stock unit. Until the user chooses one, prices too small to be told apart in the stock
   * unit are shown in one 1,000 times as large, if there is one: decided once, with the first prices read.
   */
  readonly unitId: Readonly<Ref<string>>;
  /** The id of the store; `''`: all. */
  readonly storeId: Readonly<Ref<string>>;
  /** Every store seen so far, in the order it was first seen: its place decides how its line looks. */
  readonly stores: Readonly<ShallowRef<readonly PriceStore[]>>;
  readonly fieldMessages: ComputedRef<Record<PriceHistoryField, readonly StoredFieldMessage[]>>;
  /** Why the history could not be read, unless a field says it. */
  readonly failure: ComputedRef<StoredText | undefined>;
  /** What is shown is older than it should be: reading it again in the background failed; until it is read again. */
  readonly outdated: Readonly<Ref<boolean>>;
  choosePeriod(period: PricePeriod): void;
  enterRange(range: PriceRange): void;
  chooseUnit(id: string): void;
  chooseStore(id: string): void;
  /** Reads the history (again); the latest reading counts. In the background as in `useReading`. */
  load(options?: ReadingOptions): Promise<void>;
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
  const largerUnits = shallowRef<readonly UnitResponse[]>([]);
  const shownPeriod = shallowRef<{ from?: string | undefined; to?: string | undefined }>({});
  const loading = ref(true);
  const outdated = ref(false);
  /** Somebody waits for the reading that runs. */
  let isAwaited = true;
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

  /**
   * The history the tab shows, and whether that settles the unit: when a request failed, the next answer in the stock
   * unit decides again; when the larger unit is refused (422), the product does not convert into it.
   */
  async function inTellingUnit(first: PriceHistory, ask: (unit: string) => Promise<PriceHistory>, signal: AbortSignal):
    Promise<{ answer: PriceHistory; settlesUnit: boolean }> {
    if (isUnitDecided || !arePricesTooSmall(first)) {
      return { answer: first, settlesUnit: first.entries.some(({ price }) => price !== undefined) };
    }
    try {
      if (units.records.value === undefined) {
        await units.load();
      }
      const larger = thousandfold(await loadLargerUnits(units.records.value ?? [], first.unit.id, signal));
      return { answer: larger === undefined ? first : await ask(String(larger.id)),
        settlesUnit: units.records.value !== undefined };
    } catch (error) {
      if (!isApiError(error)) {
        throw error;
      }
      return { answer: first, settlesUnit: error.status === UNPROCESSABLE };
    }
  }

  /** For the advice beside prices that are too small; without it when the units cannot be read. */
  async function largerThanShown(answer: PriceHistory, signal: AbortSignal): Promise<UnitResponse[]> {
    try {
      return arePricesTooSmall(answer)
        ? [...(await loadLargerUnits(units.records.value ?? [], answer.unit.id, signal)).keys()] : [];
    } catch (error) {
      if (!isApiError(error)) {
        throw error;
      }
      return [];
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
      const { answer, settlesUnit } = await inTellingUnit(first, ask, current.signal);
      const larger = await largerThanShown(answer, current.signal);
      if (current === running) {
        isUnitDecided ||= settlesUnit;
        unitId.value = answer === first ? unitId.value : String(answer.unit.id);
        largerUnits.value = larger;
        nameStores(answer.entries);
        shownPeriod.value = { from: firstDay(chosen, range.value, today),
          to: chosen === 'CUSTOM' && range.value.to !== '' ? range.value.to : today };
        history.value = answer;
        refusal.value = undefined;
        outdated.value = false;
      }
    } catch (error) {
      if (!isApiError(error)) {
        throw error;
      }
      if (current === running && error.code !== ErrorCode.ABORTED) {
        outdated.value = !isAwaited && history.value !== undefined;
        if (!outdated.value) {
          history.value = undefined;
          refusal.value = { error, language };
        }
      }
    } finally {
      if (current === running) {
        loading.value = false;
      }
    }
  }

  function load({ background = false }: ReadingOptions = {}): Promise<void> {
    if (period.value !== undefined) { // else `start` reads it in a moment
      isAwaited = !background || (loading.value && isAwaited);
      running.abort();
      running = new AbortController();
      if (!isRangeValid()) { // what was shown belongs to other days than the fields name
        history.value = undefined;
        refusal.value = undefined;
        outdated.value = false;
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
    history, largerUnits, shownPeriod, loading: readonly(loading), outdated: readonly(outdated), period: readonly(period), range: readonly(range),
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
