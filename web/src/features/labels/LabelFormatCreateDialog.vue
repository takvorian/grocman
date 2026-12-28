<script setup lang="ts">
import { useForm, type LeaveRequests } from '@/shared/form';
import { textKey, useText } from '@/shared/i18n';
import { RecordCreateDialog } from '@/shared/record';
import LabelFormatFields from './LabelFormatFields.vue';
import { FORMAT_RULES, formatBody, formatValues, NEW_FORMAT, type LabelFormatForm } from './labelFormatForm';
import { createFormat, type LabelFormat } from './labelsApi';
import { NAME_MAX_LENGTH } from './limits';
import { ScanGuard } from '@/shared/scan';

/** W27.5: a new label format, empty or with the values of another one (`template`). One instance per opening. */
const props = defineProps<{ template?: LabelFormat | undefined }>();
const emit = defineEmits<{ close: []; created: [format: LabelFormat, save: LeaveRequests] }>();
const { t } = useText();

function copyOf(format: LabelFormat): LabelFormatForm {
  return { ...formatValues(format), active: true,
    name: t('web.labels.formats.copyName', [format.name]).slice(0, NAME_MAX_LENGTH).trim() };
}
const initial = props.template === undefined ? NEW_FORMAT : copyOf(props.template);

const form = useForm({
  id: 'label-format-create',
  initial,
  rules: FORMAT_RULES,
  save: (values) => createFormat(formatBody(values)),
});
</script>

<template>
  <RecordCreateDialog open :title="template === undefined ? t('web.labels.formats.new')
    : t('web.labels.formats.copyTitle', [template.name])" :form="form" :initial="initial" @close="emit('close')"
    @created="(format, save) => emit('created', format, save)">
    <ScanGuard :text="textKey('web.labels.scan.elsewhere')" />
    <LabelFormatFields :form="form" />
  </RecordCreateDialog>
</template>
