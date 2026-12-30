<script setup lang="ts">
import { useText } from '@/shared/i18n';
import { UiMessage } from '@/shared/ui';
import { START_NOTE_ID } from './importStart';

/** W26.4: what became of a start that did not simply begin an import; it can take the focus. */
defineProps<{ text: string | undefined }>();
const emit = defineEmits<{ dismiss: [] }>();
const { t } = useText();
</script>

<template>
  <div v-if="text !== undefined" :id="START_NOTE_ID" tabindex="-1">
    <UiMessage tone="info" politeness="polite" :dismiss-label="t('web.settings.dismiss')" @dismiss="emit('dismiss')">
      {{ text }}
    </UiMessage>
  </div>
</template>
