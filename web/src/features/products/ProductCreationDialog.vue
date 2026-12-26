<script setup lang="ts">
import { useTemplateRef } from 'vue';
import type { Ref as RecordRef } from '@/api';
import type { ProductCreationStart } from '@/shared/composables/productCreation';
import { useText } from '@/shared/i18n';
import { UiDialog } from '@/shared/ui';
import ProductCreation from './ProductCreation.vue';

/** W05.6: the creation of a product above the page that needs it; it ends with one product or none. */
defineProps<{ start: ProductCreationStart }>();
const emit = defineEmits<{ created: [product: RecordRef]; close: [] }>();
const { t } = useText();
const creation = useTemplateRef<InstanceType<typeof ProductCreation>>('creation');

async function close(): Promise<void> {
  if (await creation.value?.confirmDiscard() !== false) {
    emit('close');
  }
}
</script>

<template>
  <UiDialog open size="large" :title="t('web.products.new')" :close-label="t('web.dialog.close')" @close="close">
    <ProductCreation ref="creation" called :start="start" @created="emit('created', $event)" @cancel="close" />
  </UiDialog>
</template>
