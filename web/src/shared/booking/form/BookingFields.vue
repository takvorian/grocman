<script setup lang="ts" generic="V extends BookingHeadValues">
import { computed, nextTick, onBeforeUnmount, onMounted, shallowRef, useTemplateRef, watch } from 'vue';
import { showPageNotice } from '@/shared/composables/pageNotices';
import { contentOf, putBack, scannerInput, wouldPress, type InputContent } from '@/shared/composables/scannerInput';
import { FormActions, FormStatus, TRY_AGAIN, useStoredMessages, type StoredText } from '@/shared/form';
import { textKey, useText, type TextKey } from '@/shared/i18n';
import { takesKeys } from '@/shared/scan';
import { UiMessage } from '@/shared/ui';
import type { BookingForm, BookingNotice } from './bookingForm';
import type { BookingHeadValues } from './bookingHead';
import { keepInView } from './keepInView';

/**
 * W19, W04.4, FM-QR-2: the frame of the fields of a booking, in a dialog as on a page: the fields (default slot), the message of
 * the form and its buttons. Only the button books, never Enter in a field. A hand scanner may be used wherever the focus is
 * in the dialog or on the page: a field it types into gets back what it had, nothing is pressed, and the code goes to `scan`
 * (the product choice). While something is entered or sent, or while the booking is for the product the page has handed over, a
 * scan is not used and that is said, or the booking for one product would silently become that of another. A form that has
 * lines a further scan can go into says so with `furtherScan`: it decides about every scan once there is a product.
 *
 * From the press of the button until the booking is answered or given up nothing changes the form (`booking.isOpen`): scans, keys,
 * presses and choices inside it are refused, proposals of the server wait.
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
  /** What the page has found out about a booking whose answer was lost, in place of "nobody knows". */
  foundOut?: string | undefined;
}>();
const emit = defineEmits<{ scan: [code: string]; cancel: [] }>();
const { t } = useText();
const root = useTemplateRef<HTMLElement>('root');
const messages = useStoredMessages();
/** What is said about the last scan. */
const notice = shallowRef<StoredText>();
/** The code scanned while the last booking was sent, until the user goes on: the end of that booking does not take the message away. */
let dropped: string | undefined;
// it was about the booking that is done or given up by now
watch(() => props.incomplete, (isIncomplete) => {
  if (isIncomplete && dropped === undefined) {
    notice.value = undefined;
  }
});
onBeforeUnmount(() => {
  if (dropped !== undefined) { // the dialog closes with the booking
    showPageNotice({ key: textKey('web.booking.form.scanWhileSending'), args: [dropped] }, 'information');
  }
});
function noticeRead(): void {
  notice.value = undefined;
  dropped = undefined;
}
/** Keys that lead out of a field or the dialog; every other one can change what a select has chosen. */
const KEYS_TO_LEAVE: readonly string[] = ['Tab', 'Escape'];

const noticeScan = scannerInput<{ content: InputContent | undefined; hadInput: boolean }>({
  isBlocked: () => props.booking.form.busy.value,
  dropped(code) {
    dropped = code;
    notice.value = { key: textKey('web.booking.form.scanWhileSending'), args: [code] };
  },
  before: (target) => ({ content: contentOf(target), hadInput: props.booking.form.dirty.value }),
  scanned(code, { content, hadInput }) {
    dropped = undefined;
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
  const isUnsent = props.booking.mark();
  const taken = scans.then(async () => {
    notice.value = isUnsent() ? await props.furtherScan?.(code) : { key: textKey('web.booking.form.scanNotUsed'), args: [code] };
  });
  scans = taken.catch(() => undefined); // told to the global handler once; the next scan still counts
  return taken;
}
defineExpose({
  takeScan,
  /** Says what became of a scan that came another way: the one the product was chosen with. */
  say(text: StoredText): void {
    notice.value = text;
  },
});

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

type Control = HTMLInputElement | HTMLSelectElement | HTMLTextAreaElement;
const isChecked = (control: Control): boolean | undefined => (control instanceof HTMLInputElement ? control.checked : undefined);
/** What the fields showed when the button was pressed; `undefined`: nothing is being sent. */
let pressed: { control: Control; value: string; checked: boolean | undefined }[] | undefined;
watch(() => props.booking.form.busy.value, (isSending) => {
  if (isSending || props.booking.form.message.value !== undefined || props.booking.notice.value !== undefined) {
    dropped = undefined; // a new press; or nothing was booked, so the form and its message stay
  }
  pressed = isSending ? [...root.value?.querySelectorAll<Control>('input, select, textarea') ?? []]
    .map((control) => ({ control, value: control.value, checked: isChecked(control) })) : undefined;
}, { flush: 'sync' });

/** FM-BK-6: a key, a paste or a press while the booking is sent would change what a repetition sends. */
function refuseWhileSending(event: Event): void {
  if (pressed !== undefined) {
    event.preventDefault();
    if (event.type === 'click') {
      event.stopPropagation(); // else a button inside would act
    }
  } else if (event.type === 'click' && event.target instanceof Element && event.target.closest('button') !== null) {
    props.booking.dismissNotice(); // "another entry", "remove": the form changes
  }
}

/** What cannot be refused (a choice made in a list the browser had open already, a date picker) is taken back unheard. */
function inputArrived(event: Event): void {
  if (pressed === undefined) {
    dropped = undefined;
    props.booking.dismissNotice();
    return;
  }
  event.stopPropagation();
  for (const { control, value, checked } of pressed) {
    control.value = value;
    if (control instanceof HTMLInputElement && checked !== undefined) {
      control.checked = checked;
    }
  }
}

const input = useTemplateRef<HTMLElement>('input');
// listeners of the browser, not of Vue: Vue would then skip handlers inside that were added within the millisecond of the event
onMounted(() => {
  for (const type of ['beforeinput', 'mousedown', 'click']) {
    input.value?.addEventListener(type, refuseWhileSending, true);
  }
  for (const type of ['input', 'change']) {
    input.value?.addEventListener(type, inputArrived, true);
  }
});

const NOTICES: Readonly<Record<Exclude<BookingNotice['reason'], 'changed'>, TextKey>> = {
  unchecked: textKey('web.booking.form.unchecked'), effect: textKey('web.booking.form.effect'), unforeseen: textKey('web.booking.form.unforeseen'),
  entryChanged: textKey('web.booking.form.entryChanged'), entryGone: textKey('web.booking.form.entryGone'),
  entryUnread: textKey('web.booking.form.entryUnread'), entryNotShown: textKey('web.booking.form.entryNotShown'),
  unitsAwaited: textKey('web.booking.form.unitsAwaited'),
  shownNow: textKey('web.booking.form.shownNow'), undetermined: textKey('web.booking.form.undetermined'),
};
/** Why the last press booked nothing although nothing is wrong. */
const bookingNotice = computed(() => {
  const why = props.booking.notice.value;
  if (why === undefined) {
    return undefined;
  }
  return why.reason === 'changed' ? t('web.booking.form.changed', [props.booking.namesOf(why).map((name) => messages.text(name)).join(', ')])
    : t(NOTICES[why.reason]);
});

const nothingBooked = useTemplateRef<{ $el: HTMLElement }>('nothingBooked');
/** Why nothing was booked stands at the end of a form that can be longer than the dialog, below its buttons: it is brought into view. */
let stopShowing = (): void => undefined;
onBeforeUnmount(() => stopShowing());
watch(() => props.booking.form.busy.value, async (isSending) => {
  stopShowing();
  await nextTick();
  const said = nothingBooked.value?.$el
    ?? (props.booking.form.message.value === undefined ? null : document.getElementById(props.booking.form.statusId));
  if (!isSending && said !== null && root.value !== null && document.activeElement?.matches('input, select, textarea') !== true) { // a refused field leads the user itself
    stopShowing = keepInView(said, root.value);
  }
}, { flush: 'post' });

/** FM-BK-6: whatever else is said of a press, an earlier booking may have been made; this stays until that is settled. */
const warning = computed(() => {
  const { value } = props.booking.unanswered;
  return value === undefined ? undefined : props.foundOut !== undefined ? props.foundOut : value === 'repeat' ? t('web.booking.form.lost') : t('web.booking.form.lostEarlier');
});
</script>

<template>
  <form :id="booking.frameId" ref="root" class="booking-fields" tabindex="-1" data-focus-home novalidate @submit.prevent="booking.submit()">
    <UiMessage v-if="notice !== undefined" tone="info" politeness="polite" :dismiss-label="t('web.list.dismiss')"
      @dismiss="noticeRead">
      {{ messages.text(notice, TRY_AGAIN) }}
    </UiMessage>
    <div ref="input" class="booking-fields__input">
      <slot />
    </div>
    <template v-if="!incomplete">
      <UiMessage v-if="warning !== undefined" :tone="foundOut === undefined ? 'error' : 'info'" politeness="polite">{{ warning }}</UiMessage>
      <UiMessage v-if="bookingNotice !== undefined" ref="nothingBooked" tone="info" politeness="polite">{{ bookingNotice }}</UiMessage>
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

/* only there for what happens inside it */
.booking-fields__input {
  display: contents;
}
</style>
