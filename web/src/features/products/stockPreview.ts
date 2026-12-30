import { computed, shallowReadonly, shallowRef, type ComputedRef, type ShallowRef } from 'vue';
import {
  ApiError, ErrorCode, api, call, isApiError, type InitialStockPreviewLineResponse, type InitialStockPreviewResponse,
  type ProductCreateRequest, type UnitRef,
} from '@/api';
import {
  isEmptied, isEntered, useBookingPreview, useProposals, type BookingNotice, type BookingPreview, type ProposalTarget, type Proposals,
} from '@/shared/booking/form';
import type { Form, StoredText } from '@/shared/form';
import type { FormRows } from '@/shared/form/useForm';
import { rulePathOf, valueAt } from '@/shared/form/paths';
import { textKey } from '@/shared/i18n';
import { CREATION_LABELS, previewBody, type CreationForm } from './creationForm';
import { PROPOSED_STOCK_FIELDS, STOCK_KEY, stockLineAt, stockProposals, type InitialStockLine } from './initialStock';
import { isTaken } from './creationRequest';
import type { Product } from './productsApi';

/** The answer with the lines it is about: these come and go while the server is asked. */
interface PreviewedCreation {
  readonly keys: readonly number[];
  /** The kind of booking it was asked for. */
  readonly type: CreationForm['initialStockBooking']['type'];
  readonly units: readonly UnitRef[];
  /** Of the package of the barcode entered; without one those of no package. */
  readonly packageUnits: readonly UnitRef[];
  readonly stock: InitialStockPreviewResponse | undefined;
}

/** Why a press saved nothing: `reason` as in a booking form, `fields` as they are called on the page. */
export interface StockNotice {
  readonly reason: BookingNotice['reason'];
  readonly fields: readonly StoredText[];
}

export interface StockPreviewOptions {
  form: Form<CreationForm, Product>;
  rows: FormRows<InitialStockLine>;
  /** The product is complete enough for the server to be asked, and it can take stock. */
  isComplete: () => boolean;
  /** The form would only repeat a creation whose answer was lost: until that is settled it stays as it is. */
  isRepeat: () => boolean;
  /** Nobody knows whether a creation without an answer has arrived: then a name that is taken may be its own. */
  isUndecided: () => boolean;
  /** The confirmations asked for but not given. */
  unconfirmed: () => readonly string[];
}

export interface StockPreview {
  readonly preview: BookingPreview<PreviewedCreation>;
  readonly proposals: Proposals;
  /** What the server said last about a line, also about an input before. */
  answered(key: number): InitialStockPreviewLineResponse | undefined;
  readonly stock: ComputedRef<InitialStockPreviewResponse | undefined>;
  /** What the server said last for the kind of booking chosen now. */
  readonly head: ComputedRef<InitialStockPreviewResponse | undefined>;
  isOpen(): boolean;
  /**
   * W05.4, D66: between the press and the request: whether the page shows what would be booked. If not, `notice` says why nothing is
   * saved. Throws what the server refuses.
   */
  isSeen(): Promise<boolean>;
  /**
   * The product as it is entered now is being created, or was: what the page shows stays as it is until something else is entered. The
   * server would refuse every further question, because the name is taken by the product itself.
   */
  hold(): void;
  /** It was not created. */
  release(): void;
  readonly notice: Readonly<ShallowRef<StockNotice | undefined>>;
  dismissNotice(): void;
}

/**
 * W05.4, D66: what the server would book as the first stock of the product as it is entered now, and its proposals in the fields without
 * input, by the rule of the booking forms (`useProposals`). The creation is no booking form (it has no `Idempotency-Key`, and its
 * request makes a product), so what `useProposals` needs of one is here: when a proposal may go in, and the check at the press.
 */
export function useStockPreview({ form, rows, isComplete, isRepeat, isUndecided, unconfirmed }: StockPreviewOptions): StockPreview {
  const keysNow = (): number[] => rows.items.map((_line, index) => rows.key(index));
  const isInput = (path: string): boolean => isEntered(form, path);
  /** The unit beside an amount stays, whoever put it there: 3 packages must not turn into 3 g because the product has changed. */
  const isKept = (path: string): boolean => /\.unit$/.test(path) && valueAt(form.values, path.replace(/unit$/, 'amount')) !== '';
  /** Why the server refused the last question, where only a press may say it. */
  let taken: ApiError | undefined;
  /** The input that was sent to create the product. */
  let held: string | undefined;
  const isHeld = (): boolean => held === JSON.stringify(form.values);
  async function ask(body: ProductCreateRequest, signal: AbortSignal): Promise<Omit<PreviewedCreation, 'keys' | 'type'>> {
    taken = undefined;
    try {
      const { units, barcodes: [ofPackage], initialStock } = await call(api.previewProduct({ body, signal }));
      return { units, packageUnits: ofPackage?.units ?? units, stock: initialStock };
    } catch (error) {
      if (isUndecided() && isTaken(error)) {
        taken = error;
        throw ApiError.aborted(); // it may be its own: the next press finds that out before anything is said
      }
      throw error;
    }
  }
  /** What the page shows, in place of an answer that comes too late. */
  function shown(): PreviewedCreation {
    const answer = preview.value.value;
    if (answer === undefined) {
      throw ApiError.aborted();
    }
    return answer;
  }
  const preview = useBookingPreview<PreviewedCreation>({
    subject: () => (rows.items.length > 0 && isComplete() ? 'product' : undefined),
    input: () => JSON.stringify([keysNow(), previewBody(form.values, isInput)]), // a unit kept is one the server proposed itself
    async read(signal) {
      if (isHeld()) {
        return shown();
      }
      const [keys, { type }] = [keysNow(), form.values.initialStockBooking];
      const answered = await ask(previewBody(form.values, (path) => isInput(path) || isKept(path)), signal).catch((error: unknown) => {
        if (isHeld() && isApiError(error)) {
          return undefined;
        }
        throw error;
      });
      return answered === undefined || isHeld() ? shown() : { keys, type, ...answered };
    },
  });
  const stock = computed(() => preview.value.value?.stock);
  const head = computed(() => (preview.value.value?.type === form.values.initialStockBooking.type ? stock.value : undefined));

  const checks: Parameters<ProposalTarget<CreationForm>['beforeSending']>[0][] = [];
  const isOpen = (): boolean => !form.busy.value && !isRepeat();
  const target: ProposalTarget<CreationForm> = { form, isOpen,
    propose: (path, value) => form.propose(path, value), beforeSending: (check) => checks.push(check) };
  /** With stock there is always something the page must have shown: that nothing could be asked is no reason to book unseen. */
  const checked = { ...preview, async answer(): ReturnType<typeof preview.answer> {
    const answer = await preview.answer();
    return answer.state === 'none' && rows.items.length > 0 ? { state: 'failed' } : answer;
  } };
  const proposals = useProposals<CreationForm, PreviewedCreation>(target, checked, {
    // an answer counts only while the lines are those it was asked about: their keys are part of `input`
    proposed: ({ stock: planned }) => (planned === undefined ? [] : [
      ...planned.lines.flatMap((line, index) => stockProposals(index, line, isEmptied(form, stockLineAt(index, 'dueDate')))),
      { path: STOCK_KEY, value: planned.key === undefined ? '' : String(planned.key.id) }]),
    fields: () => (rows.items.length === 0 ? [] : [STOCK_KEY]).concat(rows.items.flatMap((_line, index) => PROPOSED_STOCK_FIELDS
      .filter((field) => field !== 'dueDate' || !form.values.neverExpires).map((field) => stockLineAt(index, field)))),
    demanded: unconfirmed,
    // the days stand on the page only as text
    mustBeSeen: (answer) => (answer.stock?.lines ?? []).some(({ openedOn, frozenOn }) => openedOn !== undefined || frozenOn !== undefined),
  });

  const notice = shallowRef<StockNotice>();
  const nameOf = (path: string): StoredText[] => {
    const label = CREATION_LABELS[rulePathOf(path)];
    const [, index] = /\[(\d+)\]/.exec(path) ?? [];
    return label === undefined ? [] : [index === undefined || rows.items.length < 2 ? { key: label }
      : { key: textKey('web.booking.form.fieldOfLine'), args: [{ number: Number(index) + 1 }, { key: label }] }];
  };
  return {
    preview, proposals, stock, head, isOpen,
    answered(key) {
      const answer = preview.value.value;
      return answer?.stock?.lines[answer.keys.indexOf(key)];
    },
    async isSeen() {
      notice.value = undefined;
      const pressed = JSON.stringify(form.values);
      for (const check of checks) {
        const found = await check().catch((error: unknown) => {
          throw taken !== undefined && isApiError(error, ErrorCode.ABORTED) ? taken : error;
        });
        if (found !== undefined) {
          notice.value = { reason: found.reason, fields: found.fields.flatMap(nameOf) };
          return false;
        }
      }
      if (rows.items.length > 0 && JSON.stringify(form.values) !== pressed) { // a choice in a list the browser had open
        notice.value = { reason: 'unchecked', fields: [] };
        return false;
      }
      return true;
    },
    hold() {
      held = JSON.stringify(form.values);
    },
    release() {
      held = undefined;
    },
    notice: shallowReadonly(notice),
    dismissNotice() {
      notice.value = undefined;
    },
  };
}
