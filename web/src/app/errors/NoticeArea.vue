<script setup lang="ts">
import { useNoticeStore } from '@/app/stores/notices';
import { useText } from '@/shared/i18n';
import { UiMessage } from '@/shared/ui';

/** H6, F2: the messages of the whole application, above every page until dismissed. */
const { t } = useText();
const notices = useNoticeStore();
</script>

<template>
  <div class="notice-area">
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
</template>

<style scoped>
.notice-area {
  position: fixed;
  inset: var(--app-space-3) var(--app-space-3) auto auto;
  z-index: 1100;
  display: flex;
  flex-direction: column;
  gap: var(--app-space-2);
  width: min(26rem, calc(100vw - 2 * var(--app-space-3)));
}

.notice-area:empty {
  display: none;
}
</style>
