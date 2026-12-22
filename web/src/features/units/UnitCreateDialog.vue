<script setup lang="ts">
import { FormActions, FormStatus, useForm, type LeaveRequests } from '@/shared/form';
import { useText } from '@/shared/i18n';
import { UiDialog } from '@/shared/ui';
import UnitFields from './UnitFields.vue';
import { NEW_UNIT, UNIT_RULES, unitBody } from './unitForm';
import { createUnit, type Unit } from './unitsApi';

/** W07.1: a new unit; the page chooses it afterwards, so that its conversions can follow. */
defineProps<{ open: boolean }>();
const emit = defineEmits<{ close: []; created: [unit: Unit, save: LeaveRequests] }>();
const { t } = useText();

const form = useForm({
  id: 'unit-create',
  initial: NEW_UNIT,
  rules: UNIT_RULES,
  save: (values) => createUnit(unitBody(values)),
});

/** W00.7: not while the save runs: its answer decides (it closes the dialog, or says why it was refused). */
async function close(): Promise<void> {
  if (!form.busy.value && await form.confirmDiscard()) {
    emit('close');
  }
}

async function submit(): Promise<void> {
  const unit = await form.submit();
  if (unit !== undefined) {
    form.load(NEW_UNIT);
    emit('created', unit, form);
  }
}
</script>

<template>
  <UiDialog :open="open" :title="t('web.units.create.title')" :close-label="t('web.dialog.close')" @close="close">
    <form class="unit-create" novalidate @submit.prevent="submit">
      <UnitFields :form="form" />
      <FormStatus :form="form" />
      <FormActions :form="form" :save-label="t('web.units.create.submit')" @cancel="close" />
    </form>
  </UiDialog>
</template>

<style scoped>
.unit-create {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-4);
}
</style>
