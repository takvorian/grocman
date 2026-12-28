<script setup lang="ts">
import { computed } from 'vue';
import { useSessionStore } from '@/app/stores/session';
import { enumKey, textKey, useText } from '@/shared/i18n';
import { ScanGuard } from '@/shared/scan';
import { UiMessage, UiPageHeader } from '@/shared/ui';
import LabelFormatsSection from './LabelFormatsSection.vue';
import { LabelsRoute } from './routeNames';

/** W27.5: the label formats, reached from the page of the labels. */
const { t } = useText();
const session = useSessionStore();
const canWrite = computed(() => session.holdsAny(['MASTERDATA_WRITE']));
</script>

<template>
  <UiPageHeader :title="t('web.labels.formats.pageTitle')" />
  <div class="label-formats">
    <ScanGuard :text="textKey('web.labels.scan.elsewhere')" />
    <RouterLink :to="{ name: LabelsRoute.PRINT }">{{ t('web.labels.formats.back') }}</RouterLink>
    <UiMessage v-if="!canWrite" tone="info">
      {{ t('web.labels.formats.readOnly', [t(enumKey('Permission', 'MASTERDATA_WRITE'))]) }}
    </UiMessage>
    <LabelFormatsSection :route-name="LabelsRoute.FORMATS" :can-write="canWrite" />
  </div>
</template>

<style scoped>
.label-formats {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-4);
}
</style>
