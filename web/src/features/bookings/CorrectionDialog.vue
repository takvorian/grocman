<script setup lang="ts">
import { useTemplateRef } from 'vue';
import type { BookingRequest, BookingResult } from '@/shared/booking';
import { BookingDialog } from '@/shared/booking/form';
import type { CorrectedField } from './correction';
import CorrectionForm from './CorrectionForm.vue';

/** W03.7: "correct amount", "change due date" and "change chill from" of an entry; its kind says which. */
defineProps<{ request: BookingRequest<CorrectedField> }>();
const emit = defineEmits<{ booked: [result: BookingResult]; changed: []; close: [] }>();
const form = useTemplateRef('form');
</script>

<template>
  <BookingDialog v-slot="{ cancel }" :kind="request.kind" :confirm-discard="() => form?.confirmDiscard()" @close="emit('close')">
    <CorrectionForm ref="form" :field="request.kind" :entry="request.entry" @booked="emit('booked', $event)" @changed="emit('changed')"
      @cancel="cancel" />
  </BookingDialog>
</template>
