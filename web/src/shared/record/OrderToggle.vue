<script setup lang="ts">
import { useText } from '@/shared/i18n';
import { UiButton } from '@/shared/ui';

/**
 * W08.1, W10.3: switches a part of the page between its table and its order (`RecordOrderList`). It stands in the head of
 * the part, outside both, so that it keeps the focus.
 */
const ordering = defineModel<boolean>({ required: true });
const { t } = useText();
</script>

<template>
  <UiButton variant="secondary" :icon="ordering ? 'check' : 'dragHandle'"
    :label="ordering ? t('web.order.done') : t('web.order.change')" @click="ordering = !ordering" />
</template>
