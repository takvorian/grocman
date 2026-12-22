<script setup lang="ts">
import { useForm, type LeaveRequests } from '@/shared/form';
import { useText } from '@/shared/i18n';
import { RecordCreateDialog } from '@/shared/record';
import { LOCATION_RULES, locationBody, NEW_LOCATION } from './locationForm';
import LocationFields from './LocationFields.vue';
import { createLocation, type Location } from './locationsApi';

/** W08.1: a new location; the server puts it at the end of the order. */
defineProps<{ open: boolean }>();
const emit = defineEmits<{ close: []; created: [location: Location, save: LeaveRequests] }>();
const { t } = useText();

const form = useForm({
  id: 'location-create',
  initial: NEW_LOCATION,
  rules: LOCATION_RULES,
  save: (values) => createLocation(locationBody(values)),
});
</script>

<template>
  <RecordCreateDialog :open="open" :title="t('web.locations.location.new')" :form="form" :initial="NEW_LOCATION"
    @close="emit('close')" @created="(location, save) => emit('created', location, save)">
    <LocationFields :form="form" />
  </RecordCreateDialog>
</template>
