import { computed, onScopeDispose, readonly, ref, shallowRef, type ComputedRef, type Ref, type ShallowRef } from 'vue';
import { useRouter } from 'vue-router';
import { isApiError } from '@/api';
import { routePermitted } from '@/app/navigation/access';
import { useSessionStore } from '@/app/stores/session';
import { keepingFocus } from '@/shared/composables/focusReturn';
import { isAnswerLost, isRefusal } from '@/shared/composables/lostAnswer';
import { showPageNotice } from '@/shared/composables/pageNotices';
import { leaveRequestCount, navigateAfterSave, trackUnsavedChanges, type StoredText } from '@/shared/form';
import { textKey, useText } from '@/shared/i18n';
import { addToPrintList, reasonOf } from '@/shared/labels';

const LABELS_ROUTE = 'labels';

/** Why nothing, or perhaps something, was put on the print list; `reason` in the words of the server. */
export interface LabelFailure {
  headline: StoredText;
  reason?: StoredText;
}

export interface LabelPrinting {
  /** The user may open the page that prints the labels (W27). */
  readonly permitted: ComputedRef<boolean>;
  readonly busy: Readonly<Ref<boolean>>;
  readonly failure: Readonly<ShallowRef<LabelFailure | undefined>>;
  dismiss(): void;
  print(products: readonly { id: number; name: string }[]): Promise<void>;
}

/**
 * W03.8, W27: puts one label of each product on the print list of the user and goes on to the page that prints it. The list
 * takes all or nothing. Leaving the page meanwhile waits for the answer, which is then said in the notice area.
 *
 * @param messageId the element that says a failure and takes the focus
 * @param refused reads the list again: a product may be gone
 */
export function useLabelPrinting(messageId: string, refused: () => unknown): LabelPrinting {
  const { locale } = useText();
  const router = useRouter();
  const session = useSessionStore();
  const busy = ref(false);
  const failure = shallowRef<LabelFailure>();
  let running: Promise<unknown> | undefined;
  onScopeDispose(trackUnsavedChanges(() => false, () => running));

  async function add(products: readonly { id: number; name: string }[]): Promise<boolean> {
    const language = locale.value;
    try {
      await addToPrintList(products.map(({ id }) => ({ productId: id, copies: 1 })));
      return true;
    } catch (error) {
      if (isAnswerLost(error)) {
        failure.value = { headline: { key: textKey('web.stock.labels.unknown') } };
      } else if (isApiError(error) && isRefusal(error)) {
        failure.value = { headline: { key: textKey('web.stock.labels.nothing') },
          reason: reasonOf(error, language, products.map(({ name }) => name)) };
        void refused();
      } else {
        throw error;
      }
      return false;
    }
  }

  async function addAndGo(products: readonly { id: number; name: string }[]): Promise<void> {
    failure.value = undefined;
    const requests = leaveRequestCount();
    const leaveRequested = (): boolean => leaveRequestCount() !== requests;
    busy.value = true;
    const adding = add(products);
    running = adding;
    let added: boolean;
    try {
      added = await adding;
    } finally {
      running = undefined;
      busy.value = false;
    }
    if (added && await navigateAfterSave({ leaveRequested }, router, { name: LABELS_ROUTE })) {
      return;
    }
    if (leaveRequested()) {
      showPageNotice(added ? { key: textKey('web.stock.labels.done'), args: [{ number: products.length }] }
        : { key: textKey('web.stock.labels.failed'), args: [] }, added ? 'information' : 'failure');
    }
  }

  return {
    permitted: computed(() => router.hasRoute(LABELS_ROUTE)
      && routePermitted({ ...router.resolve({ name: LABELS_ROUTE }), name: LABELS_ROUTE }, session.holdsAny)),
    busy: readonly(busy),
    failure: readonly(failure),
    dismiss() {
      failure.value = undefined;
    },
    print: (products) => keepingFocus(() => (busy.value ? undefined : addAndGo(products)),
      () => (failure.value === undefined ? undefined : messageId)),
  };
}
