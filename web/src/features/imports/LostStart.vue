<script setup lang="ts">
import { useText } from '@/shared/i18n';
import { UiButton, UiMessage } from '@/shared/ui';
import { LOST_START_ID } from './importStart';

/**
 * W26.4: the start got no answer and the runs could not be read either: nobody knows whether an import goes on, so the page
 * offers to look again in place of a second start.
 */
defineProps<{ busy: boolean }>();
const emit = defineEmits<{ look: [] }>();
const { t } = useText();
</script>

<template>
  <div class="lost-start">
    <div :id="LOST_START_ID" tabindex="-1">
      <UiMessage>{{ t('web.import.start.unread') }}</UiMessage>
    </div>
    <UiButton icon="reload" :label="t('web.import.start.lookAgain')" :busy="busy" @click="emit('look')" />
  </div>
</template>

<style scoped>
.lost-start {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: var(--app-space-3);
  max-width: 48rem;
}
</style>
