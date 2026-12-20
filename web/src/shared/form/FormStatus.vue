<script setup lang="ts" generic="T extends object, R">
import { useText } from '@/shared/i18n';
import { UiButton, UiMessage } from '@/shared/ui';
import type { Form } from './useForm';

/**
 * W00.7: the message of a form – errors without a field, a failure of the server, or the conflict (409) with
 * "reload". Put it above the form's buttons.
 */
defineProps<{ form: Form<T, R> }>();
const { t } = useText();
</script>

<template>
  <div class="form-status" aria-live="polite">
    <UiMessage v-if="form.message.value !== undefined">
      <span class="form-status__content">
        <span>{{ form.message.value.text }}</span>
        <UiButton v-if="form.message.value.conflict" variant="secondary" icon="reload" :label="t('web.form.reload')"
          @click="form.reload()" />
      </span>
    </UiMessage>
  </div>
</template>

<style scoped>
.form-status:empty {
  display: none;
}

.form-status__content {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: var(--app-space-3);
}
</style>
