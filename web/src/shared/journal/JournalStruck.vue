<script setup lang="ts">
/** W21.3: what a reversed booking says is struck through; that it was reversed also stands in words at its type. */
defineProps<{ struck: boolean }>();
</script>

<template>
  <s v-if="struck"><slot /></s>
  <slot v-else />
</template>
