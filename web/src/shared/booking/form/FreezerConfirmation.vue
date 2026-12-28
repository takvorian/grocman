<script setup lang="ts">
import type { FieldBinding } from '@/shared/form';
import { useText } from '@/shared/i18n';
import { UiCheckbox, UiMessage } from '@/shared/ui';

/**
 * FM-BK-12: asks for the confirmation that a product which is not meant for freezing goes into a freezer
 * (`useFreezerConfirmations`). It appears while the user is elsewhere in the form, so it is announced.
 */
defineProps<{
  /** `form.bind<boolean>('lines[0].confirmNotFreezable')`. */
  confirmation: FieldBinding<boolean>;
  product: string;
}>();
const { t } = useText();
</script>

<template>
  <div class="freezer-confirmation">
    <UiMessage politeness="polite">{{ t('web.booking.freezer.notFreezable', [product]) }}</UiMessage>
    <UiCheckbox v-bind="confirmation" :label="t('web.booking.freezer.confirm')" />
  </div>
</template>

<style scoped>
.freezer-confirmation {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-2);
}
</style>
