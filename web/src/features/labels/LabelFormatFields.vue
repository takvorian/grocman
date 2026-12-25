<script setup lang="ts">
import type { Form } from '@/shared/form';
import { enumKey, textKey, useText, type TextKey } from '@/shared/i18n';
import { LABEL_LAYOUTS } from '@/shared/i18n/dynamicKeys';
import { UiCheckbox, UiDecimalField, UiSelectField, UiTextField } from '@/shared/ui';
import type { FormatNumber, LabelFormatForm } from './labelFormatForm';
import type { LabelFormat } from './labelsApi';
import { MEASURE_FRACTION_DIGITS, TEXT_LINES } from './limits';

/** W27.5: the fields of a label format, the same for a new one (dialog) and the chosen one (panel). */
defineProps<{ form: Form<LabelFormatForm, LabelFormat> }>();
const { t } = useText();

interface NumberField {
  field: FormatNumber;
  label: TextKey;
  whole?: boolean;
}
/** The numbers in the groups of a sheet: itself, how it is divided, one label. */
const GROUPS: { title: TextKey; fields: NumberField[] }[] = [
  { title: textKey('web.labels.formats.sheet'), fields: [
    { field: 'pageWidth', label: textKey('web.labels.formats.pageWidth') },
    { field: 'pageHeight', label: textKey('web.labels.formats.pageHeight') },
    { field: 'marginLeft', label: textKey('web.labels.formats.marginLeft') },
    { field: 'marginTop', label: textKey('web.labels.formats.marginTop') },
  ] },
  { title: textKey('web.labels.formats.division'), fields: [
    { field: 'columns', label: textKey('web.labels.formats.columns'), whole: true },
    { field: 'rows', label: textKey('web.labels.formats.rows'), whole: true },
    { field: 'gapHorizontal', label: textKey('web.labels.formats.gapHorizontal') },
    { field: 'gapVertical', label: textKey('web.labels.formats.gapVertical') },
  ] },
  { title: textKey('web.labels.formats.label'), fields: [
    { field: 'labelWidth', label: textKey('web.labels.formats.labelWidth') },
    { field: 'labelHeight', label: textKey('web.labels.formats.labelHeight') },
    { field: 'qrSize', label: textKey('web.labels.formats.qrSize') },
    { field: 'fontSize', label: textKey('web.labels.formats.fontSize') },
  ] },
];
const lineOptions = TEXT_LINES.map((lines) => ({ value: String(lines), label: String(lines) }));
</script>

<template>
  <UiTextField v-bind="form.bind('name')" :label="t('web.labels.formats.name')" required />
  <fieldset v-for="group in GROUPS" :key="group.title" class="label-format-group">
    <legend>{{ t(group.title) }}</legend>
    <UiDecimalField v-for="{ field, label, whole } in group.fields" :key="field" v-bind="form.bind(field)"
      :label="t(label)" :fraction-digits="whole ? 0 : MEASURE_FRACTION_DIGITS" :min="0" required />
  </fieldset>
  <fieldset class="label-format-group">
    <legend>{{ t('web.labels.formats.text') }}</legend>
    <UiSelectField v-bind="form.bind('layout')" :label="t('web.labels.formats.layout')"
      :options="LABEL_LAYOUTS.map((value) => ({ value, label: t(enumKey('LabelLayout', value)) }))" />
    <UiSelectField v-bind="form.bind('textLines')" :label="t('web.labels.formats.textLines')" :options="lineOptions" />
  </fieldset>
  <UiCheckbox v-bind="form.bind<boolean>('showBorder')" :label="t('web.labels.formats.showBorder')" />
  <UiCheckbox v-bind="form.bind<boolean>('active')" :label="t('web.labels.formats.active')" />
</template>

<style scoped>
.label-format-group {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(min(100%, 9rem), 1fr));
  gap: var(--app-space-3);
  align-items: start;
  margin: 0;
  padding: var(--app-space-3);
  border: 1px solid var(--app-border);
  border-radius: var(--app-radius);
}

.label-format-group > legend {
  padding: 0 var(--app-space-2);
  font-weight: 600;
}
</style>
