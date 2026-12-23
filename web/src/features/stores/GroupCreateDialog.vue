<script setup lang="ts">
import { useForm, type LeaveRequests } from '@/shared/form';
import { useText } from '@/shared/i18n';
import { RecordCreateDialog } from '@/shared/record';
import GroupFields from './GroupFields.vue';
import { GROUP_RULES, groupBody, NEW_GROUP } from './groupForm';
import { createProductGroup, type ProductGroup } from './storesApi';

/** W10.2: a new product group; the server puts it at the end of the default order. */
defineProps<{ open: boolean }>();
const emit = defineEmits<{ close: []; created: [group: ProductGroup, save: LeaveRequests] }>();
const { t } = useText();

const form = useForm({
  id: 'product-group-create',
  initial: NEW_GROUP,
  rules: GROUP_RULES,
  save: (values) => createProductGroup(groupBody(values)),
});
</script>

<template>
  <RecordCreateDialog :open="open" :title="t('web.stores.group.new')" :form="form" :initial="NEW_GROUP"
    @close="emit('close')" @created="(group, save) => emit('created', group, save)">
    <GroupFields :form="form" />
  </RecordCreateDialog>
</template>
