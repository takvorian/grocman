<script setup lang="ts">
import { useFormat } from '@/shared/format';
import { textKey, useText } from '@/shared/i18n';
import { RecordPanel, useRecordPanel, type RecordPanelProps } from '@/shared/record';
import { UiColorMarker } from '@/shared/ui';
import StoreFields from './StoreFields.vue';
import { NEW_STORE, STORE_RULES, storeBody, storeValues, type StoreForm } from './storeForm';
import StoreLogoField from './StoreLogoField.vue';
import { loadStore, updateStore, type Store } from './storesApi';

/** W10.1: the chosen store with its logo, edited with MASTERDATA_WRITE, else shown as text. */
const props = defineProps<RecordPanelProps>();
const emit = defineEmits<{ changed: [] }>();
const { t } = useText();
const format = useFormat();

const panel = useRecordPanel<Store, StoreForm>(props, {
  id: 'store',
  initial: NEW_STORE,
  rules: STORE_RULES,
  load: loadStore,
  save: (id, values, { version }) => updateStore(id, { ...storeBody(values), version }),
  values: storeValues,
  counts: ({ usage, logoFileId }) => ({ usage, logoFileId }),
  changed: () => emit('changed'),
  conflict: textKey('web.stores.logo.conflict'),
});
defineExpose(panel.handle);
</script>

<template>
  <RecordPanel :panel="panel" :can-write="canWrite" :title="({ name }) => t('web.stores.store.heading', [name])"
    :untitled="t('web.stores.store.loading')" :not-found="t('web.stores.store.notFound')">
    <template #fields><StoreFields :form="panel.form" /></template>
    <template #facts="{ record }">
      <dt>{{ t('web.stores.store.name') }}</dt>
      <dd>{{ record.name }}</dd>
      <dt>{{ t('web.stores.store.color') }}</dt>
      <dd><UiColorMarker :color="record.color" :label="record.color" /></dd>
      <template v-if="record.description !== undefined">
        <dt>{{ t('web.stores.store.description') }}</dt>
        <dd>{{ record.description }}</dd>
      </template>
      <template v-if="record.receiptText !== undefined">
        <dt>{{ t('web.stores.store.receiptText') }}</dt>
        <dd>{{ record.receiptText }}</dd>
      </template>
      <dt>{{ t('web.stores.store.active') }}</dt>
      <dd>{{ record.active ? t('web.list.yes') : t('web.list.no') }}</dd>
    </template>
    <template #beside="{ record }"><StoreLogoField :panel="panel" :store="record" :can-write="canWrite" /></template>
    <template #usage="{ record: { usage } }">
      {{ usage.total === 0 ? t('web.stores.store.unused')
        : t('web.stores.store.used', [format.number(usage.products)]) }}
    </template>
  </RecordPanel>
</template>
