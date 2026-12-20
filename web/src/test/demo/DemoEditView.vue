<script setup lang="ts">
import { onMounted } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import {
  decimal, FormActions, FormStatus, maxLength, patchBody, required, useForm, type FormState,
} from '@/shared/form';
import { decimalToInput, parseDecimalInput } from '@/shared/format';
import { useText } from '@/shared/i18n';
import { UiButton, UiCheckbox, UiPageHeader, UiSelectField, UiTextArea, UiTextField } from '@/shared/ui';
import { CATEGORIES, demoApi, type DemoChange, type DemoItem } from './demoServer';

/** An edit page as CLAUDE.md describes it ("How to build an edit page"), on the test-only demo resource. */
interface DemoForm {
  name: string;
  note: string;
  quantity: string;
  category: string;
  bestBefore: string;
  active: boolean;
  lines: { amount: string }[];
}

const { t, locale } = useText();
const route = useRoute();
const router = useRouter();
const id = Number(route.params.id);
const AMOUNT = decimal({ fractionDigits: 4, integerDigits: 11 });

function toForm(item: DemoItem): FormState<DemoForm> {
  return {
    values: {
      name: item.name, note: item.note ?? '', quantity: decimalToInput(locale.value, item.quantity),
      category: item.category, bestBefore: item.bestBefore ?? '', active: item.active,
      lines: item.lines.map((line) => ({ amount: decimalToInput(locale.value, line.amount) })),
    },
    version: item.version,
  };
}

function toNumber(text: string): number {
  return Number(parseDecimalInput(locale.value, text));
}

function toChange(changes: Partial<DemoForm>): DemoChange {
  const body = patchBody(changes, ['note', 'bestBefore']) as DemoChange & Partial<Record<keyof DemoForm, unknown>>;
  return {
    ...body,
    ...(changes.quantity === undefined ? {} : { quantity: toNumber(changes.quantity) }),
    ...(changes.lines === undefined ? {} : { lines: changes.lines.map((line) => ({ amount: toNumber(line.amount) })) }),
  };
}

async function load(): Promise<void> {
  const state = toForm(await demoApi.get(id));
  form.load(state.values, state.version);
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
    'lines[].amount': [required(), AMOUNT],
  },
  save: (_values, { version, changes }) => demoApi.patch(id, { ...toChange(changes), version }),
  saved: toForm,
  reload: load,
});

const lines = form.rows<{ amount: string }>('lines');
const categories = CATEGORIES.map((category) => ({ value: category, label: category }));

onMounted(load);

async function submit(): Promise<void> {
  if (await form.submit() !== undefined) {
    await router.push({ name: 'demoList' });
  }
}
</script>

<template>
  <UiPageHeader :title="t('web.demo.edit')" />
  <form class="demo-edit" novalidate @submit.prevent="submit">
    <UiTextField v-bind="form.bind('name')" :label="t('web.demo.name')" />
    <UiTextArea v-bind="form.bind('note')" :label="t('web.demo.note')" />
    <UiTextField v-bind="form.bind('quantity')" :label="t('web.demo.quantity')" inputmode="decimal" />
    <UiSelectField v-bind="form.bind('category')" :label="t('web.demo.category')" :options="categories" />
    <UiTextField v-bind="form.bind('bestBefore')" type="date" :label="t('web.demo.bestBefore')" />
    <UiCheckbox v-bind="form.bind<boolean>('active')" :label="t('web.demo.active')" />
    <fieldset class="demo-edit__lines">
      <legend>{{ t('web.demo.lines') }}</legend>
      <div v-for="(_line, index) in lines.items" :key="lines.key(index)" class="demo-edit__line">
        <UiTextField v-bind="form.bind(`lines[${index}].amount`)" :label="t('web.demo.amount', [index + 1])"
          inputmode="decimal" />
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
