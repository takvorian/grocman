<script setup lang="ts">
import { computed } from 'vue';
import type { Form } from '@/shared/form';
import { browserTimeZone, installationTimeZone } from '@/shared/format';
import { useText } from '@/shared/i18n';
import { ReferenceFailure } from '@/shared/record';
import { UiDateTimeField, UiSelectField, UiTextArea } from '@/shared/ui';
import type { BookingHead } from './bookingHead';

/**
 * FM-BK-4, FM-BK-5: the fields every booking has: its key (if its type has any), a note and when it happened; a reversal happens
 * when it is booked (`withoutTime`). `booking`: a `BookingForm`, or the head of a booking that is a part of another form, whose
 * fields it finds by the same names. `automaticKey`: what no key means where the server then chooses one itself (FM-P-6).
 */
const props = defineProps<{
  booking: { head: BookingHead; form: Pick<Form<object, unknown>, 'bind' | 'idOf'> };
  keyLabel?: string;
  automaticKey?: string;
  /** What is to be said about the key: that it is a proposal, or why there is none. */
  keyHint?: { class?: string; hint?: string };
  withoutTime?: boolean;
}>();
const { t } = useText();
const isKeyDemanded = computed(() => props.booking.head.keyRequired.value && props.automaticKey === undefined);
/** Q-NF-5: said only where the clock of the user shows another time than the installation's. */
const timeHint = computed(() => (browserTimeZone() === installationTimeZone.value ? t('web.booking.form.occurredAtHint')
  : t('web.booking.form.occurredAtZoneHint', [installationTimeZone.value])));
</script>

<template>
  <ReferenceFailure :list="booking.head.types" :text="t('web.booking.form.keysFailed')"
    :next-field="booking.form.idOf('keyId')" />
  <UiSelectField v-if="booking.head.hasKeys.value" v-bind="{ ...booking.form.bind('keyId'), ...keyHint }"
    :label="keyLabel ?? t('web.booking.form.key')" :options="booking.head.keys.value"
    :placeholder="automaticKey ?? (isKeyDemanded ? t('web.booking.form.chooseKey') : t('web.booking.form.noKey'))"
    :required="isKeyDemanded" />
  <UiTextArea v-bind="booking.form.bind('note')" :label="t('web.booking.form.note')" :rows="2" />
  <UiDateTimeField v-if="!withoutTime" v-bind="booking.form.bind('occurredAt')" :label="t('web.booking.form.occurredAt')"
    :hint="timeHint" />
</template>
