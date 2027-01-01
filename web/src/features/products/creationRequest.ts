import { shallowRef } from 'vue';
import { isApiError, type ApiError, type ProductCreateRequest } from '@/api';
import { useSessionStore } from '@/app/stores/session';
import { isAnswerLost } from '@/shared/composables/lostAnswer';
import { isNotBefore } from '@/shared/composables/recordedSince';
import { sameValues } from '@/shared/form/equality';
import { findBarcode } from './barcodesApi';
import type { Takeover } from './followUps';
import { findProductNamed } from './lookupApi';
import { productBody, productValues } from './productForm';
import { createProduct, type Product } from './productsApi';
import { findStock, hasSameStock, hasStock, type StockOutcome } from './stockOfCreation';

/** A request to create a product, with what follows it. */
interface Sent {
  readonly body: ProductCreateRequest;
  readonly takeover: Takeover | undefined;
  /** By the clock of the browser. */
  readonly sentAt: number;
}

export interface Created {
  readonly product: Product;
  readonly takeover: Takeover | undefined;
  /** An attempt before created it, with other values than those entered now, which were not sent. */
  readonly isEarlier: boolean;
  /**
   * D74: it is there with everything that was sent, but by the clock of the browser it is older than the press: nobody knows who created
   * it. Then nothing is taken for saved (`isEarlier`), and nothing follows it (`takeover`).
   */
  readonly isUncertain?: boolean;
  /** The request it was compared with; absent when no answer was lost. */
  readonly sent?: ProductCreateRequest;
  /** FM-P-6: what became of the stock sent with it; absent when none was. */
  readonly stock?: StockOutcome | undefined;
}

/** What is known of a product an attempt before created. */
export type Earlier = Pick<Created, 'product' | 'takeover' | 'stock' | 'isUncertain' | 'sent'>;

export interface CreationRequest {
  /** What an attempt before without an answer has created, if there was one: asked before anything else is sent. */
  settle(body: ProductCreateRequest, takeover: Takeover | undefined): Promise<Created | undefined>;
  /** Creates the product, once `settle` has answered. */
  send(body: ProductCreateRequest, takeover: Takeover | undefined): Promise<Created>;
  /** Whether the request was sent already without an answer. Reactive. */
  isRepeat(body: () => ProductCreateRequest): boolean;
  /** Whether nobody knows what became of a request sent before: a name that is taken may be its own. Reactive. */
  isUndecided(): boolean;
  /**
   * What an unanswered attempt has created, if the refusal is about a name or a barcode that is taken: that can be its own product, which
   * arrived only after `settle` had asked. Asked before anything is said of the refusal.
   */
  recognise(error: unknown, body: ProductCreateRequest, takeover: Takeover | undefined): Promise<Created | undefined>;
  /** Another product: what became of the last request no longer matters. */
  forget(): void;
}

/** The refusals a product that is there already causes. */
const TAKEN = ['NAME_NOT_UNIQUE', 'BARCODE_NOT_UNIQUE'];
export const isTaken = (error: unknown): error is ApiError => isApiError(error) && TAKEN.includes(error.code);

const UNORDERED: ReadonlySet<string> = new Set(['keyIds']);
export const isSameRequest = (one: ProductCreateRequest, other: ProductCreateRequest): boolean => sameValues(one, other, UNORDERED);

/**
 * Whether the product is what the request asked for; the server adds only the reference of a nutrition table (FM-NU-2). Its
 * stock is looked at apart (`findStock`): it can have been used since.
 */
function isAsSent(product: Product, { nutrition, ...sent }: ProductCreateRequest): boolean {
  const stored = productBody(productValues(product));
  const expected: ProductCreateRequest = { ...sent, barcodes: undefined, useDefaults: undefined, initialStock: undefined,
    initialStockBooking: undefined,
    nutrition: nutrition === undefined ? undefined : { ...nutrition,
      refAmount: nutrition.refAmount ?? stored.nutrition?.refAmount,
      refUnitId: nutrition.refUnitId ?? stored.nutrition?.refUnitId } };
  return sameValues(expected, stored, UNORDERED);
}

/** A product is created with its barcode, of this content, or not at all. */
async function hasBarcode({ id }: Product, { barcodes: [sent] = [] }: ProductCreateRequest): Promise<boolean> {
  if (sent === undefined) {
    return true;
  }
  const found = await findBarcode(sent.barcode);
  return found?.product.id === id && found.amount === sent.amount && found.unit?.id === sent.unitId;
}

/** The product of this name, if it is in every property what was sent. When it was created, and by whom, is judged apart. */
async function findEqual(body: ProductCreateRequest): Promise<Product | undefined> {
  const product = await findProductNamed(body.name);
  return product !== undefined && isAsSent(product, body) && await hasBarcode(product, body) ? product : undefined;
}

/**
 * W05.5: creates a product at most once. The server creates product and barcode together or not at all; when the answer is
 * lost, nobody knows which until the server is asked: that is done before anything else is sent. If the product is not there then, the
 * request can still arrive: a refusal of another one says nothing about it. The uncertainty ends when a product was created, when the
 * page has found its own one, when a name or a barcode is taken and it is not by its own one, or with another product.
 */
export function useCreationRequest(): CreationRequest {
  const session = useSessionStore();
  const lost = shallowRef<Sent>();
  /** Other requests nobody answered, whose product was not there, or not certainly theirs, when the server was asked. */
  const undecided = shallowRef<readonly Sent[]>([]);

  /** An attempt that had not arrived when the server was asked can have created the product since: then its stock was booked. */
  async function stockOf(product: Product, { body, sentAt }: Sent): Promise<StockOutcome> {
    const found = await findStock(product, { body, userId: session.user?.id, sentAt });
    const outcome: StockOutcome = found.is === 'booked' && !undecided.value.every((other) => hasSameStock(other.body, body)) ? { is: 'unknown' } : found;
    return outcome.is === 'unknown' && session.user?.permissions.includes('STOCK_READ') !== true ? { is: 'unseen' } : outcome;
  }

  /**
   * What the request has created. The clocks may differ by more than bookings allow (D52), so an older product is no reason for "not
   * mine", only for "nobody knows".
   */
  async function findOwn(before: Sent, body: ProductCreateRequest, takeover: Takeover | undefined): Promise<Created | undefined> {
    const product = await findEqual(before.body);
    if (product === undefined) {
      return undefined;
    }
    const isUncertain = !isNotBefore(product.createdAt, Math.min(before.sentAt, ...undecided.value.map(({ sentAt }) => sentAt)));
    const isEarlier = isUncertain || !isSameRequest(before.body, body);
    return { product, isEarlier, isUncertain, sent: before.body, takeover: isUncertain ? undefined : isEarlier ? before.takeover : takeover,
      stock: hasStock(before.body) ? await stockOf(product, before) : undefined };
  }

  /** The server was asked about the last request without an answer: that is settled, or it is one of those that can still arrive. */
  function decided(before: Sent, own: Created | undefined): void {
    lost.value = undefined;
    undecided.value = own !== undefined && own.isUncertain !== true ? [] : [...undecided.value, before];
  }

  return {
    isRepeat: (body) => lost.value !== undefined && isSameRequest(lost.value.body, body()),
    isUndecided: () => lost.value !== undefined || undecided.value.length > 0,
    async settle(body, takeover) {
      const before = lost.value;
      if (before === undefined) {
        return undefined;
      }
      const own = await findOwn(before, body, takeover);
      decided(before, own);
      return own;
    },
    async send(body, takeover) {
      const sentAt = Date.now();
      try {
        const product = await createProduct(body);
        undecided.value = [];
        const { initialStockBooking: booking } = product;
        return { product, takeover, isEarlier: false, stock: booking === undefined ? undefined
          : { is: 'booked', transactionId: booking.transactionId } };
      } catch (error) {
        if (!isAnswerLost(error)) {
          throw error; // it says nothing about the requests before
        }
        const sent = { body, takeover, sentAt };
        lost.value = sent;
        const own = await findOwn(sent, body, takeover).catch((failure: unknown) => {
          if (!isApiError(failure)) {
            throw failure;
          }
          return undefined; // the server cannot be reached; the next save asks again
        });
        if (own === undefined) {
          throw error; // it may still be on its way
        }
        decided(sent, own);
        return own;
      }
    },
    async recognise(error, body, takeover) {
      if (!isTaken(error)) {
        return undefined;
      }
      for (const sent of [...undecided.value].reverse()) {
        const own = await findOwn(sent, body, takeover);
        if (own !== undefined) {
          undecided.value = own.isUncertain === true ? undecided.value : [];
          return own;
        }
      }
      undecided.value = [];
      return undefined;
    },
    forget() {
      lost.value = undefined;
      undecided.value = [];
    },
  };
}
