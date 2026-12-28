<script setup lang="ts">
import { useTemplateRef } from 'vue';
import type { BookingRequest, BookingResult } from '@/shared/booking';
import { BookingDialog } from '@/shared/booking/form';
import ConsumptionForm from './ConsumptionForm.vue';

/** W03.3, W19: the form above the page that asked for it, with the product or the entry chosen there. */
defineProps<{ request: BookingRequest<'consumption'> }>();
const emit = defineEmits<{ booked: [result: BookingResult]; changed: []; close: [] }>();
const KIND = 'consumption';
const form = useTemplateRef('form');
</script>

<template>
  <BookingDialog v-slot="{ cancel }" :kind="KIND" :confirm-discard="() => form?.confirmDiscard()" @close="emit('close')">
    <ConsumptionForm ref="form" :start="request" @booked="emit('booked', $event)" @changed="emit('changed')"
      @cancel="cancel" />
  </BookingDialog>
</template>
