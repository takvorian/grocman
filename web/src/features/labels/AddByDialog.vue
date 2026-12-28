<script setup lang="ts">
import { computed, watch } from 'vue';
import { calendarDate, FormActions, FormStatus, required, useForm, wholeNumber } from '@/shared/form';
import { useFormat } from '@/shared/format';
import { textKey, useText } from '@/shared/i18n';
import { ReferenceFailure, useReferenceList, type ReferenceList } from '@/shared/record';
import { useReading } from '@/shared/composables/useReading';
import { UiCheckbox, UiDateField, UiDecimalField, UiDialog, UiSelectField, type ChoiceOption } from '@/shared/ui';
import { MAX_COPIES, MAX_LIST_PRODUCTS } from './limits';
import type { PrintList } from './printList';
import { ScanGuard } from '@/shared/scan';
import {
  findProducts, isEmpty, isTooMany, loadLocations, loadProductGroups, loadTags, newItems, NO_CRITERIA, type Criteria,
} from './productsToAdd';

/**
 * W27.1 "add by …", FM-QR-4: puts all active products with something in common on the print list. It says beforehand how
 * many there are; those already listed keep their number of labels. Only the button adds, never Enter, and a scan does
 * nothing here (`ScanGuard`). One instance per opening.
 */
const props = defineProps<{ list: PrintList }>();
const emit = defineEmits<{ close: []; added: [added: number, listed: number] }>();
const { t } = useText();
const format = useFormat();

type AddByForm = Criteria & { copies: string };
const groups = useReferenceList(loadProductGroups);
const locations = useReferenceList(loadLocations);
const tags = useReferenceList(loadTags);

const form = useForm<AddByForm, { added: number; listed: number } | 'none' | 'tooMany'>({
  id: 'labels-add-by',
  initial: { ...NO_CRITERIA, copies: '1' },
  rules: { createdSince: [calendarDate()], copies: [required(), wholeNumber({ min: 1, max: MAX_COPIES })] },
  async save(values) {
    const { products, total: matching } = await findProducts(values, MAX_LIST_PRODUCTS);
    if (matching === 0 || isTooMany(matching)) {
      void found.load(); // the dialog says so, and stays
      return matching === 0 ? 'none' : 'tooMany';
    }
    const entries = await props.list.rows();
    const items = newItems(products, entries, Number(values.copies));
    if (items.length > 0) {
      const result = await props.list.add(items);
      if (!result.done) {
        throw result.error;
      }
    }
    return { added: items.length, listed: products.length - items.length };
  },
});

const chosen = computed(() => !isEmpty(form.values));
const found = useReading((signal) => findProducts(form.values, 1, signal));
watch(() => [form.values.productGroupId, form.values.locationId, form.values.keyId, form.values.withoutBarcode,
  form.values.createdSince], () => {
  if (chosen.value && calendarDate()(form.values.createdSince, { values: form.values }) === undefined) {
    void found.load();
  }
});
const total = computed(() => (chosen.value ? found.value.value?.total : undefined));
const count = computed(() => {
  if (!chosen.value) {
    return t('web.labels.addBy.chooseFirst');
  }
  if (found.failed.value) {
    return t('web.labels.addBy.countFailed');
  }
  if (total.value === undefined) {
    return t('web.labels.addBy.counting');
  }
  return isTooMany(total.value)
    ? t('web.labels.addBy.tooMany', [format.number(total.value), format.number(MAX_LIST_PRODUCTS)])
    : t('web.labels.addBy.count', [format.number(total.value)]);
});

function optionsOf(list: ReferenceList<{ id: number; name: string; active: boolean }>): ChoiceOption[] {
  return (list.records.value ?? []).map(({ id, name, active }) => ({ value: String(id),
    label: active ? name : t('web.labels.inactive', [name]) }));
}

async function close(): Promise<void> {
  if (await form.confirmDiscard()) {
    emit('close');
  }
}

async function submit(): Promise<void> {
  if (!chosen.value) {
    document.getElementById(form.idOf('productGroupId'))?.focus();
    return;
  }
  const result = await form.submit();
  if (typeof result === 'object') {
    emit('added', result.added, result.listed);
  }
}
</script>

<template>
  <UiDialog open :title="t('web.labels.addBy.title')" :close-label="t('web.dialog.close')" @close="close">
    <form class="add-by" novalidate @submit.prevent="submit">
      <ScanGuard :text="textKey('web.labels.scan.afterDialog')" />
      <p class="add-by__hint">{{ t('web.labels.addBy.explanation') }}</p>
      <ReferenceFailure :list="groups" :text="t('web.labels.addBy.choicesFailed', [t('web.labels.addBy.group')])"
        :next-field="form.idOf('productGroupId')" />
      <UiSelectField v-bind="form.bind('productGroupId')" :label="t('web.labels.addBy.group')"
        :options="optionsOf(groups)" :placeholder="t('web.labels.addBy.any')" />
      <ReferenceFailure :list="locations" :text="t('web.labels.addBy.choicesFailed', [t('web.labels.addBy.location')])"
        :next-field="form.idOf('locationId')" />
      <UiSelectField v-bind="form.bind('locationId')" :label="t('web.labels.addBy.location')"
        :options="optionsOf(locations)" :placeholder="t('web.labels.addBy.any')" />
      <ReferenceFailure :list="tags" :text="t('web.labels.addBy.choicesFailed', [t('web.labels.addBy.tag')])"
        :next-field="form.idOf('keyId')" />
      <UiSelectField v-bind="form.bind('keyId')" :label="t('web.labels.addBy.tag')" :options="optionsOf(tags)"
        :placeholder="t('web.labels.addBy.any')" />
      <UiDateField v-bind="form.bind('createdSince')" :label="t('web.labels.addBy.createdSince')" />
      <UiCheckbox v-bind="form.bind<boolean>('withoutBarcode')" :label="t('web.labels.addBy.withoutBarcode')" />
      <UiDecimalField v-bind="form.bind('copies')" :label="t('web.labels.addBy.copies')" :fraction-digits="0" :min="1"
        :max="MAX_COPIES" required />
      <p role="status">{{ count }}</p>
      <FormStatus :form="form" />
      <FormActions :form="form" :save-label="t('web.labels.addBy.add')" @cancel="close" />
    </form>
  </UiDialog>
</template>

<style scoped>
.add-by {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-3);
}

.add-by p {
  margin: 0;
}

.add-by__hint {
  color: var(--app-text-muted);
  font-size: 0.875rem;
}
</style>
