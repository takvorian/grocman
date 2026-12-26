<script setup lang="ts">
import { useText } from '@/shared/i18n';
import { UiButton, UiMessage } from '@/shared/ui';
import type { RecordChanges } from './recordChanges';

/**
 * W00.7, W08.3: why the last change of a listed record did not happen, once per list, above its table and its order.
 * With `actions` a deletion refused because the record is in use offers to deactivate it instead, once the list has
 * been read again.
 */
defineProps<{
  changes: Pick<RecordChanges, 'busy' | 'message' | 'dismiss'>;
  actions?: { readonly deactivateInstead: { readonly value: (() => Promise<void>) | undefined } };
}>();
const { t } = useText();
</script>

<template>
  <UiMessage v-if="changes.message.value !== undefined" :dismiss-label="t('web.list.dismiss')"
    @dismiss="changes.dismiss()">
    <span class="record-message">
      <span>{{ changes.message.value }}</span>
      <UiButton v-if="actions?.deactivateInstead.value !== undefined" variant="secondary"
        :label="t('web.record.deactivate')" :disabled="changes.busy.value" @click="actions.deactivateInstead.value()" />
    </span>
  </UiMessage>
</template>

<style scoped>
.record-message {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: var(--app-space-3);
}
</style>
