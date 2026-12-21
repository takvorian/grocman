<script setup lang="ts" generic="T extends object, R">
import { useText } from '@/shared/i18n';
import { DIALOG_ACTIONS_CLASS, UiButton } from '@/shared/ui';
import type { Form } from './useForm';

/**
 * W00.7: the buttons at the end of every form – "cancel" (emits `cancel`; the page asks `form.confirmDiscard()` or
 * navigates, which asks by itself) and "save", a submit button that shows the running save. Labels can be replaced
 * (`saveLabel`: "Create", "Save and close").
 */
withDefaults(defineProps<{ form: Form<T, R>; saveLabel?: string; cancelLabel?: string }>(),
  { saveLabel: undefined, cancelLabel: undefined });
const emit = defineEmits<{ cancel: [] }>();
const { t } = useText();
</script>

<template>
  <div :class="['form-actions', DIALOG_ACTIONS_CLASS]">
    <UiButton variant="secondary" :label="cancelLabel ?? t('web.form.cancel')" @click="emit('cancel')" />
    <UiButton type="submit" :label="saveLabel ?? t('web.form.save')" :busy="form.busy.value" />
  </div>
</template>

<style scoped>
.form-actions {
  display: flex;
  flex-wrap: wrap;
  justify-content: flex-end;
  gap: var(--app-space-2);
}
</style>
