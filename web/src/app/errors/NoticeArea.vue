<script setup lang="ts">
import { onMounted, onUnmounted, ref } from 'vue';
import { useNoticeStore } from '@/app/stores/notices';
import { useText } from '@/shared/i18n';
import { LAYER, NOTICE_AREA_HEIGHT, OUTSIDE_MODALS, UiMessage } from '@/shared/ui';

/**
 * H6, F2: the messages of the whole application, at the bottom of the viewport until dismissed; each one is a live
 * region with its own dismiss button and never takes the focus. W00: they cover no control: the header is at the
 * top, the drawer, the UI kit's popups and dialogs lie above them (`LAYER`), and dialogs and the end of the page leave
 * their height free (`NOTICE_AREA_HEIGHT`, kept up to date while they change). A dialog leaves them usable
 * (`OUTSIDE_MODALS`): a notice that appears meanwhile is announced and can be dismissed.
 */
const { t } = useText();
const notices = useNoticeStore();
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
onUnmounted(() => {
  observer?.disconnect();
  document.documentElement.style.removeProperty(NOTICE_AREA_HEIGHT);
});
</script>

<template>
  <Teleport to="body">
    <div ref="area" class="notice-area" :style="{ zIndex: LAYER.notices }" v-bind="{ [OUTSIDE_MODALS]: '' }">
      <div v-if="notices.notices.length > 0" class="notice-area__list">
        <UiMessage
          v-for="notice in notices.notices"
          :key="notice.id"
          tone="error"
          :dismiss-label="t('web.login.system.dismiss')"
          @dismiss="notices.dismiss(notice.id)"
        >
          {{ t(notice.key) }}
        </UiMessage>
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
