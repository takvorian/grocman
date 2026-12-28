<script setup lang="ts">
import { useTemplateRef } from 'vue';
import { BookingPage } from '@/shared/booking/form';
import { useText } from '@/shared/i18n';
import MergeForm from './MergeForm.vue';

/** W00.2, W20.3: the same form as a page; "cancel" starts it anew. */
const { t } = useText();
const KIND = 'merge';
const form = useTemplateRef('form');
</script>

<template>
  <BookingPage v-slot="{ booked, changed }" :title="t('web.nav.bookingMerge')" :kind="KIND">
    <MergeForm ref="form" :start="{}" @booked="booked" @changed="changed" @cancel="form?.startAnew()" />
  </BookingPage>
</template>
