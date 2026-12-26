<script setup lang="ts">
import { computed } from 'vue';
import { useText } from '@/shared/i18n';
import { RecordPanel, useRecordPanel, type RecordPanelProps, type RecordPanelState } from '@/shared/record';
import { UiButton, UiExternalLink } from '@/shared/ui';
import ServiceFields from './ServiceFields.vue';
import {
  changedServiceBody, isShipped, NEW_SERVICE, SERVICE_LABELS, SERVICE_RULES, serviceValues, type ServiceForm,
} from './serviceForm';
import { loadService, updateService, type BarcodeService } from './servicesApi';

/** W23.3: the chosen barcode service; of a shipped one the fixed parts are facts, its licences among them (D34 (b)). */
const props = defineProps<RecordPanelProps>();
const emit = defineEmits<{
  changed: [];
  /** "Test with barcode" of the service as last read. */
  test: [service: BarcodeService];
}>();
const { t } = useText();

const panel: RecordPanelState<BarcodeService, ServiceForm> = useRecordPanel(props, {
  id: 'barcode-service',
  initial: NEW_SERVICE,
  rules: SERVICE_RULES,
  labels: SERVICE_LABELS,
  load: loadService,
  save: (id, values, { version }) => updateService(id,
    { ...changedServiceBody(panel.record.value as BarcodeService, values), version }),
  values: serviceValues,
  // the credentials are described by the record, not by the form: whether one is stored and readable
  counts: ({ keyStored, headers, contactUsed }) => ({ keyStored, headers, contactUsed }),
  changed: () => emit('changed'),
});
defineExpose({ ...panel.handle, unsaved: computed(() => panel.form.dirty.value) });

const licencesOf = ({ dataLicence, pictureLicence }: BarcodeService) => [
  { label: t('web.barcodeSettings.service.dataLicence'), licence: dataLicence },
  { label: t('web.barcodeSettings.service.pictureLicence'), licence: pictureLicence },
];
</script>

<template>
  <RecordPanel :panel="panel" :can-write="canWrite"
    :title="({ name }) => t('web.barcodeSettings.service.heading', [name])"
    :untitled="t('web.barcodeSettings.service.loading')" :not-found="t('web.barcodeSettings.service.notFound')">
    <template #fields>
      <div v-if="panel.record.value !== undefined && isShipped(panel.record.value)" class="service-panel__shipped">
        <p class="service-panel__fixed">{{ t('web.barcodeSettings.service.fixed') }}</p>
        <dl class="service-panel__licences">
          <template v-for="{ label, licence } in licencesOf(panel.record.value)" :key="label">
            <template v-if="licence !== undefined">
              <dt>{{ label }}</dt>
              <dd><UiExternalLink :address="licence.address">{{ licence.name }}</UiExternalLink></dd>
            </template>
          </template>
        </dl>
      </div>
      <ServiceFields :form="panel.form" :service="panel.record.value" />
    </template>
    <template #beside="{ record }">
      <div>
        <UiButton variant="secondary" :label="t('web.barcodeSettings.startTest')" :disabled="panel.busy.value"
          @click="emit('test', record)" />
      </div>
    </template>
  </RecordPanel>
</template>

<style scoped>
.service-panel__shipped {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-2);
}

.service-panel__fixed {
  margin: 0;
  color: var(--app-text-muted);
  font-size: 0.875rem;
}

.service-panel__licences {
  display: grid;
  grid-template-columns: max-content minmax(0, 1fr);
  gap: var(--app-space-1) var(--app-space-4);
  margin: 0;
}

.service-panel__licences dt {
  color: var(--app-text-muted);
}

.service-panel__licences dd {
  margin: 0;
}
</style>
