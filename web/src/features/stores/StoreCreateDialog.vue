<script setup lang="ts">
import { useForm, type LeaveRequests } from '@/shared/form';
import { useText } from '@/shared/i18n';
import { PageNote, RecordCreateDialog } from '@/shared/record';
import StoreFields from './StoreFields.vue';
import { NEW_STORE, STORE_RULES, storeBody } from './storeForm';
import { createStore, type Store } from './storesApi';

/**
 * W10.1: a new store; the server puts it at the end of the order. The logo is chosen afterwards in the panel that then
 * shows the store: the server takes it only for a store that exists, and a store created with its logo refused would
 * leave the user in a dialog about something half done.
 */
defineProps<{ open: boolean }>();
const emit = defineEmits<{ close: []; created: [store: Store, save: LeaveRequests] }>();
const { t } = useText();

const form = useForm({
  id: 'store-create',
  initial: NEW_STORE,
  rules: STORE_RULES,
  save: (values) => createStore(storeBody(values)),
});
</script>

<template>
  <RecordCreateDialog :open="open" :title="t('web.stores.store.new')" :form="form" :initial="NEW_STORE"
    @close="emit('close')" @created="(store, save) => emit('created', store, save)">
    <StoreFields :form="form" />
    <PageNote>{{ t('web.stores.logo.afterCreating') }}</PageNote>
  </RecordCreateDialog>
</template>
