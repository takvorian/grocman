<script setup lang="ts">
import { TRY_AGAIN, useStoredMessages } from '@/shared/form';
import { useText } from '@/shared/i18n';
import { UiMessage } from '@/shared/ui';
import type { FileTab } from './fileTab';

/** W27.4: where the PDF is, or why there is none. */
defineProps<{ id: string; tab: FileTab }>();
const { t } = useText();
const messages = useStoredMessages();
</script>

<template>
  <div :id="id" class="file-tab-status" tabindex="-1">
    <UiMessage v-if="tab.refusal.value !== undefined" :dismiss-label="t('web.list.dismiss')"
      @dismiss="tab.dismiss()">
      {{ messages.text(tab.refusal.value, TRY_AGAIN) }}
    </UiMessage>
    <UiMessage v-else-if="tab.shown.value !== undefined" tone="info" politeness="polite">
      {{ tab.shown.value.blocked ? t('web.labels.pdf.blocked') : t('web.labels.pdf.opened') }}
      <a :href="tab.shown.value.url" target="_blank">{{ t('web.labels.pdf.link') }}</a>
    </UiMessage>
  </div>
</template>

<style scoped>
.file-tab-status:empty {
  display: none;
}
</style>
