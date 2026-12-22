<script setup lang="ts">
import { computed } from 'vue';
import { openConfirmation } from '@/shared/composables/confirmation';
import { useStoredArguments } from '@/shared/form/storedArguments';
import { useText } from '@/shared/i18n';
import { UiButton, UiDialog } from '@/shared/ui';

/** W00.7: shows the question asked through `confirm()` (delete, discard changes) as a modal dialog. */
const { t } = useText();
const written = useStoredArguments();
const question = openConfirmation();
const request = computed(() => question.value?.request);
const args = computed(() => written(request.value?.args ?? []));
</script>

<template>
  <UiDialog
    v-if="request !== undefined"
    open
    :title="t(request.title, args)"
    :close-label="t('web.dialog.close')"
    size="small"
    role="alertdialog"
    @close="question?.answer(false)"
  >
    <p class="confirmation__message">{{ t(request.message, args) }}</p>
    <template #footer>
      <UiButton variant="secondary" :label="t(request.cancel)" @click="question?.answer(false)" />
      <UiButton
        :variant="request.destructive === true ? 'danger' : 'primary'"
        :label="t(request.confirm)"
        @click="question?.answer(true)"
      />
    </template>
  </UiDialog>
</template>

<style scoped>
.confirmation__message {
  margin: 0;
}
</style>
