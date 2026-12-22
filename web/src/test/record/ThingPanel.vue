<script setup lang="ts">
import { required } from '@/shared/form';
import { textKey, useText } from '@/shared/i18n';
import { RecordMessage, RecordPanel, useRecordChanges, useRecordPanel, type RecordPanelProps } from '@/shared/record';
import { UiButton, UiTextField } from '@/shared/ui';
import { things, type Thing, type ThingForm } from './recordDemo';

/** Test support only: the panel of a thing. */
const props = defineProps<RecordPanelProps>();
const emit = defineEmits<{ changed: [] }>();
const { t } = useText();
const panel = useRecordPanel<Thing, ThingForm>(props, {
  id: 'thing',
  initial: { name: '' },
  rules: { name: [required()] },
  load: (id) => things.load(id),
  save: (id, values, { version }) => things.save(id, values, version),
  values: ({ name }) => ({ name }),
  counts: ({ uses }) => ({ uses }),
  changed: () => emit('changed'),
});
defineExpose(panel.handle);
/** The logo has a request of its own with the version of the record (W10.1). */
const logoChanges = useRecordChanges({ refresh: () => Promise.resolve(emit('changed')) });
const NEW_LOGO = 'new';
const saveLogo = () => logoChanges.run(async () => {
  await panel.change((thing) => things.saveLogo(thing, NEW_LOGO));
});
const usage = textKey('web.demo.amount');
</script>

<template>
  <RecordPanel :panel="panel" :can-write="canWrite" :title="({ name }) => name" :untitled="t('web.demo.category')"
    :not-found="t('web.demo.note')">
    <template #fields><UiTextField v-bind="panel.form.bind('name')" :label="t('web.demo.name')" /></template>
    <template #facts="{ record }">
      <dt>{{ t('web.demo.name') }}</dt>
      <dd>{{ record.name }}</dd>
    </template>
    <template #beside="{ record }">
      <RecordMessage :changes="logoChanges" />
      <span>{{ record.logo }}</span>
      <UiButton v-if="canWrite" :label="t('web.demo.logo')" :disabled="panel.busy.value" @click="saveLogo" />
    </template>
    <template #usage="{ record }">{{ t(usage, [String(record.uses)]) }}</template>
  </RecordPanel>
</template>
