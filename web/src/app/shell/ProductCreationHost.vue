<script setup lang="ts">
import { onBeforeUnmount, shallowRef, watch, type Component } from 'vue';
import { useRoute } from 'vue-router';
import type { Permission } from '@/api';
import { useSessionStore } from '@/app/stores/session';
import { openProductCreation } from '@/shared/composables/productCreation';

/**
 * W05.6: shows the creation of a product another page asked for (`createProductInDialog`), loaded with the first use. The
 * caller gets its answer in any case: when the page below changes or the session ends, or the user may not create
 * products, that nothing was created. What the dialog leaves open (a picture that could not be taken over) is said here,
 * above the page.
 */
const PERMISSIONS: readonly Permission[] = ['MASTERDATA_WRITE'];
const route = useRoute();
const session = useSessionStore();
const request = openProductCreation();
const dialog = shallowRef<Component>();
const partsLeft = shallowRef<Component>();

async function load(): Promise<void> {
  try {
    const [creation, left] = await Promise.all([
      import('@/features/products/ProductCreationDialog.vue'), import('@/features/products/PartsLeft.vue')]);
    dialog.value = creation.default;
    partsLeft.value = left.default;
  } catch (error) {
    request.value?.answer(undefined);
    throw error; // the global handler says it
  }
}
const giveUp = (): void => request.value?.answer(undefined);
watch(request, (asked) => {
  if (asked === undefined) {
    return undefined;
  }
  if (!session.holdsAny(PERMISSIONS)) {
    giveUp();
    return undefined;
  }
  return dialog.value === undefined ? load() : undefined;
});
watch(() => route.path, giveUp);
onBeforeUnmount(giveUp);
</script>

<template>
  <component :is="dialog" v-if="request !== undefined && dialog !== undefined" :start="request.start"
    @created="request.answer" @close="giveUp" />
  <!-- one takes the place of the other, so that each finds what the one before has left -->
  <component :is="partsLeft" v-else-if="partsLeft !== undefined" />
</template>
