<script setup lang="ts">
import { useText } from '@/shared/i18n';
import { RecordPanel, useRecordPanel, type RecordPanelProps } from '@/shared/record';
import { UiButton } from '@/shared/ui';
import LabelFormatFields from './LabelFormatFields.vue';
import { FORMAT_RULES, formatBody, formatValues, NEW_FORMAT, type LabelFormatForm } from './labelFormatForm';
import { loadFormat, updateFormat, type LabelFormat } from './labelsApi';
import { useFormatText } from './useFormatText';

/** W27.5: the chosen label format, edited with MASTERDATA_WRITE, else shown as text; its test page for everyone. */
const props = defineProps<RecordPanelProps & { testing: boolean }>();
const emit = defineEmits<{ changed: []; test: [format: LabelFormat] }>();
const { t } = useText();
const words = useFormatText();

const panel = useRecordPanel<LabelFormat, LabelFormatForm>(props, {
  id: 'label-format',
  initial: NEW_FORMAT,
  rules: FORMAT_RULES,
  load: loadFormat,
  save: (id, values, { version }) => updateFormat(id, { ...formatBody(values), version }),
  values: formatValues,
  counts: () => ({}),
  changed: () => emit('changed'),
});
defineExpose(panel.handle);
</script>

<template>
  <RecordPanel :panel="panel" :can-write="canWrite" :title="({ name }) => t('web.labels.formats.heading', [name])"
    :untitled="t('web.labels.formats.loading')" :not-found="t('web.labels.formats.notFound')">
    <template #fields>
      <LabelFormatFields :form="panel.form" />
    </template>
    <template #facts="{ record }">
      <dt>{{ t('web.labels.format.sheet') }}</dt>
      <dd>{{ words.sheet(record) }}</dd>
      <dt>{{ t('web.labels.format.marginsTitle') }}</dt>
      <dd>{{ words.margins(record) }}</dd>
      <dt>{{ t('web.labels.format.divisionTitle') }}</dt>
      <dd>{{ words.division(record) }}</dd>
      <dt>{{ t('web.labels.format.gapsTitle') }}</dt>
      <dd>{{ words.gaps(record) }}</dd>
      <dt>{{ t('web.labels.format.label') }}</dt>
      <dd>{{ words.label(record) }}</dd>
      <dt>{{ t('web.labels.format.code') }}</dt>
      <dd>{{ words.code(record) }}</dd>
      <dt>{{ t('web.labels.format.textTitle') }}</dt>
      <dd>{{ words.text(record) }}</dd>
      <dt>{{ t('web.labels.formats.showBorder') }}</dt>
      <dd>{{ record.showBorder ? t('web.list.yes') : t('web.list.no') }}</dd>
      <dt>{{ t('web.labels.formats.active') }}</dt>
      <dd>{{ record.active ? t('web.list.yes') : t('web.list.no') }}</dd>
    </template>
    <template #beside="{ record }">
      <div class="label-format-test">
        <UiButton variant="secondary" :label="t('web.labels.testPrint')" :busy="testing" @click="emit('test', record)" />
        <small>{{ canWrite ? t('web.labels.formats.testHint') : t('web.labels.testHint') }}</small>
      </div>
    </template>
  </RecordPanel>
</template>

<style scoped>
.label-format-test {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: var(--app-space-2) var(--app-space-3);
}

.label-format-test > small {
  flex: 1 1 12rem;
  color: var(--app-text-muted);
}
</style>
