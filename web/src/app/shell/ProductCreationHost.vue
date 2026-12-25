<script setup lang="ts">
import { onBeforeUnmount, shallowRef, watch, type Component } from 'vue';
import { useRoute } from 'vue-router';
import { openProductCreation } from '@/shared/composables/productCreation';

/**
 * W05.6: shows the creation of a product another page asked for (`createProductInDialog`), loaded with the first use. The
 * caller gets its answer in any case: when the page below changes or the session ends, that nothing was created.
 */
const route = useRoute();
const request = openProductCreation();
const dialog = shallowRef<Component>();

async function load(): Promise<void> {
  try {
    dialog.value = (await import('@/features/products/ProductCreationDialog.vue')).default;
  } catch (error) {
    request.value?.answer(undefined);
    throw error; // the global handler says it
  }
}
watch(request, (asked) => (asked !== undefined && dialog.value === undefined ? load() : undefined));

const giveUp = (): void => request.value?.answer(undefined);
watch(() => route.path, giveUp);
onBeforeUnmount(giveUp);
</script>

<template>
  <component :is="dialog" v-if="request !== undefined && dialog !== undefined" :start="request.start"
    @created="request.answer" @close="giveUp" />
</template>
