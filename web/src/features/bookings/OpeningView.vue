<script setup lang="ts">
import { useTemplateRef } from 'vue';
import { BookingPage } from '@/shared/booking/form';
import { useText } from '@/shared/i18n';
import OpeningForm from './OpeningForm.vue';

/** W00.2, W19: the same form as a page; "cancel" starts it anew. */
const { t } = useText();
const KIND = 'opening';
const form = useTemplateRef('form');
</script>

<template>
  <BookingPage v-slot="{ booked, changed }" :title="t('web.nav.bookingOpen')" :kind="KIND">
    <OpeningForm ref="form" :start="{}" @booked="booked" @changed="changed" @cancel="form?.startAnew()" />
  </BookingPage>
</template>
