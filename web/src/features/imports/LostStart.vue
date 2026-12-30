<script setup lang="ts">
import { useText } from '@/shared/i18n';
import { UiButton, UiMessage } from '@/shared/ui';
import { LOST_START_ID } from './importStart';

/**
 * W26.4: the start got no answer, or another run was in its way, and the runs could not be read: the page says what is known and
 * offers to look again in place of a second start.
 */
defineProps<{ text: string; busy: boolean }>();
const emit = defineEmits<{ look: [] }>();
const { t } = useText();
</script>

<template>
  <div class="lost-start">
    <div :id="LOST_START_ID" tabindex="-1">
      <UiMessage>{{ text }}</UiMessage>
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
