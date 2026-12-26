<script setup lang="ts">
import { computed } from 'vue';
import type { Form } from '@/shared/form';
import { useText } from '@/shared/i18n';
import { ReferenceFailure } from '@/shared/record';
import { UiSelectField } from '@/shared/ui';
import { useMarkedFields } from './givenValues';
import { LIST_OF, type ProductChoices } from './productChoices';
import type { ProductForm, ReferenceField } from './productForm';
import type { Product } from './productsApi';

/** A choice among the records of one list; `reportsFailure`: the first field of the list says that it did not load. */
const props = defineProps<{
  form: Form<ProductForm, Product>;
  choices: ProductChoices;
  /** The field of the form. */
  name: ReferenceField;
  label: string;
  /** The first option: what "nothing chosen" means. */
  none: string;
  reportsFailure?: boolean;
  required?: boolean;
}>();
const { t } = useText();
const { bind } = useMarkedFields(() => props.form);
const list = computed(() => props.choices.lists[LIST_OF[props.name]]);
const loading = computed(() => list.value.loading.value && list.value.records.value === undefined);
</script>

<template>
  <ReferenceFailure v-if="reportsFailure" :list="list" :text="t('web.products.choice.failed', [label])"
    :next-field="form.idOf(name)" />
  <UiSelectField v-bind="bind(name)" :label="label" :options="choices.options(name)" :required="required"
    :placeholder="loading ? t('web.products.choice.loading') : none" />
</template>
