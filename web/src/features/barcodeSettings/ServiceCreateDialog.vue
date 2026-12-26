<script setup lang="ts">
import { useForm, type LeaveRequests } from '@/shared/form';
import { useText } from '@/shared/i18n';
import { RecordCreateDialog } from '@/shared/record';
import ServiceFields from './ServiceFields.vue';
import { NEW_SERVICE, ownServiceBody, SERVICE_LABELS, SERVICE_RULES } from './serviceForm';
import { createService, type BarcodeService } from './servicesApi';

/** W23.3 "Add service", FM-BC-6: a new own service; it is asked last. */
defineProps<{ open: boolean }>();
const emit = defineEmits<{ close: []; created: [service: BarcodeService, save: LeaveRequests] }>();
const { t } = useText();

const form = useForm({
  id: 'barcode-service-create',
  initial: NEW_SERVICE,
  rules: SERVICE_RULES,
  labels: SERVICE_LABELS,
  save: (values) => createService(ownServiceBody(values)),
});
</script>

<template>
  <RecordCreateDialog :open="open" :title="t('web.barcodeSettings.new')" :form="form" :initial="NEW_SERVICE"
    @close="emit('close')" @created="(service, save) => emit('created', service, save)">
    <ServiceFields :form="form" />
  </RecordCreateDialog>
</template>
