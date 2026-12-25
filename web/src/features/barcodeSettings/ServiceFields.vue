<script setup lang="ts">
import { computed } from 'vue';
import type { Form } from '@/shared/form';
import { useFormat } from '@/shared/format';
import { useText } from '@/shared/i18n';
import { UiCheckbox, UiDecimalField, UiTextField } from '@/shared/ui';
import CredentialField from './CredentialField.vue';
import { keyState, type CredentialInput } from './credentials';
import HeaderFields from './HeaderFields.vue';
import { MAX_TIMEOUT_SECONDS, MIN_TIMEOUT_SECONDS } from './limits';
import PathFields from './PathFields.vue';
import { isShipped, type PathInput, type ServiceForm } from './serviceForm';
import type { BarcodeService } from './servicesApi';

/**
 * W23.3: the fields of a barcode service, for a new one (without `service`) and the chosen one. A shipped service lets
 * only some of them change (D41 (d)); the others are not controls there.
 */
const props = defineProps<{ form: Form<ServiceForm, BarcodeService>; service?: BarcodeService | undefined }>();
const { t } = useText();
const format = useFormat();
const own = computed(() => props.service === undefined || !isShipped(props.service));
const withKey = computed(() => own.value || props.service?.needsKey === true);

/** The placeholders of an address: part of its notation, the same in every language. */
const BARCODE = '{barcode}';
const KEY = '{key}';

/** What the service gets without an entry; the server names it only while there is none. */
const contactHint = computed(() => (props.service === undefined || props.service.contact !== undefined
  ? t('web.barcodeSettings.service.contactHint')
  : t('web.barcodeSettings.service.contactUsedHint', [props.service.contactUsed])));
</script>

<template>
  <UiTextField v-if="own" v-bind="form.bind('name')" :label="t('web.barcodeSettings.service.name')" autocomplete="off"
    required />
  <UiCheckbox v-bind="form.bind<boolean>('active')" :label="t('web.barcodeSettings.service.active')" />
  <UiTextField v-if="own" v-bind="form.bind('address')" :label="t('web.barcodeSettings.service.address')"
    :hint="t('web.barcodeSettings.service.addressHint', [BARCODE, KEY])" autocomplete="off" autocapitalize="off"
    :spellcheck="false" required />
  <CredentialField v-if="withKey" v-bind="form.bind<CredentialInput>('key')" removable
    :label="t('web.barcodeSettings.service.key')" :state="keyState(service)"
    :hint="own ? t('web.barcodeSettings.service.keyHint', [KEY]) : undefined" />
  <template v-if="own">
    <HeaderFields :form="form" :service="service" />
    <PathFields v-bind="form.bind<PathInput[]>('paths')" :form="form" />
  </template>
  <UiDecimalField v-bind="form.bind('timeoutSeconds')" :label="t('web.barcodeSettings.service.timeout')"
    :fraction-digits="0" :min="MIN_TIMEOUT_SECONDS" :max="MAX_TIMEOUT_SECONDS" required
    :hint="t('web.barcodeSettings.service.timeoutHint',
      [format.number(MIN_TIMEOUT_SECONDS), format.number(MAX_TIMEOUT_SECONDS)])" />
  <UiTextField v-bind="form.bind('contact')" :label="t('web.barcodeSettings.service.contact')" :hint="contactHint"
    autocomplete="off" autocapitalize="off" :spellcheck="false" />
</template>
