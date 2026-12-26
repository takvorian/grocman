<script setup lang="ts">
import { computed, nextTick } from 'vue';
import { keepingFocus } from '@/shared/composables/focusReturn';
import type { Form } from '@/shared/form';
import { useFormat } from '@/shared/format';
import { useText } from '@/shared/i18n';
import { UiButton, UiTextField } from '@/shared/ui';
import CredentialField from './CredentialField.vue';
import { headerState, KEEP, type CredentialInput } from './credentials';
import { standingErrors } from './duplicates';
import { MOST_HEADERS } from './limits';
import type { HeaderInput, ServiceForm } from './serviceForm';
import type { BarcodeService } from './servicesApi';

/**
 * FM-BC-6: the request headers of an own service. Every value is a credential (D41 (e)); the server keeps the one
 * stored under the name of the header, so a renamed header needs its value again, and removing the row deletes it.
 */
const props = defineProps<{ form: Form<ServiceForm, BarcodeService>; service?: BarcodeService | undefined }>();
const { t } = useText();
const format = useFormat();
const headers = props.form.rows<HeaderInput>('headers');
const full = computed(() => props.form.values.headers.length >= MOST_HEADERS);
/** The server takes upper and lower case for the same name. */
const names = computed(() => props.form.values.headers.map(({ name }) => name.trim().toLowerCase()));

async function add(): Promise<void> {
  headers.add({ name: '', value: KEEP });
  await nextTick();
  document.getElementById(props.form.idOf(`headers[${headers.items.length - 1}].name`))?.focus();
}
</script>

<template>
  <fieldset class="service-rows" tabindex="-1" data-focus-home>
    <legend class="service-rows__title">{{ t('web.barcodeSettings.headers.title') }}</legend>
    <p class="service-rows__hint">{{ t('web.barcodeSettings.headers.hint') }}</p>
    <div v-for="(header, index) in form.values.headers" :key="headers.key(index)" class="service-rows__row" role="group"
      :aria-label="t('web.barcodeSettings.headers.row', [format.number(index + 1)])">
      <div class="service-rows__fields">
        <UiTextField v-bind="form.bind(`headers[${index}].name`)" :label="t('web.barcodeSettings.headers.name')"
          :errors="standingErrors(form.errorsOf(`headers[${index}].name`), names, index)" autocomplete="off"
          autocapitalize="off" :spellcheck="false" required />
        <CredentialField v-bind="form.bind<CredentialInput>(`headers[${index}].value`)"
          :label="t('web.barcodeSettings.headers.value')" :state="headerState(service, header.name)" />
      </div>
      <UiButton variant="quiet" icon="delete" :aria-label="t('web.barcodeSettings.headers.remove',
        [format.number(index + 1)])" @click="keepingFocus(() => headers.remove(index))" />
    </div>
    <p v-if="full" class="service-rows__hint">
      {{ t('web.barcodeSettings.headers.most', [format.number(MOST_HEADERS)]) }}
    </p>
    <div v-else>
      <UiButton variant="secondary" icon="add" :label="t('web.barcodeSettings.headers.add')" @click="add" />
    </div>
  </fieldset>
</template>

<style scoped src="./serviceRows.css"></style>
