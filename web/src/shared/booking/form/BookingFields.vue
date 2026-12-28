<script setup lang="ts" generic="V extends BookingHeadValues">
import { onBeforeUnmount, onMounted, shallowRef, useTemplateRef, watch } from 'vue';
import { contentOf, putBack, scannerInput, wouldPress, type InputContent } from '@/shared/composables/scannerInput';
import { FormActions, FormStatus, TRY_AGAIN, useStoredMessages, type StoredText } from '@/shared/form';
import { textKey, useText } from '@/shared/i18n';
import { takesKeys } from '@/shared/scan';
import { UiMessage } from '@/shared/ui';
import type { BookingForm } from './bookingForm';
import type { BookingHeadValues } from './bookingHead';

/**
 * W19, W04.4, FM-QR-2: the frame of the fields of a booking, in a dialog as on a page: the fields (default slot), the message of
 * the form and its buttons. Only the button books, never Enter in a field. A hand scanner may be used wherever the focus is
 * in the dialog or on the page: a field it types into gets back what it had, nothing is pressed, and the code goes to `scan`
 * (the product choice). While something is entered or sent, or while the booking is for the product the page has handed over, a
 * scan is not used and that is said, or the booking for one product would silently become that of another. A form that has
 * lines a further scan can go into says so with `furtherScan`: it decides about every scan once there is a product.
 *
 * The frame itself can have the focus (`booking.frameId`): while the first field is not there yet, and when a control inside goes.
 */
const props = defineProps<{
  booking: BookingForm<V>;
  /** What the button that books says. */
  bookLabel: string;
  cancelLabel?: string;
  /** Nothing can be booked yet (no product): only the slot is shown. */
  incomplete?: boolean;
  /** The booking was opened for its product: another one only with "choose another product". */
  given?: boolean;
  /**
   * Takes every scan while a product is chosen, also with input present, and answers what is to be said about it. It must not
   * replace input. Codes come one after another, each once the one before is done.
   */
  furtherScan?: ((code: string) => Promise<StoredText | undefined>) | undefined;
}>();
const emit = defineEmits<{ scan: [code: string]; cancel: [] }>();
const { t } = useText();
const root = useTemplateRef<HTMLElement>('root');
const messages = useStoredMessages();
/** What is said about the last scan. */
const notice = shallowRef<StoredText>();
// it was about the booking that is done or given up by now
watch(() => props.incomplete, (isIncomplete) => {
  if (isIncomplete) {
    notice.value = undefined;
  }
});
/** Keys that lead out of a field or the dialog; every other one can change what a select has chosen. */
const KEYS_TO_LEAVE: readonly string[] = ['Tab', 'Escape'];

const noticeScan = scannerInput<{ content: InputContent | undefined; hadInput: boolean }>({
  isBlocked: () => props.booking.form.busy.value,
  before: (target) => ({ content: contentOf(target), hadInput: props.booking.form.dirty.value }),
  scanned(code, { content, hadInput }) {
    if (content !== undefined) {
      putBack(content);
    }
    if (props.furtherScan !== undefined) {
      void takeScan(code);
      return;
    }
    const reason = hadInput ? textKey('web.booking.form.scanNotUsed')
      : props.given ? textKey('web.booking.form.scanNotUsedGiven') : undefined;
    notice.value = reason === undefined ? undefined : { key: reason, args: [code] };
    if (reason === undefined) {
      emit('scan', code);
    }
  },
});

let scans: Promise<unknown> = Promise.resolve();

/** A code of the camera, too, goes where one of the hand scanner goes. */
function takeScan(code: string): Promise<void> {
  const taken = scans.then(async () => {
    notice.value = await props.furtherScan?.(code);
  });
  scans = taken.catch(() => undefined); // told to the global handler once; the next scan still counts
  return taken;
}
defineExpose({ takeScan });

/** Whether a key pressed while a booking is sent would change a field or press a button. */
const wouldAct = ({ key, ctrlKey, metaKey, target }: KeyboardEvent): boolean => key === 'Enter'
  || (key.length === 1 && !ctrlKey && !metaKey) || (target instanceof HTMLSelectElement && !KEYS_TO_LEAVE.includes(key));

function keyPressed(event: KeyboardEvent): void {
  const place = root.value?.closest<HTMLElement>('[role="dialog"], main') ?? null;
  if (!takesKeys(place, event.target)) {
    return;
  }
  const kind = noticeScan(event);
  if (kind === 'blocked' ? wouldAct(event) : wouldPress(kind, event)) {
    event.preventDefault();
    event.stopPropagation();
  } else if (event.key === 'Enter' && event.target instanceof HTMLInputElement) {
    event.preventDefault(); // or the browser would send the form; the field itself still hears it
  }
}
onMounted(() => document.addEventListener('keydown', keyPressed, true));
onBeforeUnmount(() => document.removeEventListener('keydown', keyPressed, true));

/** What is typed or pasted while the booking is sent is not part of it. */
function refuseWhileSending(event: Event): void {
  if (props.booking.form.busy.value) {
    event.preventDefault();
  }
}
</script>

<template>
  <form :id="booking.frameId" ref="root" class="booking-fields" tabindex="-1" data-focus-home novalidate @beforeinput.capture="refuseWhileSending"
    @submit.prevent="booking.submit()">
    <UiMessage v-if="notice !== undefined" tone="info" politeness="polite" :dismiss-label="t('web.list.dismiss')"
      @dismiss="notice = undefined">
      {{ messages.text(notice, TRY_AGAIN) }}
    </UiMessage>
    <slot />
    <template v-if="!incomplete">
      <FormStatus :form="booking.form" />
      <FormActions :form="booking.form" :save-label="bookLabel" :cancel-label="cancelLabel" @cancel="emit('cancel')" />
    </template>
  </form>
</template>

<style scoped>
.booking-fields {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-4);
  outline: none;
}
</style>
