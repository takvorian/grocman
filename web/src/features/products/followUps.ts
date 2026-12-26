import { computed, onScopeDispose, shallowRef, type ComputedRef } from 'vue';
import { ErrorCode, isApiError, type ApiError } from '@/api';
import { useSessionStore } from '@/app/stores/session';
import { isSessionAnswer } from '@/shared/composables/lostAnswer';
import { showPageNotice } from '@/shared/composables/pageNotices';
import type { StoredText } from '@/shared/form';
import { textKey, useText, type TextKey } from '@/shared/i18n';
import { keepParts, takeKeptParts } from './keptParts';
import { recordLookupSource, takeLookupPicture, type DataOrigin } from './lookupApi';
import { loadProduct, type Product } from './productsApi';

/** What a new product still takes over from the service that knows its barcode, or from the product it is a copy of. */
export interface Takeover {
  origin: DataOrigin;
  /** The origin of the data is recorded (D34 b). */
  source: boolean;
  picture: boolean;
}

type Part = 'source' | 'picture';

/** A part that is missing: the product exists without it. */
export interface MissingPart {
  readonly product: Pick<Product, 'id' | 'name'>;
  readonly origin: DataOrigin;
  readonly part: Part;
  readonly reason: StoredText;
  /** Asking again can help. */
  readonly repeatable: boolean;
}

/** What is said once the page is gone; `{0}` is the product, `{1}` the reason. */
export const MISSING_TEXTS: Readonly<Record<Part, { text: TextKey; withoutReason: TextKey }>> = {
  source: { text: textKey('web.lookup.missing.source'), withoutReason: textKey('web.lookup.missing.sourceShort') },
  picture: { text: textKey('web.lookup.missing.picture'), withoutReason: textKey('web.lookup.missing.pictureShort') },
};

/** What a new attempt has brought; `{0}` is the product. */
export const COMPLETED_TEXTS: Readonly<Record<Part, TextKey>> = {
  source: textKey('web.lookup.completed.source'), picture: textKey('web.lookup.completed.picture'),
};

/** The service has no (usable) picture: the same answer would come again. */
const FINAL_CODES: readonly string[] = ['LOOKUP_WITHOUT_PICTURE', 'LOOKUP_PICTURE_UNUSABLE', ErrorCode.NOT_FOUND];

/** The product a copy was made of has been deleted: there is nothing left to take over. */
const isOriginalGone = (error: ApiError): boolean =>
  error.fieldErrors.some(({ field, code }) => field === 'fromProductId' && code === 'UNKNOWN_ID');
const isFinal = (error: ApiError): boolean => FINAL_CODES.includes(error.code) || isOriginalGone(error);

/** A part that was missing and is there now. */
export type CompletedPart = Pick<MissingPart, 'product' | 'part'>;

/** The element that says that an attempt before created the product. */
export const EARLIER_NOTICE_ID = 'creation-notice-earlier';
/** The element that says of a part that it is missing, or there after all; it takes the focus after a new attempt. */
export const noticeIdOf = ({ product, part }: CompletedPart): string => `creation-notice-${product.id}-${part}`;

export interface FollowUps {
  readonly running: ComputedRef<boolean>;
  readonly missing: ComputedRef<readonly MissingPart[]>;
  /** The parts a new attempt has brought. */
  readonly completed: ComputedRef<readonly CompletedPart[]>;
  /** The session has ended: what is missing is kept for the user, and nothing else can be done here. */
  isInterrupted(): boolean;
  /**
   * Takes over what the product still lacks; the parts that failed. They are listed in `missing` if `listed`; what the end
   * of the session prevented is listed in any case.
   */
  run(product: Product, takeover: Takeover, listed: boolean): Promise<readonly MissingPart[]>;
  /** Tries a missing part again. */
  repeat(part: MissingPart): Promise<void>;
  dismiss(part: CompletedPart): void;
}

/** Says in the notice area what a product lacks, for a page the user has left. */
export function noticeMissing({ product, part, reason }: MissingPart): void {
  const { text, withoutReason } = MISSING_TEXTS[part];
  showPageNotice('key' in reason ? { key: text, args: [product.name, { key: reason.key }] }
    : { key: text, args: [product.name, reason.text], server: { language: reason.language, foreign: withoutReason } });
}

/**
 * W05.3, W05.5: picture and origin of a new product, requests of their own after it was created. The product stays
 * whatever becomes of them: a part that failed is said, and can be asked for again without creating anything twice, also
 * after signing in again when the session ended meanwhile. `handsOver`: what is still missing when this goes is kept for
 * what comes after it (a dialog: the page below).
 */
export function useFollowUps({ handsOver }: { handsOver: () => boolean }): FollowUps {
  const { locale } = useText();
  const active = shallowRef(0);
  const session = useSessionStore();
  const userId = session.user?.id;
  const missing = shallowRef<readonly MissingPart[]>(userId === undefined ? [] : takeKeptParts(userId));
  const completed = shallowRef<readonly CompletedPart[]>([]);
  let isGone = false;
  let isHandedOver = false;
  let hasSessionEnded = false;
  const isInterrupted = (): boolean => hasSessionEnded || session.user?.id !== userId;

  function keep(parts: readonly MissingPart[]): void {
    if (userId !== undefined) {
      keepParts(userId, parts);
    }
  }
  onScopeDispose(() => {
    isGone = true;
    isHandedOver = isInterrupted() || handsOver();
    if (isHandedOver) {
      keep(missing.value);
    }
  });

  function reasonOf(error: ApiError, language: string): StoredText {
    if (error.detail === '') {
      return { key: textKey('web.lookup.missing.unreachable') };
    }
    return isOriginalGone(error) ? { key: textKey('web.lookup.missing.originalGone') } : { text: error.detail, language };
  }

  /** The part if it is missing still, else whether there is something now: a copy of a product without origin has none. */
  async function attempt(product: Product, origin: DataOrigin, part: Part): Promise<MissingPart | boolean> {
    const language = locale.value;
    const failed = { product: { id: product.id, name: product.name }, origin, part };
    const signedOut: MissingPart = { ...failed, reason: { key: textKey('web.lookup.missing.signedOut') }, repeatable: true };
    if (isInterrupted()) {
      return signedOut;
    }
    active.value += 1;
    try {
      if (part === 'source') {
        return await recordLookupSource(product.id, origin);
      }
      await takeLookupPicture(product.id, origin.code ?? '', product.version);
      return true;
    } catch (error) {
      if (!isApiError(error)) {
        throw error;
      }
      if (isSessionAnswer(error)) {
        hasSessionEnded = true;
        return signedOut;
      }
      return { ...failed, reason: reasonOf(error, language), repeatable: !isFinal(error) };
    } finally {
      active.value -= 1;
    }
  }

  function list(parts: readonly MissingPart[]): void {
    if (!isGone) {
      missing.value = [...missing.value, ...parts];
    } else if (isInterrupted()) {
      keep(parts);
    } else {
      parts.forEach(noticeMissing);
    }
  }

  /** Unless it is offered elsewhere by now. */
  function listAgain(part: MissingPart): void {
    if (!isHandedOver) {
      list([part]);
    }
  }

  function dismiss(part: CompletedPart): void {
    missing.value = missing.value.filter((entry) => entry !== part);
    completed.value = completed.value.filter((entry) => entry !== part);
  }

  return {
    running: computed(() => active.value > 0),
    missing: computed(() => missing.value),
    completed: computed(() => completed.value),
    isInterrupted,
    async run(product, { origin, source, picture }, listed) {
      const parts: Part[] = [...(source ? ['source' as const] : []), ...(picture ? ['picture' as const] : [])];
      const failed: MissingPart[] = [];
      completed.value = [];
      for (const part of parts) { // the source first: it is quick, and the picture needs the version nobody changes
        const result = await attempt(product, origin, part);
        failed.push(...(typeof result === 'boolean' ? [] : [result]));
      }
      if (listed || isInterrupted()) {
        list(failed);
      }
      return failed;
    },
    async repeat(part) {
      const { product: { id }, origin } = part;
      const product = await loadProduct(id);
      // the answer of the first attempt may have been lost, not the picture
      const again = part.part === 'picture' && product.pictureFileId !== undefined ? true
        : await attempt(product, origin, part.part);
      dismiss(part);
      if (typeof again !== 'boolean') {
        listAgain(again);
      } else if (again) {
        completed.value = [...completed.value, part];
      }
    },
    dismiss,
  };
}
