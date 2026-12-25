import { computed, onScopeDispose, shallowRef, type ComputedRef } from 'vue';
import { ErrorCode, isApiError, type ApiError } from '@/api';
import { showPageNotice } from '@/shared/composables/pageNotices';
import type { StoredText } from '@/shared/form';
import { textKey, useText, type TextKey } from '@/shared/i18n';
import { isSessionAnswer } from './barcodeLookup';
import { recordLookupSource, takeLookupPicture } from './lookupApi';
import { loadProduct, type Product } from './productsApi';

/** What a new product still takes over from the service that knows its barcode. */
export interface Takeover {
  code: string;
  /** The origin of the data is recorded (D34 b). */
  source: boolean;
  picture: boolean;
}

type Part = 'source' | 'picture';

/** A part that is missing: the product exists without it. */
export interface MissingPart {
  readonly product: Pick<Product, 'id' | 'name'>;
  readonly code: string;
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

/** The service has no (usable) picture: the same answer would come again. */
const FINAL_CODES: readonly string[] = ['LOOKUP_WITHOUT_PICTURE', 'LOOKUP_PICTURE_UNUSABLE', ErrorCode.NOT_FOUND];
const LOST_CODES: readonly string[] = [ErrorCode.NETWORK, ErrorCode.TIMEOUT];

export interface FollowUps {
  readonly running: ComputedRef<boolean>;
  readonly missing: ComputedRef<readonly MissingPart[]>;
  /** Takes over what the product still lacks; the parts that failed. They are listed in `missing` if `listed`. */
  run(product: Product, takeover: Takeover, listed: boolean): Promise<readonly MissingPart[]>;
  /** Tries a missing part again. */
  repeat(part: MissingPart): Promise<void>;
  dismiss(part: MissingPart): void;
}

/** Says in the notice area what a product lacks, for a page the user has left. */
export function noticeMissing({ product, part, reason }: MissingPart): void {
  const { text, withoutReason } = MISSING_TEXTS[part];
  showPageNotice('key' in reason ? { key: text, args: [product.name, { key: reason.key }] }
    : { key: text, args: [product.name, reason.text], server: { language: reason.language, foreign: withoutReason } });
}

/**
 * W05.3, W05.5: picture and origin of a new product, requests of their own after it was created. The product stays
 * whatever becomes of them: a part that failed is said, and can be asked for again without creating anything twice.
 */
export function useFollowUps(): FollowUps {
  const { locale } = useText();
  const active = shallowRef(0);
  const missing = shallowRef<readonly MissingPart[]>([]);
  let isGone = false;
  onScopeDispose(() => {
    isGone = true;
  });

  function reasonOf(error: ApiError, language: string): StoredText {
    if (LOST_CODES.includes(error.code)) {
      return { key: textKey('web.lookup.missing.unreachable') };
    }
    return { text: error.detail, language };
  }

  async function attempt(product: Product, code: string, part: Part): Promise<MissingPart | undefined> {
    const language = locale.value;
    active.value += 1;
    try {
      await (part === 'source' ? recordLookupSource(product.id, code) : takeLookupPicture(product.id, code, product.version));
      return undefined;
    } catch (error) {
      if (!isApiError(error)) {
        throw error;
      }
      return isSessionAnswer(error) ? undefined : { product: { id: product.id, name: product.name }, code, part,
        reason: reasonOf(error, language), repeatable: !FINAL_CODES.includes(error.code) };
    } finally {
      active.value -= 1;
    }
  }

  function list(parts: readonly MissingPart[]): void {
    if (isGone) {
      parts.forEach(noticeMissing);
    } else {
      missing.value = [...missing.value, ...parts];
    }
  }

  function dismiss(part: MissingPart): void {
    missing.value = missing.value.filter((entry) => entry !== part);
  }

  return {
    running: computed(() => active.value > 0),
    missing: computed(() => missing.value),
    async run(product, { code, source, picture }, listed) {
      const parts: Part[] = [...(source ? ['source' as const] : []), ...(picture ? ['picture' as const] : [])];
      const failed: MissingPart[] = [];
      for (const part of parts) { // the source first: it is quick, and the picture needs the version nobody changes
        const result = await attempt(product, code, part);
        failed.push(...(result === undefined ? [] : [result]));
      }
      if (listed) {
        list(failed);
      }
      return failed;
    },
    async repeat(part) {
      const { product: { id }, code } = part;
      const product = await loadProduct(id);
      // the answer of the first attempt may have been lost, not the picture
      const again = part.part === 'picture' && product.pictureFileId !== undefined ? undefined
        : await attempt(product, code, part.part);
      dismiss(part);
      list(again === undefined ? [] : [again]);
    },
    dismiss,
  };
}
