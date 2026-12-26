<script setup lang="ts">
import { computed } from 'vue';
import type { BookingTypeResponse } from '@/api';
import { readAgainAfterLostAnswer } from '@/shared/composables/lostAnswer';
import { FormActions, FormStatus, maxLength, required, useForm, type LeaveRequests } from '@/shared/form';
import { enumKey, textKey, useText } from '@/shared/i18n';
import { UiDialog, UiMultiSelect, UiSelectField, UiTextField } from '@/shared/ui';
import { useBookingTypeOptions } from './bookingTypeChoice';
import { createKeyType, type BookingType, type KeyType, type KeyUsage } from './keysApi';
import { KEY_TYPE_NAME_MAX_LENGTH } from './limits';

/**
 * W22.3: a new key type, for bookings (with booking types that have no key type yet) or for products (FM-K-4). It is
 * never created as required: it has no key yet (D18 d); "required" is set on the type once it has an active key.
 */
const props = defineProps<{
  open: boolean;
  bookingTypes: readonly BookingTypeResponse[];
  /** Reads the page again: given up after a lost answer, the key type may have been created. */
  refresh: () => Promise<void>;
}>();
const emit = defineEmits<{ close: []; created: [type: KeyType, save: LeaveRequests] }>();
const { t } = useText();

interface KeyTypeForm {
  name: string;
  usage: KeyUsage;
  bookingTypes: BookingType[];
}

const EMPTY: KeyTypeForm = { name: '', usage: 'BOOKING', bookingTypes: [] };

const form = useForm({
  id: 'key-type-create',
  initial: EMPTY,
  rules: { name: [required(), maxLength(KEY_TYPE_NAME_MAX_LENGTH)], usage: [required()] },
  labels: { bookingTypes: textKey('web.keys.type.bookingTypes'), required: textKey('web.keys.type.required') },
  unordered: ['bookingTypes'],
  save: (values) => createKeyType({
    name: values.name.trim(), usage: values.usage, required: false,
    bookingTypes: values.usage === 'BOOKING' ? values.bookingTypes : [],
  }),
});

const bookingTypeOptions = useBookingTypeOptions(() => props.bookingTypes);
const usageOptions = computed(() => (['BOOKING', 'PRODUCT'] as const)
  .map((usage) => ({ value: usage, label: t(enumKey('KeyUsage', usage)) })));

async function close(): Promise<void> {
  if (await form.confirmDiscard()) {
    emit('close');
    readAgainAfterLostAnswer(form.takeLostAnswer(), props.refresh);
  }
}

async function submit(): Promise<void> {
  const type = await form.submit();
  if (type !== undefined) {
    form.reset();
    emit('created', type, form);
  }
}
</script>

<template>
  <UiDialog :open="open" :title="t('web.keys.create.title')" :close-label="t('web.dialog.close')" @close="close">
    <form class="key-type-create" novalidate @submit.prevent="submit">
      <UiTextField v-bind="form.bind('name')" :label="t('web.keys.type.name')" required />
      <UiSelectField v-bind="form.bind('usage')" :label="t('web.keys.type.usage')" :options="usageOptions" required />
      <UiMultiSelect v-if="form.values.usage === 'BOOKING'" v-bind="form.bind<readonly string[]>('bookingTypes')"
        :label="t('web.keys.type.bookingTypes')" :options="bookingTypeOptions" />
      <small v-if="form.values.usage === 'BOOKING' && bookingTypeOptions.length === 0" class="key-type-create__hint">
        {{ t('web.keys.type.noFreeBookingTypes') }}
      </small>
      <p class="key-type-create__hint">
        {{ form.values.usage === 'BOOKING' ? t('web.keys.create.bookingHint') : t('web.keys.type.productUsage') }}
      </p>
      <FormStatus :form="form" />
      <FormActions :form="form" :save-label="t('web.keys.create.submit')" @cancel="close" />
    </form>
  </UiDialog>
</template>

<style scoped>
.key-type-create {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-4);
}

.key-type-create__hint {
  margin: 0;
  color: var(--app-text-muted);
  font-size: 0.875rem;
}
</style>
