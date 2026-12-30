<script setup lang="ts">
import { useTemplateRef } from 'vue';
import type { BookingRequest, BookingResult } from '@/shared/booking';
import { BookingDialog } from '@/shared/booking/form';
import StateChangeForm from './StateChangeForm.vue';

/** W03.3, W20.4: the form above the page that asked for it, with the entry and the action chosen there. */
defineProps<{ request: BookingRequest<'stateChange'> }>();
const emit = defineEmits<{ booked: [result: BookingResult]; changed: []; close: [] }>();
const KIND = 'stateChange';
const form = useTemplateRef('form');
</script>

<template>
  <BookingDialog v-slot="{ cancel }" :kind="KIND" :confirm-discard="() => form?.confirmDiscard()" @close="emit('close')">
    <StateChangeForm ref="form" :start="request" @booked="emit('booked', $event)" @changed="emit('changed')"
      @cancel="cancel" />
  </BookingDialog>
</template>
