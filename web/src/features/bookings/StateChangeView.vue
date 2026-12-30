<script setup lang="ts">
import { useTemplateRef } from 'vue';
import { BookingPage } from '@/shared/booking/form';
import { useText } from '@/shared/i18n';
import StateChangeForm from './StateChangeForm.vue';

/** W00.2, W20.4: the same form as a page; "cancel" starts it anew. */
const { t } = useText();
const KIND = 'stateChange';
const form = useTemplateRef('form');
</script>

<template>
  <BookingPage v-slot="{ booked, changed }" :title="t('web.nav.bookingStateChange')" :kind="KIND">
    <StateChangeForm ref="form" :start="{}" @booked="booked" @changed="changed" @cancel="form?.startAnew()" />
  </BookingPage>
</template>
