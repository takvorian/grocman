<script setup lang="ts">
import { computed } from 'vue';
import type { Form } from '@/shared/form';
import { useText } from '@/shared/i18n';
import { UiCheckbox, UiColorField, UiColorMarker, UiTextArea, UiTextField } from '@/shared/ui';
import type { StoreForm } from './storeForm';
import type { Store } from './storesApi';

/** W10.1: the fields of a store, the same for a new one (dialog) and the chosen one (panel). */
const props = defineProps<{ form: Form<StoreForm, Store> }>();
const { t } = useText();
const previewName = computed(() => props.form.values.name.trim() || t('web.stores.store.previewEmpty'));
</script>

<template>
  <UiTextField v-bind="form.bind('name')" :label="t('web.stores.store.name')" required />
  <div class="store-color">
    <UiColorField v-bind="form.bind('color')" :label="t('web.stores.store.color')"
      :picker-label="t('web.stores.store.colorPicker')" :hint="t('web.stores.store.colorHint')" />
    <p class="store-color__preview">
      <span>{{ t('web.stores.store.preview') }}</span>
      <UiColorMarker :color="form.values.color" :label="previewName" />
    </p>
  </div>
  <UiTextArea v-bind="form.bind('description')" :label="t('web.stores.store.description')" :rows="2" />
  <UiTextField v-bind="form.bind('receiptText')" :label="t('web.stores.store.receiptText')"
    :hint="t('web.stores.store.receiptTextHint')" />
  <UiCheckbox v-bind="form.bind<boolean>('active')" :label="t('web.stores.store.active')" />
</template>

<style scoped>
.store-color {
  display: flex;
  flex-wrap: wrap;
  gap: var(--app-space-2) var(--app-space-5);
}

.store-color__preview {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-2);
  align-items: flex-start;
  min-width: 0;
  max-width: 100%;
  margin: 0;
  color: var(--app-text-muted);
  font-size: 0.875rem;
}
</style>
