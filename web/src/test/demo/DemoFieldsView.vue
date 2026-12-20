<script setup lang="ts">
import { FormActions, FormStatus, required, useForm } from '@/shared/form';
import { textKey, useText } from '@/shared/i18n';
import {
  UiCheckbox, UiDateField, UiDecimalField, UiMultiSelect, UiSelectField, UiTextArea, UiTextField,
} from '@/shared/ui';
import { CATEGORIES, demoApi } from './demoServer';

/** Every field component of the UI kit bound to one form; the server rejects every field (W00.7). */
const { t } = useText();
const form = useForm({
  id: 'demo-fields',
  initial: { text: '', note: '', category: '', active: false, quantity: '', bestBefore: '',
    categories: [] as string[], withExtra: false, extra: '' },
  /** A conditional field: required while shown, not checked while hidden. */
  rules: { extra: [required()] },
  labels: { extra: textKey('web.demo.lines') },
  save: (values) => demoApi.checkFields(values),
});
const categories = CATEGORIES.map((category) => ({ value: category, label: category }));
</script>

<template>
  <form novalidate @submit.prevent="form.submit()">
    <UiTextField v-bind="form.bind('text')" :label="t('web.demo.name')" />
    <UiTextArea v-bind="form.bind('note')" :label="t('web.demo.note')" />
    <UiSelectField v-bind="form.bind('category')" :label="t('web.demo.category')" :options="categories" />
    <UiCheckbox v-bind="form.bind<boolean>('active')" :label="t('web.demo.active')" />
    <UiDecimalField v-bind="form.bind('quantity')" :label="t('web.demo.quantity')" :fraction-digits="4" />
    <UiDateField v-bind="form.bind('bestBefore')" :label="t('web.demo.bestBefore')" />
    <UiMultiSelect v-bind="form.bind<readonly string[]>('categories')" :label="t('web.demo.categories')"
      :options="categories" />
    <UiCheckbox v-bind="form.bind<boolean>('withExtra')" :label="t('web.demo.addLine')" />
    <UiTextField v-if="form.values.withExtra" v-bind="form.bind('extra')" :label="t('web.demo.lines')" />
    <FormStatus :form="form" />
    <FormActions :form="form" />
  </form>
</template>
