<script setup lang="ts">
import { computed, watch } from 'vue';
import { BookingHeadFields, useBookingHead, withdrawInput } from '@/shared/booking/form';
import { useText } from '@/shared/i18n';
import { PREFILLED_FIELD_CLASS, UiSelectField } from '@/shared/ui';
import { STOCK_BOOKING } from './initialStock';
import type { InitialStock } from './useInitialStock';

/**
 * W05.4, FM-P-6, FM-BK-4: how the first stock is booked. The server says which key it gets by itself, and whether it still can: that
 * one is proposed and sent. In every other state the page says why there is none, and asks for one where the booking needs it.
 */
const props = defineProps<{ stock: InitialStock }>();
const { t } = useText();
const { form, proposed } = props.stock;
const inBooking = (field: string): string => `${STOCK_BOOKING}.${field}`;
const PATHS = { type: inBooking('type'), keyId: inBooking('keyId') };
const head = useBookingHead(() => form.values.initialStockBooking.type);
const booking = { head, form: { bind: <V = string>(field: string) => form.bind<V>(inBooking(field)),
  idOf: (field: string) => form.idOf(inBooking(field)) } };
const types = computed(() => [
  { value: 'INVENTORY', label: t('web.lookup.stock.type.inventory') },
  { value: 'PURCHASE', label: t('web.lookup.stock.type.purchase') },
]);

/** A key belongs to the type of the booking. */
watch(() => form.values.initialStockBooking.type, () => withdrawInput(form, PATHS.keyId));
const automatic = computed(() => head.initialStockKey.value);
const offered = computed(() => (automatic.value?.state === 'OFFERED' ? automatic.value.key : undefined));
/** The key to propose now; `undefined`: it is not known, or the form may not change. */
const proposal = computed(() => {
  const keyId = String(offered.value?.id ?? '');
  return head.types.records.value === undefined || !proposed.isOpen() || form.holdsInput(PATHS.keyId)
    || form.values.initialStockBooking.keyId === keyId ? undefined : keyId;
});
watch(proposal, (keyId) => {
  if (keyId !== undefined) {
    form.propose(PATHS.keyId, keyId);
  }
}, { immediate: true });

/** Why the booking gets no key by itself. */
const reason = computed(() => {
  switch (automatic.value?.state) {
    case 'INACTIVE': return t('web.lookup.stock.key.inactive', [automatic.value.key?.name ?? '']);
    case 'OTHER_BOOKING_TYPE': return t('web.lookup.stock.key.otherType', [automatic.value.key?.name ?? '']);
    case 'DELETED': return t('web.lookup.stock.key.deleted');
    default: return undefined;
  }
});
const keyHint = computed(() => {
  if (form.values.initialStockBooking.keyId !== '') {
    return proposed.proposals.isProposed(PATHS.keyId) ? { class: PREFILLED_FIELD_CLASS, hint: t('web.booking.proposal.hint') } : {};
  }
  return reason.value === undefined ? {} : { hint: [reason.value, head.keyRequired.value ? t('web.lookup.stock.key.choose')
    : t('web.lookup.stock.key.without')].join(' ') };
});
</script>

<template>
  <div class="initial-stock-head" role="group" :aria-label="t('web.lookup.stock.booking')">
    <strong aria-hidden="true">{{ t('web.lookup.stock.booking') }}</strong>
    <UiSelectField v-bind="form.bind(PATHS.type)" :label="t('web.lookup.stock.type')" :options="types"
      :hint="t('web.lookup.stock.typeHint')" />
    <BookingHeadFields :booking="booking" :key-hint="keyHint"
      :automatic-key="offered === undefined ? undefined : t('web.lookup.stock.automaticKey', [offered.name])" />
  </div>
</template>

<style scoped>
.initial-stock-head {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-3);
  padding-top: var(--app-space-4);
  border-top: 1px solid var(--app-border);
}
</style>
