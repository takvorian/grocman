<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, ref, useTemplateRef, watch } from 'vue';
import { useRouter } from 'vue-router';
import type { BookingTypeResponse } from '@/api';
import { routePermitted } from '@/app/navigation/access';
import { useSessionStore } from '@/app/stores/session';
import { keepBookedNotice, type BookedNotice } from '@/shared/booking/confirmation';
import { isFocusLost, rememberFocus } from '@/shared/composables/focusReturn';
import { TRY_AGAIN, useStoredMessages } from '@/shared/form/storedMessages';
import { useFormat } from '@/shared/format';
import { enumKey, textKey, useText } from '@/shared/i18n';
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
const JOURNAL_ROUTE = 'journal';
/** In place of a reason in the language before: a refusal that trying again does not change cannot be shown anew. */
const REFUSED = textKey('web.booking.undo.refused');
/** The contract names the type of a blocking record as a text; for a reversal it is that of a booking. */
type BookingType = BookingTypeResponse['bookingType'];

const props = defineProps<{ notice: BookedNotice; newest: boolean }>();
const emit = defineEmits<{ expired: []; dismiss: [] }>();
const { t } = useText();
const format = useFormat();
const messages = useStoredMessages();
const session = useSessionStore();
const booked = useBookedTexts();
const root = useTemplateRef<HTMLElement>('root');
const transactionId = props.notice.result.transaction?.id;
const undoing = useUndoing(transactionId ?? 0);
const mayUndo = computed(() => transactionId !== undefined && undoing.offered.value && session.holdsAny(['STOCK_REVERSE']));
const router = useRouter();
/** The page of the journal exists and the user may open it. */
const leadsToJournal = computed(() => router.hasRoute(JOURNAL_ROUTE)
  && routePermitted(router.resolve({ name: JOURNAL_ROUTE }), (permissions) => session.holdsAny(permissions)));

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
        <span v-if="undoing.state.value.is === 'lost'">{{ t('web.booking.undo.lost') }}</span>
        <template v-if="undoing.state.value.is === 'refused'">
          <span>{{ messages.text(undoing.state.value.reason, undoing.state.value.again ? TRY_AGAIN : REFUSED) }}</span>
          <template v-if="undoing.state.value.inJournal && leadsToJournal">
            <span>{{ t('web.booking.undo.reverseInJournal') }}</span>
            <RouterLink :to="{ name: JOURNAL_ROUTE }">{{ t('web.booking.undo.toJournal') }}</RouterLink>
          </template>
          <ul v-if="undoing.state.value.blockedBy.length > 0" :aria-label="t('web.booking.undo.blockedBy')">
            <li v-for="{ id, type, occurredAt } in undoing.state.value.blockedBy" :key="id">
              {{ t('web.booking.undo.blocking', [t(enumKey('BookingType', type as BookingType)), format.dateTime(occurredAt)]) }}
            </li>
          </ul>
        </template>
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

.booked-notice__content ul {
  margin: 0;
  padding-left: var(--app-space-4);
}

.booked-notice__undo {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: var(--app-space-2);
}
</style>
