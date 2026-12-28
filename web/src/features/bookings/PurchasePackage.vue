<script setup lang="ts">
import { computed } from 'vue';
import type { ScannedPackage } from '@/shared/booking/form';
import { useFormat } from '@/shared/format';
import { useText } from '@/shared/i18n';
import { FieldErrors, UiButton, type FieldMessage } from '@/shared/ui';

/**
 * FM-P-4: the package an entry of a purchase belongs to, as it was scanned, and the way to take it off. It takes the binding of the
 * field `productBarcodeId`, so that a refusal (the barcode was deleted meanwhile) is said here, where it can be resolved.
 */
const props = defineProps<{ id: string; modelValue: string; errors: readonly FieldMessage[]; scanned: ScannedPackage | undefined; blocked: boolean }>();
const emit = defineEmits<{ remove: []; blur: []; 'update:modelValue': [value: string] }>();
const { t } = useText();
const format = useFormat();
const errorsId = computed(() => `${props.id}-errors`);
const description = computed(() => {
  const { code = props.modelValue, amount, unit } = props.scanned ?? {};
  return amount === undefined || unit === undefined ? t('web.bookings.purchase.package', [code])
    : t('web.bookings.purchase.packageWithContent', [code, format.amount(amount, unit.abbreviation)]);
});
</script>

<template>
  <div class="purchase-package">
    <span :id="`${id}-text`" class="purchase-package__text">{{ description }}</span>
    <UiButton :id="id" variant="quiet" icon="close" :label="t('web.bookings.purchase.removePackage')" :blocked="blocked"
      :aria-describedby="errors.length > 0 ? `${id}-text ${errorsId}` : `${id}-text`" @click="emit('remove')" @blur="emit('blur')" />
    <FieldErrors :id="errorsId" :errors="errors" />
  </div>
</template>

<style scoped>
.purchase-package {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: var(--app-space-1) var(--app-space-2);
}

.purchase-package__text {
  overflow-wrap: anywhere;
}
</style>
