<script setup lang="ts">
import { useTemplateRef } from 'vue';
import { BookingPage } from '@/shared/booking/form';
import { useText } from '@/shared/i18n';
import SpoilageForm from './SpoilageForm.vue';

/** W00.2, W19: the same form as a page; "cancel" starts it anew. */
const { t } = useText();
const KIND = 'spoilage';
const form = useTemplateRef('form');
</script>

<template>
  <BookingPage v-slot="{ booked, changed }" :title="t('web.nav.bookingSpoil')" :kind="KIND">
    <SpoilageForm ref="form" :start="{}" @booked="booked" @changed="changed" @cancel="form?.startAnew()" />
  </BookingPage>
</template>
