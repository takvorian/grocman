<script setup lang="ts">
import { useFormat } from '@/shared/format';
import { useText } from '@/shared/i18n';
import { RecordPanel, useRecordPanel, type RecordPanelProps } from '@/shared/record';
import GroupFields from './GroupFields.vue';
import { GROUP_RULES, groupBody, groupValues, NEW_GROUP, type GroupForm } from './groupForm';
import { loadProductGroup, updateProductGroup, type ProductGroup } from './storesApi';

/** W10.2: the chosen product group, edited with MASTERDATA_WRITE, else shown as text. */
const props = defineProps<RecordPanelProps>();
const emit = defineEmits<{ changed: [] }>();
const { t } = useText();
const format = useFormat();

const panel = useRecordPanel<ProductGroup, GroupForm>(props, {
  id: 'product-group',
  initial: NEW_GROUP,
  rules: GROUP_RULES,
  load: loadProductGroup,
  save: (id, values, { version }) => updateProductGroup(id, { ...groupBody(values), version }),
  values: groupValues,
  counts: ({ usage }) => ({ usage }),
  changed: () => emit('changed'),
});
defineExpose(panel.handle);
</script>

<template>
  <RecordPanel :panel="panel" :can-write="canWrite" :title="({ name }) => t('web.stores.group.heading', [name])"
    :untitled="t('web.stores.group.loading')" :not-found="t('web.stores.group.notFound')">
    <template #fields><GroupFields :form="panel.form" /></template>
    <template #facts="{ record }">
      <dt>{{ t('web.stores.group.name') }}</dt>
      <dd>{{ record.name }}</dd>
      <template v-if="record.description !== undefined">
        <dt>{{ t('web.stores.group.description') }}</dt>
        <dd>{{ record.description }}</dd>
      </template>
      <dt>{{ t('web.stores.group.active') }}</dt>
      <dd>{{ record.active ? t('web.list.yes') : t('web.list.no') }}</dd>
    </template>
    <template #usage="{ record: { usage } }">
      {{ usage.total === 0 ? t('web.stores.group.unused')
        : t('web.stores.group.used', [format.number(usage.products)]) }}
    </template>
  </RecordPanel>
</template>
