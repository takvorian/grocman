<script setup lang="ts">
import { fileUrl } from '@/api';
import { UiColorMarker } from '@/shared/ui';
import type { Store } from './storesApi';

/**
 * FM-L-2: a store as its logo, or without one as its name on its colour. The logo stands on white in both colour
 * schemes: most are drawn for it, and one with transparent parts would vanish on a dark ground. Beside the name of the
 * store it is decoration (`decorative`).
 */
withDefaults(defineProps<{
  store: Pick<Store, 'name' | 'color' | 'logoFileId'>;
  size?: 'small' | 'large';
  /** The text of the picture ("Logo of ALDI"); without it, the name beside it says all. */
  alt?: string;
}>(), { size: 'small', alt: '' });
</script>

<template>
  <img v-if="store.logoFileId !== undefined" class="store-logo" :class="`store-logo--${size}`"
    :src="fileUrl(store.logoFileId)" :alt="alt">
  <UiColorMarker v-else class="store-logo__name" :class="`store-logo__name--${size}`" :color="store.color"
    :label="store.name" :aria-hidden="alt === '' ? 'true' : undefined" />
</template>

<style scoped>
.store-logo {
  display: block;
  padding: 0.125rem;
  object-fit: contain;
  background: #ffffff;
  border: 1px solid var(--app-border);
  border-radius: 6px;
}

.store-logo--small {
  width: 2rem;
  height: 2rem;
}

.store-logo--large {
  width: 5rem;
  height: 5rem;
}

.store-logo__name--small {
  max-width: 5rem;
}
</style>
