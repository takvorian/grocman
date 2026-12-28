<script setup lang="ts">
import { TRY_AGAIN, useStoredMessages } from '@/shared/form';
import { useText } from '@/shared/i18n';
import { ReferenceFailure } from '@/shared/record';
import { UiMessage } from '@/shared/ui';
import type { BookingPreview } from './preview';

/** W19: why there is no preview: the server refuses this input already now, or could not be asked. */
defineProps<{ preview: BookingPreview<unknown>; nextField: string }>();
const { t } = useText();
const messages = useStoredMessages();
</script>

<template>
  <ReferenceFailure :list="preview" :text="t('web.booking.preview.failed')" :next-field="nextField" />
  <UiMessage v-if="preview.refusal.value.length > 0" politeness="polite">
    <span v-for="(refusal, index) in preview.refusal.value" :key="index">{{ messages.text(refusal, TRY_AGAIN) }}{{ ' ' }}</span>
  </UiMessage>
</template>
