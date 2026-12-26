<script setup lang="ts">
import { computed } from 'vue';
import type { Form } from '@/shared/form';
import { enumKey, useText } from '@/shared/i18n';
import { CHILL_MODES, DUE_TYPES } from '@/shared/i18n/dynamicKeys';
import { ReferenceFailure } from '@/shared/record';
import {
  UiCheckbox, UiDecimalField, UiMultiSelect, UiSelectField, UiTextArea, UiTextField,
} from '@/shared/ui';
import { useMarkedFields } from './givenValues';
import { AMOUNT, MAX_DAYS } from './limits';
import NutritionFields from './NutritionFields.vue';
import NutritionPerUnit from './NutritionPerUnit.vue';
import type { ProductChoices } from './productChoices';
import { DUE_DAYS, type ProductForm } from './productForm';
import type { Product } from './productsApi';
import ProductSection from './ProductSection.vue';
import ReferenceSelect from './ReferenceSelect.vue';

/**
 * W04.2: the master data of a product by group, the same for a new one, a copy and the one shown (`product`). W05.2:
 * `essential` leaves out all but the most important fields and those that were filled in for the user; it also says where
 * their values come from (`provideFieldMarks`).
 */
const props = defineProps<{ form: Form<ProductForm, Product>; choices: ProductChoices; product?: Product;
  essential?: boolean }>();
defineSlots<{
  /** In place of the nutrition table. */
  nutrition?: () => unknown;
}>();
const { t } = useText();
const { bind, isRevealed } = useMarkedFields(() => props.form);
/** Whether a field that is not among the most important ones is on the page. */
const shows = (path: string): boolean => !props.essential || isRevealed(path);
const showsDueType = computed(() => shows('dueType'));
const showsChilling = computed(() => shows('chillMode'));
const values = computed(() => props.form.values);

const dueTypes = computed(() => DUE_TYPES.map((type) => ({ value: type, label: t(enumKey('DueType', type)) })));
/** D35: without a due date nothing is counted from it; the mode stays in the choice while it is chosen, with the reason. */
const chillModes = computed(() => CHILL_MODES
  .filter((mode) => mode !== 'DAYS_BEFORE_DUE' || !values.value.neverExpires || values.value.chillMode === mode)
  .map((mode) => ({ value: mode, label: t(enumKey('ChillMode', mode)) })));
const noTags = computed(() => props.choices.lists.tags.records.value !== undefined
  && props.choices.tagOptions.value.length === 0);

/** The shelf life of a package just bought is asked for first; the others with all fields. */
const dueDays = computed(() => DUE_DAYS.filter(({ field }) => field === 'defaultDueDays' || shows(field)));

function inStockUnit(label: string): string {
  const unit = props.choices.stockUnit.value;
  return unit === undefined ? label : t('web.products.inUnit', [label, unit]);
}

/** Whether the chill mode fits depends on the due date (D35). */
function recheckChilling(): void {
  props.form.touch('chillMode');
}
</script>

<template>
  <div class="product-fields">
    <div class="product-fields__column">
      <ProductSection :title="t('web.products.general.title')">
        <UiTextField v-bind="bind('name')" :label="t('web.products.name')" autocomplete="off" required />
        <ReferenceSelect :form="form" :choices="choices" name="productGroupId" reports-failure
          :label="t('web.products.group')" :none="t('web.products.noGroup')" />
        <ReferenceSelect v-if="!essential" :form="form" :choices="choices" name="parentProductId" reports-failure
          :label="t('web.products.parent')" :none="t('web.products.noParent')" />
        <UiTextArea v-bind="bind('description')" :label="t('web.products.description')" :rows="2" />
        <template v-if="!essential">
          <ReferenceFailure :list="choices.lists.tags" :text="t('web.products.choice.failed', [t('web.products.tags.label')])"
            :next-field="form.idOf('keyIds')" />
          <p v-if="noTags" class="product-fields__note">{{ t('web.products.tags.none') }}</p>
          <UiMultiSelect v-else v-bind="form.bind<readonly string[]>('keyIds')" :label="t('web.products.tags.label')"
            :options="choices.tagOptions.value" />
          <UiCheckbox v-bind="form.bind<boolean>('active')" :label="t('web.products.active')" />
          <UiCheckbox v-bind="form.bind<boolean>('stockTracked')" :label="t('web.products.stockTracked')"
            :hint="t('web.products.stockTrackedHint')" />
          <UiCheckbox v-bind="form.bind<boolean>('checkStockInRecipes')" :label="t('web.products.checkStockInRecipes')" />
          <UiCheckbox v-bind="form.bind<boolean>('freezable')" :label="t('web.products.freezable')" />
        </template>
      </ProductSection>
      <ProductSection :title="t('web.products.storage.title')">
        <ReferenceSelect :form="form" :choices="choices" name="defaultLocationId" reports-failure
          :label="t('web.products.storage.defaultLocation')" :none="t('web.products.storage.noLocation')" />
        <ReferenceSelect :form="form" :choices="choices" name="consumeLocationId"
          :label="t('web.products.storage.consumeLocation')" :none="t('web.products.storage.noLocation')" />
        <UiCheckbox v-if="!essential" v-bind="form.bind<boolean>('moveOnOpen')" :label="t('web.products.storage.moveOnOpen')" />
      </ProductSection>
    </div>
    <div class="product-fields__column">
      <ProductSection :title="t('web.products.amounts.title')">
        <ReferenceSelect :form="form" :choices="choices" name="stockUnitId" reports-failure required
          :label="t('web.products.amounts.stockUnit')" :none="t('web.products.amounts.chooseUnit')" />
        <ReferenceSelect :form="form" :choices="choices" name="purchaseUnitId"
          :label="t('web.products.amounts.purchaseUnit')" :none="t('web.products.amounts.noUnit')" />
        <ReferenceSelect v-if="!essential" :form="form" :choices="choices" name="consumeUnitId"
          :label="t('web.products.amounts.consumeUnit')" :none="t('web.products.amounts.noUnit')" />
        <template v-if="values.stockTracked">
          <UiDecimalField v-bind="form.bind('minStockAmount')" :label="inStockUnit(t('web.products.minStock'))"
            :fraction-digits="AMOUNT.fractionDigits" :min="0" />
          <UiCheckbox v-if="!essential" v-bind="form.bind<boolean>('openedCountsAsMissing')"
            :label="t('web.products.amounts.openedCountsAsMissing')" />
        </template>
        <UiDecimalField v-if="!essential" v-bind="form.bind('quickConsumeAmount')" :min="0" :fraction-digits="AMOUNT.fractionDigits"
          :label="inStockUnit(t('web.products.amounts.quickConsume'))" />
        <ReferenceSelect :form="form" :choices="choices" name="defaultStoreId" reports-failure
          :label="t('web.products.store')" :none="t('web.products.noStore')" />
        <ReferenceSelect v-if="!essential" :form="form" :choices="choices" name="defaultContainerTypeId" reports-failure
          :label="t('web.products.amounts.containerType')" :none="t('web.products.amounts.noContainerType')" />
        <UiDecimalField v-if="!essential" v-bind="form.bind('tareWeight')" :label="t('web.products.amounts.tareWeight')" :min="0"
          :fraction-digits="AMOUNT.fractionDigits" :hint="t('web.products.amounts.tareHint')" />
      </ProductSection>
      <ProductSection :title="t('web.products.shelfLife.title')">
        <UiSelectField v-if="showsDueType" v-bind="bind('dueType')" :label="t('web.products.shelfLife.dueType')" :options="dueTypes" />
        <UiCheckbox v-bind="bind<boolean>('neverExpires', t('web.products.shelfLife.neverExpiresHint'))"
          :label="t('web.products.shelfLife.neverExpires')" @update:model-value="recheckChilling" />
        <div v-if="!values.neverExpires" class="product-fields__days">
          <UiDecimalField v-for="{ field, label } in dueDays" :key="field" :label="t(label)"
            v-bind="bind(field)"
            :fraction-digits="0" :min="0" :max="MAX_DAYS" />
        </div>
        <UiSelectField v-if="showsChilling" v-bind="bind('chillMode')" :label="t('web.products.shelfLife.chillMode')"
          :options="chillModes" />
        <UiDecimalField v-if="showsChilling && values.chillMode !== 'NONE'" v-bind="bind('chillDays')" :fraction-digits="0" :min="0"
          :max="MAX_DAYS" :label="t('web.products.shelfLife.chillDays')" required />
      </ProductSection>
    </div>
  </div>
  <slot name="nutrition">
    <ProductSection :title="t('web.products.nutrition.title')">
      <NutritionFields :form="form" :choices="choices" :product="product" />
      <NutritionPerUnit v-if="product !== undefined" :product="product" />
    </ProductSection>
  </slot>
</template>

<style scoped>
.product-fields {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(min(100%, 22rem), 1fr));
  gap: var(--app-space-4);
  align-items: start;
}

.product-fields__column {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-4);
  min-width: 0;
}

.product-fields__days {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(10rem, 1fr));
  gap: var(--app-space-3);
  align-items: end;
}

.product-fields__note {
  margin: 0;
  color: var(--app-text-muted);
}
</style>
