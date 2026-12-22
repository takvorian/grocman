<script setup lang="ts">
import { computed } from 'vue';
import type { Form } from '@/shared/form';
import { enumKey, useText } from '@/shared/i18n';
import { LOCATION_TYPES } from '@/shared/i18n/dynamicKeys';
import { UiCheckbox, UiMessage, UiSelectField, UiTextArea, UiTextField } from '@/shared/ui';
import type { LocationForm } from './locationForm';
import type { Location, LocationType } from './locationsApi';

/** W08.1: the fields of a location, the same for a new one (dialog) and the chosen one (panel). */
const props = defineProps<{ form: Form<LocationForm, Location>; /** The type it has now; none for a new one. */
  savedType?: LocationType; }>();
const { t } = useText();

const types = computed(() => LOCATION_TYPES.map((type) => ({ value: type, label: t(enumKey('LocationType', type)) })));
/** W08.2, FM-L-1: what the change of the type means; cooling or freezer is the old or the new type, or both. */
const consequences = computed(() => {
  const { savedType, form } = props;
  if (savedType === undefined || form.values.type === savedType) {
    return [];
  }
  const affected = [savedType, form.values.type];
  return [
    ...(affected.includes('COOLING') ? [t('web.locations.location.typeChange.cooling')] : []),
    ...(affected.includes('FREEZER') ? [t('web.locations.location.typeChange.freezer')] : []),
    t('web.locations.location.typeChange.dates'),
  ];
});
</script>

<template>
  <UiTextField v-bind="form.bind('name')" :label="t('web.locations.location.name')" required />
  <UiSelectField v-bind="form.bind('type')" :label="t('web.locations.location.type')" :options="types" required />
  <UiMessage v-if="consequences.length > 0" tone="info" politeness="polite">
    <span class="type-change"><span v-for="text in consequences" :key="text">{{ text }}</span></span>
  </UiMessage>
  <UiTextArea v-bind="form.bind('description')" :label="t('web.locations.location.description')" :rows="2" />
  <UiCheckbox v-bind="form.bind<boolean>('active')" :label="t('web.locations.location.active')" />
</template>

<style scoped>
.type-change {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-2);
}
</style>
