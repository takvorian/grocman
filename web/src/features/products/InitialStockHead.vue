<script setup lang="ts">
import { computed, nextTick, watch } from 'vue';
import { BookingHeadFields, useBookingHead, withdrawInput, type BookingHead } from '@/shared/booking/form';
import { useText } from '@/shared/i18n';
import { PREFILLED_FIELD_CLASS, UiSelectField } from '@/shared/ui';
import { STOCK_BOOKING, STOCK_KEY } from './initialStock';
import type { InitialStock } from './useInitialStock';

/**
 * W05.4, FM-P-6, FM-BK-4: how the first stock is booked. The server says which key it gets by itself: the preview
 * proposes it like everything else, so that it is on the page also when the keys cannot be read. If there is none, the page says why,
 * and asks for one where the booking needs it.
 */
const props = defineProps<{ stock: InitialStock }>();
const { t } = useText();
const { form, proposed } = props.stock;
const inBooking = (field: string): string => `${STOCK_BOOKING}.${field}`;
const PATHS = { type: inBooking('type'), keyId: STOCK_KEY };
const read = useBookingHead(() => form.values.initialStockBooking.type);
/** The key was refused: neither the keys nor what the preview said of them holds any more. */
watch(props.stock.keyRefusals, async () => {
  await Promise.all([read.types.refresh(), proposed.preview.load()]);
  await nextTick();
  form.touch(PATHS.keyId);
});
/** The key the server would take, with those that were read: it may be newer than they are, or they cannot be read at all. */
const proposedKey = computed(() => proposed.head.value?.key);
/**
 * FM-P-6, D66: neither the preview nor the keys could be read, and a further press books all the same. The server then chooses the key,
 * which the page cannot name: it says so in the field, or the booking would get a key nobody has been told of.
 */
const isKeyUnread = computed(() => proposed.preview.failed.value && proposed.head.value === undefined && read.types.records.value === undefined);
const head: BookingHead = { ...read,
  hasKeys: computed(() => read.hasKeys.value || proposedKey.value !== undefined || isKeyUnread.value),
  keys: computed(() => {
    const key = proposedKey.value;
    return key === undefined || read.keys.value.some(({ value }) => value === String(key.id)) ? read.keys.value
      : [...read.keys.value, { value: String(key.id), label: key.name }];
  }) };
const booking = { head, form: { bind: <V = string>(field: string) => form.bind<V>(inBooking(field)),
  idOf: (field: string) => form.idOf(inBooking(field)) } };
const types = computed(() => [
  { value: 'INVENTORY', label: t('web.lookup.stock.type.inventory') },
  { value: 'PURCHASE', label: t('web.lookup.stock.type.purchase') },
]);

/** A key belongs to the type of the booking. */
watch(() => form.values.initialStockBooking.type, () => {
  form.propose(PATHS.keyId, '');
  withdrawInput(form, PATHS.keyId);
});
const automatic = computed(() => head.initialStockKey.value);
/** The key of a booking without a choice: as the preview says, else as the keys were read. */
const offered = computed(() => (proposed.head.value !== undefined ? proposedKey.value
  : automatic.value?.state === 'OFFERED' ? automatic.value.key : undefined));
const automaticKey = computed(() => (isKeyUnread.value ? t('web.lookup.stock.automaticKeyUnread')
  : offered.value === undefined ? undefined : t('web.lookup.stock.automaticKey', [offered.value.name])));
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
  if (isKeyUnread.value) {
    return { hint: t('web.lookup.stock.automaticKeyUnreadHint') };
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
    <BookingHeadFields :booking="booking" :key-hint="keyHint" :automatic-key="automaticKey" />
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
