import { computed, ref, shallowRef, type ComputedRef, type Ref, type ShallowRef } from 'vue';
import {
  api, call, ErrorCode, isApiError, requestTimeout, type ApiError, type ProductPatchRequest,
} from '@/api';
import { confirm, type ConfirmationRequest } from '@/shared/composables/confirmation';
import { isAnswerLost, isRefusal, readAgainAfterLostAnswer } from '@/shared/composables/lostAnswer';
import { serverFieldMessage, type StoredFieldMessage, type StoredText } from '@/shared/form';
import { toApiNumber } from '@/shared/format';
import { textKey, useText, type TextKey } from '@/shared/i18n';
import { loadAllPages } from '@/shared/list';
import type { CellRef, GridEdits, GridValue, RowState } from '@/shared/list/grid';
import { listOf, type ChoiceLists } from './productChoices';
import { REFERENCE_FIELDS } from './productForm';
import { loadProduct, type Product } from './productsApi';

/** FM-P-7: the most products of one request, which is one transaction. */
export const MAX_PRODUCTS = 500;
/** Hundreds of products are checked and written at once. */
const SAVE_TIMEOUT_MS = 120_000;
/** Up to this many products are read one by one, more through the list. */
const SINGLE_READS = 10;
const NOT_FOUND = 404;

export interface SavedWarnings {
  product: Product;
  codes: NonNullable<NonNullable<Product['nutrition']>['warnings']>;
}

export type SaveOutcome =
  | { kind: 'saved'; products: number; left: number; warnings: readonly SavedWarnings[] }
  /** Nothing was saved. `stepwise`: the server found it, and may find more once this is corrected. */
  | { kind: 'refused'; reasons: readonly StoredText[]; stepwise: boolean;
    /**
     * Products were changed, and the table shows their state now: by `others`, or, since a save got no answer, nobody
     * knows by whom (`unknown`).
     */
    outdated?: 'others' | 'unknown';
    /** Products that were changed and whose current state could not be read; what else was refused. */
    unread?: { ids: readonly number[]; others: readonly StoredText[] } };

const IDS: ReadonlySet<string> = new Set(REFERENCE_FIELDS);
const TEXTS: ReadonlySet<string> = new Set(['description', 'labelText']);
const ENUMS: ReadonlySet<string> = new Set(['kind', 'dueType', 'chillMode']);
const NUTRITION = 'nutrition.';

function patchValue(key: string, value: GridValue): unknown {
  if (Array.isArray(value)) {
    return value.map(Number);
  }
  if (typeof value !== 'string' || ENUMS.has(key)) {
    return value;
  }
  if (key === 'name') {
    return value.trim();
  }
  if (TEXTS.has(key)) {
    return value.trim() || null;
  }
  return IDS.has(key) ? (value === '' ? null : Number(value)) : toApiNumber(value);
}

/** FM-P-7: only what was changed is sent, a nutrition table value by value; `null` empties. */
export function patchOf({ row, changes }: Pick<RowState<Product>, 'row' | 'changes'>): ProductPatchRequest {
  const own = [...changes].filter(([key]) => !key.startsWith(NUTRITION));
  const nutrition = [...changes].filter(([key]) => key.startsWith(NUTRITION))
    .map(([key, value]) => [key.substring(NUTRITION.length), patchValue(key, value)]);
  return {
    id: row.id, version: row.version,
    ...Object.fromEntries(own.map(([key, value]) => [key, patchValue(key, value)])),
    ...(nutrition.length === 0 ? {} : { nutrition: Object.fromEntries(nutrition) }),
  };
}

/** The newest state of products; those missing were deleted. The API has no way to ask for several by their ids. */
async function readCurrent(ids: readonly number[]): Promise<{ products: Product[]; gone: number[] }> {
  const wanted = new Set(ids);
  const listed = ids.length <= SINGLE_READS ? [] : (await loadAllPages((paging) => call(api.listProducts({
    query: { ...paging, sort: ['id,asc'] } })))).filter(({ id }) => wanted.has(id));
  const found = new Set(listed.map(({ id }) => id));
  const rest = await Promise.all(ids.filter((id) => !found.has(id)).map(async (id) => {
    try {
      return await loadProduct(id);
    } catch (error) {
      if (isApiError(error) && error.status === NOT_FOUND) {
        return id;
      }
      throw error;
    }
  }));
  return { products: [...listed, ...rest.filter((entry) => typeof entry !== 'number')],
    gone: rest.filter((entry) => typeof entry === 'number') };
}

const ENTRY = /^products\[(\d+)\]\.([^[]+)/;

interface Refusal {
  cells: (CellRef & { message: StoredFieldMessage })[];
  /** Products someone else has changed or deleted. */
  stale: number[];
  /** What belongs to no cell. */
  others: StoredText[];
}

function refusalOf(error: ApiError, sent: readonly Product[], language: string, fields: ReadonlySet<string>): Refusal {
  const refusal: Refusal = { cells: [], stale: [], others: [] };
  for (const fieldError of error.fieldErrors) {
    const [, index = '', field = ''] = ENTRY.exec(fieldError.field) ?? [];
    const product = sent[Number(index)];
    const message = serverFieldMessage(fieldError, language);
    if (product !== undefined && index !== '' && (field === 'id' || field === 'version')) {
      refusal.stale.push(product.id);
    } else if (product !== undefined && index !== '' && fields.has(field)) {
      refusal.cells.push({ row: product.id, column: field, message });
    } else {
      refusal.others.push(message);
    }
  }
  return refusal;
}

export interface BulkSave {
  readonly busy: Readonly<Ref<boolean>>;
  readonly outcome: ShallowRef<SaveOutcome | undefined>;
  /** The save running now, for `trackUnsavedChanges`. */
  running: () => Promise<unknown> | undefined;
  save(): Promise<void>;
  /** Reads the products again that could not be read after a conflict. */
  readUnread(): Promise<void>;
  readonly unsavable: ComputedRef<boolean>;
}

/**
 * W06.4, FM-P-7: saves the open changes in one transaction. A refusal changes nothing: its messages go to their cells,
 * products someone else has changed are read again and keep the input on top of their newest state.
 */
export function useBulkSave(edits: GridEdits<Product>, fields: ReadonlySet<string>, lists: ChoiceLists): BulkSave {
  const { locale } = useText();
  const busy = ref(false);
  const outcome = shallowRef<SaveOutcome>();
  let running: Promise<unknown> | undefined;
  const unsavable = computed(() => edits.changed.value.some(({ invalid, gone }) => invalid || gone));

  /** Returns how many of them nobody else need have changed: a save of the user that got no answer may have. */
  async function readAgain(ids: readonly number[]): Promise<number> {
    const { products, gone } = await readCurrent(ids);
    const perhapsOwn = products.filter((product) => edits.mayBeOwnSave(product)).length;
    edits.rebase(products);
    edits.markGone(gone);
    void lists.parents.refresh(); // which products can be a parent may have changed with them
    return perhapsOwn;
  }

  /** Nobody knows whether the save went through: a product that has all of its changes now was saved. */
  async function readAfterLostAnswer(ids: readonly number[]): Promise<void> {
    await readAgain(ids);
    const open = new Set(edits.changed.value.map(({ row }) => row.id));
    edits.accept(ids.filter((id) => !open.has(id)).map((id) => edits.rowOf(id)).filter((row) => row !== undefined));
  }

  /** Says what a conflict means now; the failure to read belongs to it, or nothing would say that nothing was saved. */
  async function conflictWith(ids: readonly number[], others: readonly StoredText[]): Promise<SaveOutcome> {
    const reasons = (perhapsOwn: number, theirs: TextKey, unknown: TextKey): StoredText[] => [
      ...perhapsOwn === ids.length ? [] : [{ key: theirs, args: [{ number: ids.length - perhapsOwn }] }],
      ...perhapsOwn === 0 ? [] : [{ key: unknown, args: [{ number: perhapsOwn }] }], ...others];
    try {
      const perhapsOwn = await readAgain(ids);
      return { kind: 'refused', stepwise: true, outdated: perhapsOwn === ids.length ? 'unknown' : 'others',
        reasons: reasons(perhapsOwn, textKey('web.products.bulk.conflict'), textKey('web.products.bulk.conflictUnsure')) };
    } catch (error) {
      if (!isApiError(error)) {
        throw error;
      }
      return { kind: 'refused', stepwise: false, unread: { ids, others },
        reasons: reasons(ids.filter((id) => edits.isUnanswered(id)).length, textKey('web.products.bulk.conflictUnread'),
          textKey('web.products.bulk.conflictUnreadUnsure')) };
    }
  }

  async function refused(error: ApiError, sent: readonly Product[], language: string): Promise<void> {
    const { cells, stale, others } = refusalOf(error, sent, language, fields);
    edits.answered(cells);
    new Set(cells.map(({ column }) => listOf(column)).filter((name) => name !== undefined))
      .forEach((name) => void lists[name].refresh());
    const outdated = stale.length === 0 && error.fieldErrors.length === 0
      && error.code === ErrorCode.CONCURRENT_MODIFICATION ? sent.map(({ id }) => id) : stale;
    outcome.value = outdated.length > 0 ? await conflictWith(outdated, others)
      : { kind: 'refused', stepwise: true,
        reasons: error.fieldErrors.length === 0 ? [{ text: error.detail, language }] : others };
  }

  function saved(sent: readonly RowState<Product>[], products: readonly Product[]): void {
    edits.accept(products);
    const withNutrition = new Set(sent.filter(({ changes }) => [...changes.keys()]
      .some((key) => key.startsWith(NUTRITION))).map(({ row }) => row.id));
    if (sent.some(({ changes }) => ['name', 'active', 'parentProductId'].some((key) => changes.has(key)))) {
      void lists.parents.refresh();
    }
    outcome.value = { kind: 'saved', products: products.length, left: edits.changed.value.length,
      warnings: products.filter(({ id }) => withNutrition.has(id))
        .map((product) => ({ product, codes: product.nutrition?.warnings ?? [] }))
        .filter(({ codes }) => codes.length > 0) };
  }

  async function send(states: readonly RowState<Product>[]): Promise<void> {
    const language = locale.value;
    const rows = states.map(({ row }) => row);
    try {
      const { products } = await call(api.patchProducts({ body: { products: states.map(patchOf) },
        headers: requestTimeout(SAVE_TIMEOUT_MS) }));
      saved(states, products);
    } catch (error) {
      if (isRefusal(error) && error.code !== ErrorCode.FORBIDDEN) {
        await refused(error, rows, language);
        return;
      }
      if (isAnswerLost(error)) {
        edits.unanswered(states);
      }
      readAgainAfterLostAnswer(error, () => readAfterLostAnswer(rows.map(({ id }) => id)));
      throw error;
    }
  }

  /** Whose values are at stake: those of others, and those of which nobody knows since a save got no answer. */
  function overwriteQuestion(overwritten: number, unsure: number, all: number): Pick<ConfirmationRequest, 'title' | 'message' | 'args'> {
    const title = overwritten === unsure ? textKey('web.products.bulk.overwrite.unsureTitle') : textKey('web.products.bulk.overwrite.title');
    const theirs = { number: overwritten - unsure };
    const steps = [{ number: edits.conflictCount.value }, { number: MAX_PRODUCTS }, { number: all }];
    if (all > MAX_PRODUCTS) {
      return unsure === 0 ? { title, message: textKey('web.products.bulk.overwrite.messageFirst'), args: [theirs, ...steps] }
        : { title, message: textKey('web.products.bulk.overwrite.unsureFirst'), args: [theirs, ...steps, { number: unsure }] };
    }
    return unsure === 0 ? { title, message: textKey('web.products.bulk.overwrite.message'), args: [theirs] }
      : theirs.number === 0 ? { title, message: textKey('web.products.bulk.overwrite.unsure'), args: [{ number: unsure }] }
        : { title, message: textKey('web.products.bulk.overwrite.both'), args: [theirs, { number: unsure }] };
  }

  /** What the user must know before a save that goes through: whose values it overwrites, and how much it saves. */
  async function mayStart(states: readonly RowState<Product>[], all: number): Promise<boolean> {
    const overwritten = states.reduce((sum, { conflicts }) => sum + conflicts.size, 0);
    const unsure = states.reduce((sum, { doubts }) => sum + doubts.size, 0);
    return (overwritten === 0 || await confirm({
      ...overwriteQuestion(overwritten, unsure, all),
      confirm: textKey('web.products.bulk.overwrite.confirm'),
      cancel: textKey('web.form.keepEditing'), destructive: true,
    })) && (all <= MAX_PRODUCTS || await confirm({
      title: textKey('web.products.bulk.tooMany.title'), message: textKey('web.products.bulk.tooMany.message'),
      args: [{ number: all }, { number: MAX_PRODUCTS }],
      confirm: textKey('web.products.bulk.tooMany.confirm'), cancel: textKey('web.form.keepEditing'),
    }));
  }

  return {
    busy,
    outcome,
    unsavable,
    async readUnread() {
      const now = outcome.value;
      if (busy.value || now?.kind !== 'refused' || now.unread === undefined) {
        return;
      }
      busy.value = true;
      try {
        outcome.value = await conflictWith(now.unread.ids, now.unread.others);
      } finally {
        busy.value = false;
      }
    },
    running: () => running,
    async save() {
      if (busy.value) {
        return;
      }
      const states = edits.changed.value;
      if (unsavable.value) {
        outcome.value = { kind: 'refused', stepwise: false, reasons: [{ key: textKey('web.products.bulk.invalid') }] };
        return;
      }
      const first = states.slice(0, MAX_PRODUCTS);
      if (states.length === 0 || !await mayStart(first, states.length)) {
        return; // what the last save said still holds
      }
      outcome.value = undefined;
      busy.value = true;
      running = send(first);
      try {
        await running;
      } finally {
        running = undefined;
        busy.value = false;
      }
    },
  };
}
