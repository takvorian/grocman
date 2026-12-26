<script setup lang="ts">
import { computed, shallowRef, useId } from 'vue';
import { keepingFocus } from '@/shared/composables/focusReturn';
import { TRY_AGAIN, useStoredMessages, type StoredText } from '@/shared/form';
import { useText } from '@/shared/i18n';
import { UiButton, UiMessage } from '@/shared/ui';
import type { RecordChanges } from './recordChanges';

/**
 * W00.7, W08.3: why the last change of a listed record did not happen, once per list, above its table and its order.
 * With `actions` a deletion refused because the record is in use offers to deactivate it instead, once the list has
 * been read again. While that runs the message stays with its button, which has the focus (Q-UX-1).
 */
const props = defineProps<{
  changes: Pick<RecordChanges, 'busy' | 'stored' | 'dismiss'>;
  actions?: { readonly deactivateInstead: { readonly value: (() => Promise<void>) | undefined } };
}>();
const { t } = useText();
const messages = useStoredMessages();
const messageId = useId();
/** The message whose offer the user has taken, until that is done: the change itself takes the message away at once. */
const accepted = shallowRef<StoredText>();
const message = computed(() => {
  const stored = props.changes.stored.value ?? accepted.value;
  return stored === undefined ? undefined : messages.text(stored, TRY_AGAIN);
});

function dismiss(): void {
  accepted.value = undefined;
  props.changes.dismiss();
}

function deactivate(): Promise<void> {
  return keepingFocus(async () => {
    accepted.value = props.changes.stored.value;
    try {
      await props.actions?.deactivateInstead.value?.();
    } finally {
      accepted.value = undefined;
    }
  }, () => (props.changes.stored.value === undefined ? undefined : messageId));
}
</script>

<template>
  <UiMessage v-if="message !== undefined" :dismiss-label="t('web.list.dismiss')" @dismiss="dismiss">
    <span :id="messageId" class="record-message" tabindex="-1">
      <span>{{ message }}</span>
      <UiButton v-if="accepted !== undefined || actions?.deactivateInstead.value !== undefined" variant="secondary"
        :label="t('web.record.deactivate')" :busy="accepted !== undefined" :blocked="changes.busy.value"
        @click="deactivate" />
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
