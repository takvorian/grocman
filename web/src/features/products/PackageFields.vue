<script setup lang="ts">
import { computed } from 'vue';
import type { Form } from '@/shared/form';
import { toApiNumber } from '@/shared/format';
import { useText } from '@/shared/i18n';
import { ReferenceFailure } from '@/shared/record';
import { UiCheckbox, UiDecimalField, UiSelectField } from '@/shared/ui';
import { useConversionText } from '@/shared/units';
import { reasonOf } from './barcodeRows';
import { PACKAGE, type CreationForm } from './creationForm';
import { useMarkedFields } from './givenValues';
import { AMOUNT } from './limits';
import type { Suggestion } from './lookupApi';
import type { ProductChoices } from './productChoices';
import type { Product } from './productsApi';
import ProductSection from './ProductSection.vue';
import type { RecordChoice } from './recordChoice';

/**
 * W05.3: what one package with the barcode contains, the conversion the server makes of it (FM-P-4, D40 e) or why it
 * makes none, and whether the picture the barcode search found is taken over. The picture itself can be shown only then:
 * the page loads pictures from its own server alone.
 */
const props = defineProps<{
  form: Form<CreationForm, Product>;
  choices: ProductChoices;
  unitChoice: RecordChoice;
  /** The barcode entered; nothing to say without one. */
  code: string;
  suggestion: Suggestion | undefined;
}>();
const takePicture = defineModel<boolean>('takePicture', { required: true });
const { t } = useText();
const { bind } = useMarkedFields(() => props.form);
const text = useConversionText();

const hasPicture = computed(() => props.suggestion?.pictureAddress !== undefined);
const units = computed(() => props.choices.lists.units.records.value ?? []);
const unitOf = (id: string) => units.value.find((unit) => String(unit.id) === id);
const purchaseUnit = computed(() => unitOf(props.form.values.purchaseUnitId));

const conversion = computed(() => {
  const { stockUnitId, barcodes: [{ amount, unitId }] } = props.form.values;
  const [stockUnit, unit] = [unitOf(stockUnitId), unitOf(unitId)];
  const packageUnit = purchaseUnit.value ?? stockUnit;
  const factor = toApiNumber(amount);
  if (packageUnit === undefined || stockUnit === undefined || factor === undefined || (factor ?? 0) < 0) {
    return undefined; // not entered yet, or an error at the field
  }
  switch (reasonOf({ unit: factor === null ? undefined : unit }, { purchaseUnit: purchaseUnit.value, stockUnit }, units.value)) {
    case 'SAME_UNIT': return t('web.products.barcodes.reason.sameUnit', [packageUnit.name]);
    case 'MEASURE': return t('web.products.barcodes.reason.measure', [packageUnit.name]);
    case 'NO_PACKAGE_UNIT': return t('web.lookup.package.needsPurchaseUnit');
    case 'NO_CONTENT': return t('web.products.barcodes.reason.noContent');
    default: return unit === undefined || factor === null ? undefined
      : text.equation({ fromUnit: packageUnit, toUnit: unit, factor });
  }
});
const contentHint = computed(() => (purchaseUnit.value === undefined ? t('web.products.barcodes.contentHint')
  : t('web.products.barcodes.contentHintUnit', [purchaseUnit.value.name])));
</script>

<template>
  <ProductSection :title="t('web.lookup.package.title')">
    <p v-if="code === ''" class="package-fields__note">{{ t('web.lookup.package.noBarcode') }}</p>
    <template v-else>
      <p class="package-fields__note">{{ t('web.lookup.package.barcode', [code]) }} {{ contentHint }}</p>
      <ReferenceFailure :list="choices.lists.units" :text="t('web.units.conversion.unitsFailed')"
        :next-field="form.idOf(PACKAGE.unitId)" />
      <div class="package-fields__content">
        <UiDecimalField v-bind="bind(PACKAGE.amount)"
          :label="t('web.products.barcodes.amount')" :fraction-digits="AMOUNT.fractionDigits" :min="0" />
        <UiSelectField v-bind="bind(PACKAGE.unitId)"
          :label="t('web.products.barcodes.unit')" :options="unitChoice.options.value"
          :placeholder="t('web.products.barcodes.noUnit')" />
      </div>
      <p v-if="conversion !== undefined" class="package-fields__conversion" role="status">
        {{ t('web.lookup.package.conversion', [conversion]) }}
      </p>
      <UiCheckbox v-if="hasPicture" :id="form.idOf('takePicture')" v-model="takePicture"
        :label="t('web.lookup.picture.take', [suggestion?.source.service ?? ''])" :hint="t('web.lookup.picture.hint')" />
    </template>
    <p v-if="!hasPicture" class="package-fields__note">{{ t('web.products.picture.afterCreating') }}</p>
  </ProductSection>
</template>

<style scoped>
.package-fields__note,
.package-fields__conversion {
  margin: 0;
  overflow-wrap: anywhere;
}

.package-fields__note {
  color: var(--app-text-muted);
}

.package-fields__content {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(min(100%, 10rem), 1fr));
  gap: var(--app-space-3);
  align-items: start;
}
</style>
