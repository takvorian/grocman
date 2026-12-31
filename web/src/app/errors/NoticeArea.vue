<script setup lang="ts">
import { defineAsyncComponent, nextTick, onMounted, onUnmounted, ref } from 'vue';
import { useNoticeStore } from '@/app/stores/notices';
import { bookedNotices } from '@/shared/booking/confirmation';
import { dismissPageNotice, pageNotices, type PageMessage } from '@/shared/composables/pageNotices';
import { useStoredArguments } from '@/shared/form/storedArguments';
import { leaveWaitsForSave } from '@/shared/form/unsavedChanges';
import { useText } from '@/shared/i18n';
import { useFrameScanGuard } from '@/shared/scan/scanPlace';
import {
  keepFocusInModal, LAYER, NOTICE_AREA_HEIGHT, OUTSIDE_MODALS, returnFocusToModal, UiMessage,
} from '@/shared/ui';

/**
 * H6, F2: the messages of the whole application, at the bottom of the viewport until dismissed; each one is a live
 * region with its own dismiss button and never takes the focus. W00: they cover no control: the header is at the
 * top, popups lie above them, and the panels of drawer and dialogs and the end of the page leave their height free
 * (`NOTICE_AREA_HEIGHT`, kept up to date while they change); the masks of drawer and dialogs lie below them (`LAYER`).
 * A modal leaves them usable (`OUTSIDE_MODALS`): a notice that appears meanwhile is announced and can be dismissed,
 * and dismissing it puts the focus back into the modal; a click on its text does not take the focus out of it. While leaving waits for a running save (M1-W0 (5)) the area
 * says so, without a dismiss button and politely (a status, it reports a state and must not interrupt the screen
 * reader): the message goes once the save has its answer. A page the user has left says here what was refused after
 * that (`pageNotices`), and politely what went well; a scan that was not used is named here, too (`useFrameScanGuard`). What was booked is confirmed here with "undo" (W00.8).
 */
const { t, locale } = useText();
const notices = useNoticeStore();
const left = pageNotices();
const booked = bookedNotices();
/** Its texts are not for the pages before sign-in, and nobody has booked at the start. */
const BookedNotices = defineAsyncComponent(() => import('./BookedNotices.vue'));
const written = useStoredArguments();

function leftText(message: PageMessage): string {
  if (message.server !== undefined && message.server.language !== locale.value) {
    return t(message.server.foreign);
  }
  return 'key' in message ? t(message.key, written(message.args)) : message.text;
}
useFrameScanGuard();
const area = ref<HTMLElement | null>(null);
let observer: ResizeObserver | undefined;

function reserve(height: number): void {
  document.documentElement.style.setProperty(NOTICE_AREA_HEIGHT, `${Math.ceil(height)}px`);
}

onMounted(() => {
  if (typeof ResizeObserver !== 'undefined' && area.value !== null) {
    const observed = area.value;
    observer = new ResizeObserver(() => reserve(observed.getBoundingClientRect().height));
    observer.observe(observed);
  }
});
/** Dismissing removes the focused button: the focus goes back into an open modal (else `UiMessage` returns it). */
async function dismiss(remove: () => void): Promise<void> {
  const hadFocus = area.value?.contains(document.activeElement) ?? false;
  remove();
  if (hadFocus) {
    await nextTick();
    returnFocusToModal();
  }
}

onUnmounted(() => {
  observer?.disconnect();
  document.documentElement.style.removeProperty(NOTICE_AREA_HEIGHT);
});
</script>

<template>
  <Teleport to="body">
    <div ref="area" class="notice-area" :style="{ zIndex: LAYER.notices }" v-bind="{ [OUTSIDE_MODALS]: '' }">
      <div v-if="notices.notices.length > 0 || left.length > 0 || booked.length > 0 || leaveWaitsForSave" class="notice-area__list"
        @mousedown="keepFocusInModal">
        <!-- M1-W0 (5): leaving (a link, Back, signing out) waits for a running save; nothing else shows it. -->
        <div v-if="leaveWaitsForSave" class="notice-area__item">
          <UiMessage tone="info" politeness="polite">{{ t('web.form.leaveWaits') }}</UiMessage>
        </div>
        <div v-for="notice in notices.notices" :key="notice.id" class="notice-area__item">
          <UiMessage
            tone="error"
            :dismiss-label="t('web.login.system.dismiss')"
            @dismiss="dismiss(() => notices.dismiss(notice.id))"
          >
            {{ t(notice.key) }}
          </UiMessage>
        </div>
        <div v-for="notice in left" :key="`left-${notice.id}`" class="notice-area__item">
          <UiMessage :tone="notice.kind === 'failure' ? 'error' : 'info'"
            :politeness="notice.kind === 'failure' ? 'assertive' : 'polite'" :dismiss-label="t('web.login.system.dismiss')"
            @dismiss="dismiss(() => dismissPageNotice(notice.id))">
            <span :key="notice.revision">{{ leftText(notice.message) }}</span>
          </UiMessage>
        </div>
        <BookedNotices v-if="booked.length > 0" :dismiss="dismiss" />
      </div>
    </div>
  </Teleport>
</template>

<style scoped>
.notice-area {
  position: fixed;
  inset: auto 0 0;
  display: flex;
  justify-content: flex-end;
  pointer-events: none;
}

.notice-area__item {
  /* the message's tint is translucent: an opaque ground keeps it readable above the page and a modal's mask */
  background: var(--app-surface);
  border-radius: var(--app-radius);
}

.notice-area__list {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-2);
  width: min(30rem, 100%);
  max-height: 40vh;
  overflow-y: auto;
  padding: var(--app-space-3);
  pointer-events: auto;
}
</style>
