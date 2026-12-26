<script setup lang="ts">
import { computed } from 'vue';
import { useSessionStore } from '@/app/stores/session';
import { enumKey, useText } from '@/shared/i18n';
import { UiMessage, UiPageHeader } from '@/shared/ui';
import ContainerTypesSection from './ContainerTypesSection.vue';
import LocationsSection from './LocationsSection.vue';

/**
 * W08: the locations (W08.1–W08.3) and below them the container types (W08.4). Everything that changes them needs
 * MASTERDATA_WRITE (Q-SEC-7: it is absent).
 */
const { t } = useText();
const session = useSessionStore();
const canWrite = computed(() => session.holdsAny(['MASTERDATA_WRITE']));
</script>

<template>
  <UiPageHeader :title="t('web.nav.locations')" />
  <div class="locations">
    <UiMessage v-if="!canWrite" tone="info">
      {{ t('web.locations.readOnly', [t(enumKey('Permission', 'MASTERDATA_WRITE'))]) }}
    </UiMessage>
    <LocationsSection :can-write="canWrite" />
    <ContainerTypesSection :can-write="canWrite" />
  </div>
</template>

<style scoped>
.locations {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-6);
}
</style>
