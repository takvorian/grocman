<script setup lang="ts">
/** An icon of the icon set (OpenIcons, bundled); decorative: the meaning is always in a text or an aria label. */
defineProps<{ name: string }>();
</script>

<template>
  <i :class="['oi', `oi-${name}`, 'app-icon']" aria-hidden="true"></i>
</template>
