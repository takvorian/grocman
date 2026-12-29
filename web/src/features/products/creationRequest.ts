import { shallowRef } from 'vue';
import { isApiError, type ProductCreateRequest } from '@/api';
import { useSessionStore } from '@/app/stores/session';
import { isAnswerLost } from '@/shared/composables/lostAnswer';
import { sameValues } from '@/shared/form/equality';
import { findBarcode } from './barcodesApi';
import type { Takeover } from './followUps';
import { findProductNamed } from './lookupApi';
import { productBody, productValues } from './productForm';
import { createProduct, type Product } from './productsApi';
import { findStock, hasSameStock, hasStock, isNotBefore, type StockOutcome } from './stockOfCreation';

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
  /** FM-P-6: what became of the stock sent with it; absent when none was. */
  readonly stock?: StockOutcome | undefined;
}

/** What is known of a product an attempt before created. */
export type Earlier = Pick<Created, 'product' | 'takeover' | 'stock'>;

export interface CreationRequest {
  /** What an attempt before without an answer has created, if there was one: asked before anything else is sent. */
  settle(body: ProductCreateRequest, takeover: Takeover | undefined): Promise<Created | undefined>;
  /** Creates the product, once `settle` has answered. */
  send(body: ProductCreateRequest, takeover: Takeover | undefined): Promise<Created>;
  /** Whether the request was sent already without an answer. Reactive. */
  isRepeat(body: () => ProductCreateRequest): boolean;
  /** Whether nobody knows what became of the last request. Reactive. */
  isUndecided(): boolean;
  /** Another product: what became of the last request no longer matters. */
  forget(): void;
}

const UNORDERED: ReadonlySet<string> = new Set(['keyIds']);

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

/**
 * The product a request created whose answer was lost: the one of its name, if it was not there before the press (`since`). Somebody
 * else can have created that one within the tolerance between the clocks, and who created it the server does not say: so it counts
 * only if it is, in every property, what was sent.
 */
async function findCreated(body: ProductCreateRequest, since: number): Promise<Product | undefined> {
  const product = await findProductNamed(body.name);
  return product !== undefined && isNotBefore(product.createdAt, since) && isAsSent(product, body) && await hasBarcode(product, body)
    ? product : undefined;
}

/**
 * W05.5: creates a product at most once. The server creates product and barcode together or not at all; when the answer is
 * lost, nobody knows which until the server is asked. That uncertainty belongs to the request sent: it ends with the next
 * definite answer or with another product. While it lasts, nothing else is sent before the server has said what became of it.
 */
export function useCreationRequest(): CreationRequest {
  const session = useSessionStore();
  const lost = shallowRef<Sent>();
  /** Requests before `lost` that nobody answered and that had not arrived when the server was asked: they may have since. */
  let undecided: Sent[] = [];

  /** An attempt that had not arrived when the server was asked can have created the product since: then its stock was booked. */
  async function stockOf(product: Product, { body, sentAt }: Sent): Promise<StockOutcome> {
    const found = await findStock(product, { body, userId: session.user?.id, sentAt });
    const outcome: StockOutcome = found.is === 'booked' && !undecided.every((other) => hasSameStock(other.body, body)) ? { is: 'unknown' } : found;
    return outcome.is === 'unknown' && session.user?.permissions.includes('STOCK_READ') !== true ? { is: 'unseen' } : outcome;
  }

  async function findLost(before: Sent, body: ProductCreateRequest, takeover: Takeover | undefined): Promise<Created | undefined> {
    const product = await findCreated(before.body, Math.min(before.sentAt, ...undecided.map(({ sentAt }) => sentAt)));
    lost.value = undefined;
    if (product === undefined) {
      return undefined;
    }
    const isEarlier = !sameValues(before.body, body, UNORDERED);
    return { product, takeover: isEarlier ? before.takeover : takeover, isEarlier,
      stock: hasStock(before.body) ? await stockOf(product, before) : undefined };
  }

  return {
    isRepeat: (body) => lost.value !== undefined && sameValues(lost.value.body, body(), UNORDERED),
    isUndecided: () => lost.value !== undefined,
    async settle(body, takeover) {
      const before = lost.value;
      if (before === undefined) {
        return undefined;
      }
      const earlier = await findLost(before, body, takeover);
      if (earlier === undefined) {
        undecided.push(before);
      } else {
        undecided = [];
      }
      return earlier;
    },
    async send(body, takeover) {
      const sentAt = Date.now();
      try {
        const product = await createProduct(body);
        undecided = [];
        const { initialStockBooking: booking } = product;
        return { product, takeover, isEarlier: false, stock: booking === undefined ? undefined
          : { is: 'booked', transactionId: booking.transactionId } };
      } catch (error) {
        if (!isAnswerLost(error)) {
          undecided = [];
          throw error;
        }
        const sent = { body, takeover, sentAt };
        lost.value = sent;
        const created = await findLost(sent, body, takeover).catch((failure: unknown) => {
          if (!isApiError(failure)) {
            throw failure;
          }
          return undefined; // the server cannot be reached; the next save asks again
        });
        if (created !== undefined) {
          undecided = [];
          return created;
        }
        lost.value = sent; // it may still be on its way
        throw error;
      }
    },
    forget() {
      lost.value = undefined;
      undecided = [];
    },
  };
}
