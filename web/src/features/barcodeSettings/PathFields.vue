<script setup lang="ts">
import { computed, nextTick } from 'vue';
import { keepingFocus } from '@/shared/composables/focusReturn';
import type { Form } from '@/shared/form';
import { useFormat } from '@/shared/format';
import { enumKey, useText } from '@/shared/i18n';
import { LOOKUP_FIELDS } from '@/shared/i18n/dynamicKeys';
import { FieldErrors, UiButton, UiSelectField, UiTextField, type FieldMessage } from '@/shared/ui';
import { standingErrors } from './duplicates';
import type { PathInput, ServiceForm } from './serviceForm';
import type { BarcodeService } from './servicesApi';

/**
 * FM-BC-6: the JSON path of each field an own service tells. Bound to the field `paths` as a whole
 * (`form.bind('paths')`), so that "a path for the name is missing" is said here; each row has fields of its own.
 */
const props = defineProps<{ id: string; form: Form<ServiceForm, BarcodeService>; errors: readonly FieldMessage[] }>();
const { t } = useText();
const format = useFormat();
const paths = props.form.rows<PathInput>('paths');
const errorsId = computed(() => `${props.id}-errors`);
const fields = computed(() => LOOKUP_FIELDS.map((value) => ({ value, label: t(enumKey('LookupField', value)) })));
const chosen = computed(() => props.form.values.paths.map(({ lookupField }) => lookupField));
/** The field a new row starts with; none once every field has its path. */
const unused = computed(() => LOOKUP_FIELDS.find((field) => !chosen.value.includes(field)));

const EXAMPLES = ['$.product.name', '$.items[0].title'];

/** A message about the rows as a whole goes as soon as they are right. */
function rowsChanged(): void {
  if (props.errors.length > 0) {
    props.form.touch('paths');
  }
}

async function add(lookupField: PathInput['lookupField']): Promise<void> {
  paths.add({ lookupField, path: '' });
  rowsChanged();
  await nextTick();
  document.getElementById(props.form.idOf(`paths[${paths.items.length - 1}].lookupField`))?.focus();
}

function choose(index: number, field: string): void {
  props.form.set(`paths[${index}].lookupField`, field);
  rowsChanged();
}
</script>

<template>
  <fieldset :id="id" class="service-rows" tabindex="-1" data-focus-home
    :aria-describedby="errors.length > 0 ? errorsId : undefined">
    <legend class="service-rows__title">{{ t('web.barcodeSettings.paths.title') }}</legend>
    <p class="service-rows__hint">{{ t('web.barcodeSettings.paths.hint', EXAMPLES) }}</p>
    <FieldErrors :id="errorsId" :errors="errors" />
    <div v-for="(_path, index) in form.values.paths" :key="paths.key(index)" class="service-rows__row" role="group"
      :aria-label="t('web.barcodeSettings.paths.row', [format.number(index + 1)])">
      <div class="service-rows__fields">
        <UiSelectField v-bind="form.bind(`paths[${index}].lookupField`)" :label="t('web.barcodeSettings.paths.field')"
          :options="fields" :errors="standingErrors(form.errorsOf(`paths[${index}].lookupField`), chosen, index)"
          @update:model-value="choose(index, $event)" />
        <UiTextField v-bind="form.bind(`paths[${index}].path`)" :label="t('web.barcodeSettings.paths.path')"
          autocomplete="off" autocapitalize="off" :spellcheck="false" required />
      </div>
      <UiButton variant="quiet" icon="delete" :aria-label="t('web.barcodeSettings.paths.remove',
        [format.number(index + 1)])" @click="keepingFocus(() => paths.remove(index))" />
    </div>
    <div v-if="unused !== undefined">
      <UiButton variant="secondary" icon="add" :label="t('web.barcodeSettings.paths.add')" @click="add(unused)" />
    </div>
  </fieldset>
</template>

<style scoped src="./serviceRows.css"></style>
