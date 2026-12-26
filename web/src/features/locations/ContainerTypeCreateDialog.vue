<script setup lang="ts">
import { useForm, type LeaveRequests } from '@/shared/form';
import { useText } from '@/shared/i18n';
import { RecordCreateDialog } from '@/shared/record';
import ContainerTypeFields from './ContainerTypeFields.vue';
import { CONTAINER_TYPE_RULES, containerTypeBody, NEW_CONTAINER_TYPE } from './containerTypeForm';
import { createContainerType, type ContainerType } from './locationsApi';

/** W08.4: a new container type; the server puts it at the end of the order. */
defineProps<{ open: boolean }>();
const emit = defineEmits<{ close: []; created: [type: ContainerType, save: LeaveRequests] }>();
const { t } = useText();

const form = useForm({
  id: 'container-type-create',
  initial: NEW_CONTAINER_TYPE,
  rules: CONTAINER_TYPE_RULES,
  save: (values) => createContainerType(containerTypeBody(values)),
});
</script>

<template>
  <RecordCreateDialog :open="open" :title="t('web.locations.containerType.new')" :form="form"
    :initial="NEW_CONTAINER_TYPE" @close="emit('close')" @created="(type, save) => emit('created', type, save)">
    <ContainerTypeFields :form="form" />
  </RecordCreateDialog>
</template>
