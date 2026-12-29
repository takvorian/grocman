<script setup lang="ts">
import { useTemplateRef } from 'vue';
import { BookingPage } from '@/shared/booking/form';
import { useText } from '@/shared/i18n';
import TransferForm from './TransferForm.vue';

/** W00.2, W20.1: the same form as a page; "cancel" starts it anew. */
const { t } = useText();
const KIND = 'transfer';
const form = useTemplateRef('form');
</script>

<template>
  <BookingPage v-slot="{ booked, changed }" :title="t('web.nav.bookingTransfer')" :kind="KIND">
    <TransferForm ref="form" :start="{}" @booked="booked" @changed="changed" @cancel="form?.startAnew()" />
  </BookingPage>
</template>
