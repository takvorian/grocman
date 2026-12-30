<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, ref, useTemplateRef, watch } from 'vue';
import { useRouter } from 'vue-router';
import { routePermitted } from '@/app/navigation/access';
import { useSessionStore } from '@/app/stores/session';
import BlockingBookings from '@/shared/booking/BlockingBookings.vue';
import { keepBookedNotice, type BookedNotice } from '@/shared/booking/confirmation';
import { journalOf } from '@/shared/booking/reversal';
import { isFocusLost, rememberFocus } from '@/shared/composables/focusReturn';
import { TRY_AGAIN, useStoredMessages } from '@/shared/form/storedMessages';
import { textKey, useText } from '@/shared/i18n';
import { returnFocusToModal, UiButton, UiMessage } from '@/shared/ui';
import { useBookedTexts } from './bookedTexts';
import { altTypesCharacters, isUndoShortcut, UNDO_SHORTCUT } from './undoShortcut';
import { useUndoing } from './undoing';

/**
 * W00.8, Q-UX-5: the confirmation of one booking, with "undo" for who may reverse bookings. It goes by itself after ten
 * seconds, which start anew when the pointer or the focus leaves it: it never goes while it is being used. Alt+Z
 * (`isUndoShortcut`) leads from anywhere, an open dialog too, to "undo" and presses nothing. Where it does not work from a text
 * field (macOS), in which the focus usually is after a booking, it is not named; Tab leads here all the same. A refusal or a lost
 * answer stays until it is dismissed.
 */
const VISIBLE_MS = 10_000;
const namesShortcut = !altTypesCharacters();
/** In place of a reason in the language before: a refusal that trying again does not change cannot be shown anew. */
const REFUSED = textKey('web.booking.undo.refused');

const props = defineProps<{ notice: BookedNotice; newest: boolean }>();
const emit = defineEmits<{ expired: []; dismiss: [] }>();
const { t } = useText();
const messages = useStoredMessages();
const session = useSessionStore();
const booked = useBookedTexts();
const root = useTemplateRef<HTMLElement>('root');
const { transaction, transactionId, later = [], detailsChanged = false } = props.notice.result;
/** The bookings, the last one first: this is the order in which they can be undone. */
const transactions = transaction === undefined ? [] : [transaction, ...later].reverse();
/** The same, or the only one by its number, where its content is not known. */
const undoable = transactions.length === 0 && transactionId !== undefined ? [{ id: transactionId }] : transactions;
const undoing = useUndoing(undoable);
const mayUndo = computed(() => undoable.length > 0 && undoing.offered.value && session.holdsAny(['STOCK_REVERSE']));
const router = useRouter();
/** FM-BK-4: the booking in the journal, where it can be reversed with a reason. */
const inJournal = computed(() => journalOf(undoable[undoing.undone.value]?.id ?? 0));
/** The page of the journal exists and the user may open it. */
const leadsToJournal = computed(() => router.hasRoute(inJournal.value.name)
  && routePermitted(router.resolve(inJournal.value), (permissions) => session.holdsAny(permissions)));

/** Names some of the bookings, in the order they were booked. */
function namesOf(some: typeof transactions): string {
  const [first, ...others] = [...some].reverse();
  return first === undefined ? '' : booked({ ...props.notice, result: { transaction: first, later: others } });
}
/** Some of the bookings are undone, others are not, or nobody knows; nothing is said of it while the undoing goes on. */
const partly = computed(() => {
  const count = undoing.undone.value;
  if (count === 0 || count === undoable.length || undoing.state.value.is === 'running') {
    return undefined;
  }
  const [undone, others] = [namesOf(transactions.slice(0, count)), namesOf(transactions.slice(count))];
  return undoing.isUnknown.value ? t('web.booking.undo.partlyLost', [undone, others]) : t('web.booking.undo.partly', [others]);
});

const hasPointer = ref(false);
const hasFocus = ref(false);
/** Where the focus was before it came here. */
let cameFrom: HTMLElement | null = null;
const stays = computed(() => hasPointer.value || hasFocus.value || !['offered', 'done'].includes(undoing.state.value.is));

let timer: ReturnType<typeof setTimeout> | undefined;
watch([stays, () => undoing.state.value.is], () => {
  clearTimeout(timer);
  keepBookedNotice(props.notice.id, stays.value);
  if (!stays.value) {
    timer = setTimeout(() => emit('expired'), VISIBLE_MS);
  }
}, { immediate: true });

function focusCame({ relatedTarget }: FocusEvent): void {
  if (!hasFocus.value) {
    cameFrom = relatedTarget instanceof HTMLElement ? relatedTarget : null;
  }
  hasFocus.value = true;
}

function focusLeft({ relatedTarget }: FocusEvent): void {
  hasFocus.value = relatedTarget instanceof Node && root.value?.contains(relatedTarget) === true;
}

async function undo(): Promise<void> {
  const restore = rememberFocus(cameFrom);
  try {
    await undoing.undo();
  } finally {
    await nextTick();
    if (isFocusLost()) { // the button is gone; a removed element fires no `focusout`
      hasFocus.value = false;
      if (!returnFocusToModal()) {
        await restore();
      }
    }
  }
}

function toUndo(event: KeyboardEvent): void {
  if (props.newest && mayUndo.value && isUndoShortcut(event)) {
    event.preventDefault();
    root.value?.querySelector<HTMLElement>('[data-undo] button')?.focus();
  }
}
onMounted(() => document.addEventListener('keydown', toUndo, true));
onBeforeUnmount(() => {
  clearTimeout(timer);
  document.removeEventListener('keydown', toUndo, true);
});

const tone = computed(() => (undoing.state.value.is === 'refused' || undoing.state.value.is === 'lost' ? 'error' : 'info'));
</script>

<template>
  <div ref="root" class="booked-notice" @pointerenter="hasPointer = true" @pointerleave="hasPointer = false"
    @focusin="focusCame" @focusout="focusLeft">
    <UiMessage :key="tone" :tone="tone" :politeness="tone === 'error' ? 'assertive' : 'polite'"
      :dismiss-label="t('web.booking.done.dismiss')" @dismiss="emit('dismiss')">
      <span class="booked-notice__content">
        <span>
          {{ undoing.state.value.is === 'done' ? t('web.booking.undo.done', [booked(notice)]) : booked(notice) }}
        </span>
        <span v-if="partly !== undefined">{{ partly }}</span>
        <span v-else-if="undoing.state.value.is === 'lost'">{{ t('web.booking.undo.lost') }}</span>
        <template v-if="undoing.state.value.is === 'refused'">
          <span>{{ messages.text(undoing.state.value.reason, undoing.state.value.again ? TRY_AGAIN : REFUSED) }}</span>
          <template v-if="undoing.state.value.inJournal && leadsToJournal">
            <span>{{ t('web.booking.undo.reverseInJournal') }}</span>
            <RouterLink :to="inJournal">{{ t('web.booking.undo.toJournal') }}</RouterLink>
          </template>
          <BlockingBookings :bookings="undoing.state.value.blockedBy" />
        </template>
        <small v-if="detailsChanged && (mayUndo || undoing.undone.value > 0)">{{ t('web.booking.undo.detailsStay') }}</small>
        <span v-if="mayUndo" data-undo class="booked-notice__undo">
          <UiButton variant="secondary" icon="undo" :label="t('web.booking.undo.label')"
            :busy="undoing.state.value.is === 'running'" :aria-keyshortcuts="namesShortcut ? UNDO_SHORTCUT : undefined" @click="undo" />
          <small v-if="namesShortcut">{{ t('web.booking.undo.shortcut') }}</small>
        </span>
      </span>
    </UiMessage>
  </div>
</template>

<style scoped>
.booked-notice__content {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-2);
  overflow-wrap: anywhere;
}

.booked-notice__undo {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: var(--app-space-2);
}
</style>
