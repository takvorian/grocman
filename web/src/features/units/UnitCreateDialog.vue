<script setup lang="ts">
import { useForm, type LeaveRequests } from '@/shared/form';
import { useText } from '@/shared/i18n';
import { RecordCreateDialog } from '@/shared/record';
import UnitFields from './UnitFields.vue';
import { NEW_UNIT, UNIT_RULES, unitBody } from './unitForm';
import { createUnit, type Unit } from './unitsApi';

/** W07.1: a new unit; the page chooses it afterwards, so that its conversions can follow. */
defineProps<{ open: boolean }>();
const emit = defineEmits<{ close: []; created: [unit: Unit, save: LeaveRequests] }>();
const { t } = useText();

const form = useForm({
  id: 'unit-create',
  initial: NEW_UNIT,
  rules: UNIT_RULES,
  save: (values) => createUnit(unitBody(values)),
});
</script>

<template>
  <RecordCreateDialog :open="open" :title="t('web.units.create.title')" :form="form" :initial="NEW_UNIT"
    @close="emit('close')" @created="(unit, save) => emit('created', unit, save)">
    <UnitFields :form="form" />
  </RecordCreateDialog>
</template>
