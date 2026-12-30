<script setup lang="ts">
import { useTemplateRef } from 'vue';
import type { BookingRequest, BookingResult } from '@/shared/booking';
import { BookingDialog } from '@/shared/booking/form';
import TransferForm from './TransferForm.vue';

/** W03.3, W20.1: the form above the page that asked for it, with the product or the entry chosen there. */
defineProps<{ request: BookingRequest<'transfer'> }>();
const emit = defineEmits<{ booked: [result: BookingResult]; changed: []; close: [] }>();
const KIND = 'transfer';
const form = useTemplateRef('form');
</script>

<template>
  <BookingDialog v-slot="{ cancel }" :kind="KIND" :confirm-discard="() => form?.confirmDiscard()" @close="emit('close')">
    <TransferForm ref="form" :start="request" @booked="emit('booked', $event)" @changed="emit('changed')"
      @cancel="cancel" />
  </BookingDialog>
</template>
