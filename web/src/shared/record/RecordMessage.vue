<script setup lang="ts">
import { useText } from '@/shared/i18n';
import { UiButton, UiMessage } from '@/shared/ui';

/**
 * W00.7, W08.3: why the last change of a listed record did not happen, above the list; pass `RecordActions` or
 * `RecordChanges`. After a deletion refused because the record is in use it offers to deactivate it instead.
 */
defineProps<{ changes: {
  readonly message: { readonly value: string | undefined };
  /** The list is still read again after the refusal: the offer waits for it. */
  readonly busy: { readonly value: boolean };
  dismiss(): void;
  readonly deactivateInstead?: { readonly value: (() => Promise<void>) | undefined };
}; }>();
const { t } = useText();
</script>

<template>
  <UiMessage v-if="changes.message.value !== undefined" :dismiss-label="t('web.list.dismiss')"
    @dismiss="changes.dismiss()">
    <span class="record-message">
      <span>{{ changes.message.value }}</span>
      <UiButton v-if="changes.deactivateInstead?.value !== undefined" variant="secondary"
        :label="t('web.record.deactivate')" :disabled="changes.busy.value" @click="changes.deactivateInstead.value()" />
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
