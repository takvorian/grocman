<script setup lang="ts">
import { onMounted } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import {
  calendarDate, decimal, FormActions, FormStatus, maxLength, navigateAfterSave, patchBody, RecordUnavailable, required,
  useForm, useRoutedRecord, type FormState,
} from '@/shared/form';
import { fromApiNumber, toApiNumber } from '@/shared/format';
import { useText } from '@/shared/i18n';
import {
  UiButton, UiCheckbox, UiDateField, UiDecimalField, UiPageHeader, UiSelectField, UiTextArea, UiTextField,
} from '@/shared/ui';
import { CATEGORIES, demoApi, type DemoChange, type DemoItem } from './demoServer';

/**
 * An edit page as CLAUDE.md describes it ("How to build an edit page"), on the test-only demo resource; an item that
 * does not exist (any more) or could not be loaded shows `RecordUnavailable`.
 */
interface DemoForm {
  name: string;
  note: string;
  quantity: string;
  category: string;
  bestBefore: string;
  active: boolean;
  lines: { amount: string }[];
}

const { t } = useText();
const route = useRoute();
const router = useRouter();
/** DECIMAL(15,4): the field and its rule share the limits. */
const AMOUNT_DIGITS = { fractionDigits: 4, integerDigits: 11 };
const AMOUNT = decimal(AMOUNT_DIGITS);

function toForm(item: DemoItem): FormState<DemoForm> {
  return {
    values: {
      name: item.name, note: item.note ?? '', quantity: fromApiNumber(item.quantity),
      category: item.category, bestBefore: item.bestBefore ?? '', active: item.active,
      lines: item.lines.map((line) => ({ amount: fromApiNumber(line.amount) })),
    },
    version: item.version,
  };
}

/** A required amount (the rules ran before saving). */
function toNumber(canonical: string): number {
  return toApiNumber(canonical) ?? 0;
}

function toChange(changes: Partial<DemoForm>): DemoChange {
  const body = patchBody(changes, ['note', 'bestBefore']) as DemoChange & Partial<Record<keyof DemoForm, unknown>>;
  return {
    ...body,
    ...(changes.quantity === undefined ? {} : { quantity: toNumber(changes.quantity) }),
    ...(changes.lines === undefined ? {} : { lines: changes.lines.map((line) => ({ amount: toNumber(line.amount) })) }),
  };
}

const record = useRoutedRecord({ idParam: route.params.id, reload: load, onGone: () => form.reset() });
const { id } = record;

async function load(): Promise<void> {
  const item = await record.load(() => demoApi.get(id));
  if (item !== undefined) {
    const state = toForm(item);
    form.load(state.values, state.version);
  }
}

const EMPTY: DemoForm = { name: '', note: '', quantity: '', category: '', bestBefore: '', active: false, lines: [] };

function backToList(): void {
  void router.push({ name: 'demoList' });
}

const form = useForm({
  id: 'demo-edit',
  initial: EMPTY,
  rules: {
    name: [required(), maxLength(40)], quantity: [required(), AMOUNT], category: [required()],
    bestBefore: [calendarDate()],
    'lines[].amount': [required(), AMOUNT],
  },
  save: (_values, { version, changes }) => record.guard(() => demoApi.patch(id, { ...toChange(changes), version })),
  saved: toForm,
  reload: load,
});

const lines = form.rows<{ amount: string }>('lines');
const categories = CATEGORIES.map((category) => ({ value: category, label: category }));

onMounted(load);

async function submit(): Promise<void> {
  if (await form.submit() !== undefined) {
    await navigateAfterSave(form, router, { name: 'demoList' });
  }
}
</script>

<template>
  <RecordUnavailable v-if="record.unavailable.value" :record="record" :to="{ name: 'demoList' }" />
  <template v-else>
    <UiPageHeader :title="t('web.demo.edit')" />
    <form class="demo-edit" novalidate @submit.prevent="submit">
      <UiTextField v-bind="form.bind('name')" :label="t('web.demo.name')" />
      <UiTextArea v-bind="form.bind('note')" :label="t('web.demo.note')" />
      <UiDecimalField v-bind="form.bind('quantity')" :label="t('web.demo.quantity')" :fraction-digits="4" :min="0" />
      <UiSelectField v-bind="form.bind('category')" :label="t('web.demo.category')" :options="categories" />
      <UiDateField v-bind="form.bind('bestBefore')" :label="t('web.demo.bestBefore')" />
      <UiCheckbox v-bind="form.bind<boolean>('active')" :label="t('web.demo.active')" />
      <fieldset class="demo-edit__lines">
        <legend>{{ t('web.demo.lines') }}</legend>
        <div v-for="(_line, index) in lines.items" :key="lines.key(index)" class="demo-edit__line">
          <UiDecimalField v-bind="form.bind(`lines[${index}].amount`)" :label="t('web.demo.amount', [index + 1])"
            :fraction-digits="4" />
          <UiButton variant="quiet" icon="delete" :aria-label="t('web.demo.removeLine', [index + 1])"
            @click="lines.remove(index)" />
          <UiButton v-if="index > 0" variant="quiet" :label="t('web.demo.moveUp', [index + 1])"
            @click="lines.move(index, index - 1)" />
        </div>
        <UiButton variant="secondary" icon="add" :label="t('web.demo.addLine')" @click="lines.add({ amount: '' })" />
      </fieldset>
      <FormStatus :form="form" />
      <FormActions :form="form" @cancel="backToList" />
    </form>
  </template>
</template>
