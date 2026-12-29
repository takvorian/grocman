<script setup lang="ts">
import { useTemplateRef } from 'vue';
import type { BookingRequest, BookingResult } from '@/shared/booking';
import { BookingDialog } from '@/shared/booking/form';
import MergeForm from './MergeForm.vue';

/** W03.4, W20.3: the form above the page that asked for it, with the entries marked there. */
defineProps<{ request: BookingRequest<'merge'> }>();
const emit = defineEmits<{ booked: [result: BookingResult]; changed: []; close: [] }>();
const KIND = 'merge';
const form = useTemplateRef('form');
</script>

<template>
  <BookingDialog v-slot="{ cancel }" :kind="KIND" :confirm-discard="() => form?.confirmDiscard()" @close="emit('close')">
    <MergeForm ref="form" :start="request" @booked="emit('booked', $event)" @changed="emit('changed')"
      @cancel="cancel" />
  </BookingDialog>
</template>
