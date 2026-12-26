<script setup lang="ts">
import { useFormat } from '@/shared/format';
import { enumKey, useText } from '@/shared/i18n';
import { RecordPanel, useRecordPanel, type RecordPanelProps } from '@/shared/record';
import { LOCATION_RULES, locationBody, locationValues, NEW_LOCATION, type LocationForm } from './locationForm';
import LocationFields from './LocationFields.vue';
import { loadLocation, updateLocation, type Location } from './locationsApi';

/** W08.1, W08.2: the chosen location, edited with MASTERDATA_WRITE, else shown as text. */
const props = defineProps<RecordPanelProps>();
const emit = defineEmits<{ changed: [] }>();
const { t } = useText();
const format = useFormat();

const panel = useRecordPanel<Location, LocationForm>(props, {
  id: 'location',
  initial: NEW_LOCATION,
  rules: LOCATION_RULES,
  load: loadLocation,
  save: (id, values, { version }) => updateLocation(id, { ...locationBody(values), version }),
  values: locationValues,
  counts: ({ usage }) => ({ usage }),
  changed: () => emit('changed'),
});
const { record: location } = panel;
defineExpose(panel.handle);
</script>

<template>
  <RecordPanel :panel="panel" :can-write="canWrite" :title="({ name }) => t('web.locations.location.heading', [name])"
    :untitled="t('web.locations.location.loading')" :not-found="t('web.locations.location.notFound')">
    <template #fields><LocationFields :form="panel.form" :saved-type="location?.type" /></template>
    <template #facts="{ record }">
      <dt>{{ t('web.locations.location.name') }}</dt>
      <dd>{{ record.name }}</dd>
      <dt>{{ t('web.locations.location.type') }}</dt>
      <dd>{{ t(enumKey('LocationType', record.type)) }}</dd>
      <template v-if="record.description !== undefined">
        <dt>{{ t('web.locations.location.description') }}</dt>
        <dd>{{ record.description }}</dd>
      </template>
      <dt>{{ t('web.locations.location.active') }}</dt>
      <dd>{{ record.active ? t('web.list.yes') : t('web.list.no') }}</dd>
    </template>
    <template #usage="{ record: { usage } }">
      {{ usage.total === 0 ? t('web.locations.location.unused') : t('web.locations.location.used', [
        format.number(usage.stockEntries), format.number(usage.consumeLocationForProducts),
        format.number(usage.defaultLocationForProducts)]) }}
    </template>
  </RecordPanel>
</template>
