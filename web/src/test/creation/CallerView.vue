<script setup lang="ts">
import { ref } from 'vue';
import type { Ref as RecordRef } from '@/api';
import { createProductInDialog } from '@/shared/composables/productCreation';
import { useText } from '@/shared/i18n';
import { UiButton, UiPageHeader, UiTextField } from '@/shared/ui';

/** Test support only (W05.6): its own input stays while the product is created. */
const { t } = useText();
const note = ref('');
const answers = ref<(RecordRef | undefined)[]>([]);

async function create(): Promise<void> {
  answers.value.push(await createProductInDialog({ name: note.value }));
}
</script>

<template>
  <UiPageHeader :title="t('web.products.title')" />
  <UiTextField id="caller-note" v-model="note" :label="t('web.products.barcodes.note')" />
  <UiButton :label="t('web.products.new')" @click="create" />
  <output v-for="(answer, index) in answers" :key="index">{{ answer?.id ?? 0 }}</output>
</template>
