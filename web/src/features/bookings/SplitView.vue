<script setup lang="ts">
import { useTemplateRef } from 'vue';
import { BookingPage } from '@/shared/booking/form';
import { useText } from '@/shared/i18n';
import SplitForm from './SplitForm.vue';

/** W00.2, W20.2: the same form as a page; "cancel" starts it anew. */
const { t } = useText();
const KIND = 'split';
const form = useTemplateRef('form');
</script>

<template>
  <BookingPage v-slot="{ booked, changed }" :title="t('web.nav.bookingSplit')" :kind="KIND">
    <SplitForm ref="form" :start="{}" @booked="booked" @changed="changed" @cancel="form?.startAnew()" />
  </BookingPage>
</template>
