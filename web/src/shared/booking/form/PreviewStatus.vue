<script setup lang="ts">
import { TRY_AGAIN, useStoredMessages } from '@/shared/form';
import { useText } from '@/shared/i18n';
import { ReferenceFailure } from '@/shared/record';
import { UiMessage } from '@/shared/ui';
import type { BookingPreview } from './preview';

/**
 * W19: why there is no preview: the server refuses this input already now, could not be asked, or has not answered yet. While an
 * answer to an input before is there (`outdated`), the entries say so themselves.
 */
defineProps<{ preview: BookingPreview<unknown>; nextField: string }>();
const { t } = useText();
const messages = useStoredMessages();
</script>

<template>
  <ReferenceFailure :list="preview" :text="t('web.booking.preview.failed')" :next-field="nextField" />
  <p v-if="preview.pending.value && !preview.outdated.value">{{ t('web.booking.preview.pending') }}</p>
  <UiMessage v-if="preview.refusal.value.length > 0" politeness="polite">
    <span v-for="(refusal, index) in preview.refusal.value" :key="index">{{ messages.text(refusal, TRY_AGAIN) }}{{ ' ' }}</span>
  </UiMessage>
</template>
