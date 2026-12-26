<script setup lang="ts">
import type { Form } from '@/shared/form';
import { useText } from '@/shared/i18n';
import { UiCheckbox, UiTextArea, UiTextField } from '@/shared/ui';
import type { GroupForm } from './groupForm';
import type { ProductGroup } from './storesApi';

/** W10.2: the fields of a product group, the same for a new one (dialog) and the chosen one (panel). */
defineProps<{ form: Form<GroupForm, ProductGroup> }>();
const { t } = useText();
</script>

<template>
  <UiTextField v-bind="form.bind('name')" :label="t('web.stores.group.name')" required />
  <UiTextArea v-bind="form.bind('description')" :label="t('web.stores.group.description')" :rows="2" />
  <UiCheckbox v-bind="form.bind<boolean>('active')" :label="t('web.stores.group.active')" />
</template>
