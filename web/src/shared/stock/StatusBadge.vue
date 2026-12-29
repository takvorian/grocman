<script setup lang="ts">
import { enumKey, useText } from '@/shared/i18n';
import { UiBadge, type BadgeTone } from '@/shared/ui';
import type { StockStatus } from './stockApi';

/** FM-S-3: one status of stock as the server gives it, in the same word and mark everywhere (Q-UX-4: the colour only repeats the word). */
defineProps<{ status: StockStatus }>();
const { t } = useText();

const TONES: Readonly<Record<StockStatus, BadgeTone>> = {
  EXPIRED: 'warning', EXPIRING: 'accent', TO_CHILL: 'accent', OPENED: 'neutral', BELOW_MIN: 'warning', OUT_OF_STOCK: 'muted',
};
</script>

<template>
  <UiBadge :tone="TONES[status]">{{ t(enumKey('StockStatus', status)) }}</UiBadge>
</template>
