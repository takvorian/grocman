<script setup lang="ts">
import { computed } from 'vue';
import { AMOUNT, AmountFields, EffectList, FreezerConfirmation, lineOf, ShortageNote, useChangeTexts, useStockTexts } from '@/shared/booking/form';
import { useFormat } from '@/shared/format';
import { useText } from '@/shared/i18n';
import { PREFILLED_FIELD_CLASS, UiButton, UiCheckbox, UiDateField, UiDecimalField, UiSelectField } from '@/shared/ui';
import type { Split } from './split';
import { partAt } from './splitRequest';

/** W20.2, FM-BK-13: one part of a split: how much, where it goes and in what, and what the preview says becomes of it. */
const props = defineProps<{ split: Split; index: number }>();
const { t } = useText();
const format = useFormat();
const texts = useStockTexts();
const { changes } = useChangeTexts();
const { booking: { form, shortages }, product, rows, units, locations, containerTypes, freezer, effect } = props.split;

const part = computed(() => rows.items[props.index]);
const key = computed(() => rows.key(props.index));
const at = computed(() => {
  const path = partAt(props.index);
  return { amount: `${path}.amount`, unit: `${path}.unit`, locationId: `${path}.locationId`, opened: `${path}.opened`,
    containerTypeId: `${path}.containerTypeId`, tareWeight: `${path}.tareWeight`, dueDate: `${path}.dueDate`, confirmation: `${path}.confirmNotFreezable` };
});
const name = computed(() => t('web.bookings.split.part', [format.number(props.index + 1)]));
const shown = computed(() => props.split.partShown(props.index));
/** What differs from the entry although the user did not enter it. */
const dueMark = computed(() => {
  if (part.value?.dueDate === '') {
    if (form.values.stockEntryId === '') {
      return {}; // there is no entry yet to say anything about
    }
    // an entry without due date whose preview failed: the part may get one where it goes, and only the server knows
    return { hint: !part.value.answered && effect.failed.value ? t('web.booking.proposal.unknownDay') : t('web.bookings.correction.noDueDate') };
  }
  const isChanged = props.split.proposals.isProposed(at.value.dueDate) && shown.value !== undefined && shown.value.dueDate !== shown.value.dueDateOld;
  return isChanged ? { class: PREFILLED_FIELD_CLASS, hint: t('web.booking.proposal.hint') } : {};
});
/** FM-CT-2, D57: without a tare the server takes that of the type. */
const tareHint = computed(() => (part.value?.tareWeight === '' && part.value.containerTypeId !== '' ? t('web.bookings.split.tareOfType') : undefined));
const sentences = computed(() => (shown.value === undefined ? []
  : [t('web.bookings.split.becomes', [texts.amount(shown.value.stockAmount)]), ...changes(shown.value)]));
const shortage = computed(() => shortages.value.find(({ field }) => lineOf(field) === partAt(props.index)));
</script>

<template>
  <div v-if="part !== undefined" class="split-part" role="group" data-focus-home tabindex="-1" :aria-label="name">
    <div class="split-part__head">
      <strong aria-hidden="true">{{ name }}</strong>
      <UiButton v-if="rows.items.length > 1" variant="quiet" icon="close" :label="t('web.bookings.split.remove', [format.number(index + 1)])"
        :blocked="form.busy.value" @click="split.removePart(index)" />
    </div>
    <AmountFields :amount="form.bind(at.amount)" :unit="form.bind(at.unit)" :units="units.choices(at.unit)"
      :units-loading="units.isLoading(at.unit)" />
    <ShortageNote v-if="shortage !== undefined" :line="partAt(index)" :shortage="shortage" />
    <div class="split-part__fields">
      <UiSelectField v-bind="form.bind(at.locationId)" :label="t('web.booking.record.location')" :options="locations.options(part.locationId)"
        :placeholder="t('web.booking.record.choose')" required />
      <UiDateField v-if="product.details.value.value?.neverExpires !== true" v-bind="{ ...form.bind(at.dueDate), ...dueMark }"
        :label="t('web.booking.date.due')" />
    </div>
    <FreezerConfirmation v-if="freezer.isAsked(key)" :confirmation="form.bind<boolean>(at.confirmation)"
      :product="product.chosen.value?.name ?? ''" />
    <UiCheckbox v-bind="form.bind<boolean>(at.opened)" :label="t('web.bookings.split.opened')" />
    <div class="split-part__fields">
      <UiSelectField v-bind="form.bind(at.containerTypeId)" :label="t('web.booking.record.containerType')"
        :options="containerTypes.options(part.containerTypeId)" :placeholder="t('web.booking.record.none')" />
      <UiDecimalField v-bind="form.bind(at.tareWeight)" :fraction-digits="AMOUNT.fractionDigits" :min="0" :label="t('web.booking.record.tareWeight')"
        :hint="tareHint" />
    </div>
    <EffectList :sentences="sentences" :label="t('web.bookings.split.effect', [format.number(index + 1)])" />
  </div>
</template>

<style scoped>
.split-part {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-3);
  outline: none;
}

.split-part + .split-part {
  padding-top: var(--app-space-4);
  border-top: 1px solid var(--app-border);
}

.split-part__head {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: var(--app-space-2);
}

.split-part__fields {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(min(100%, 12rem), 1fr));
  gap: var(--app-space-3);
  align-items: start;
}
</style>
