<script setup lang="ts">
import { decimal, FormActions, FormStatus, maxLength, required, useForm } from '@/shared/form';
import { parseDecimalInput } from '@/shared/format';
import { useText } from '@/shared/i18n';
import { UiDialog, UiTextField } from '@/shared/ui';
import { demoApi } from './demoServer';

/** A form in a dialog (W00.7): closing with changes asks first. */
defineProps<{ open: boolean }>();
const emit = defineEmits<{ close: []; created: [] }>();
const { t, locale } = useText();

const form = useForm({
  id: 'demo-create',
  initial: { name: '', quantity: '' },
  rules: { name: [required(), maxLength(40)], quantity: [required(), decimal({ fractionDigits: 4 })] },
  save: (values) => demoApi.create({
    name: values.name.trim(), quantity: Number(parseDecimalInput(locale.value, values.quantity)),
  }),
});

async function close(): Promise<void> {
  if (await form.confirmDiscard()) {
    emit('close');
  }
}

async function submit(): Promise<void> {
  if (await form.submit() !== undefined) {
    form.reset();
    emit('created');
  }
}
</script>

<template>
  <UiDialog :open="open" :title="t('web.demo.new')" :close-label="t('web.dialog.close')" @close="close">
    <form id="demo-create-form" novalidate @submit.prevent="submit">
      <UiTextField v-bind="form.bind('name')" :label="t('web.demo.name')" />
      <UiTextField v-bind="form.bind('quantity')" :label="t('web.demo.quantity')" inputmode="decimal" />
      <FormStatus :form="form" />
      <FormActions :form="form" @cancel="close" />
    </form>
  </UiDialog>
</template>
