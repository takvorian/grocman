<script setup lang="ts">
import { computed, ref, watch } from 'vue';
import { api, call, type LanguageDetailsResponse } from '@/api';
import { FormActions, FormStatus, maxLength, pattern, required, useForm } from '@/shared/form';
import { textKey, useText, type TextKey } from '@/shared/i18n';
import { UiCheckbox, UiDialog, UiTextField } from '@/shared/ui';
import { FALLBACK } from './textsApi';

/**
 * W25.3: add a language (code, name, active) or change one (name, active, default language). The code is checked as
 * the server checks it (a language with an optional region, `pt-BR`, `es-419`); every refusal of the server (an
 * existing code, deactivating English or the default language) is shown in the form with the server's reason. What
 * the server would refuse is not offered (W25.1): English and the default language stay active, the default language
 * changes only by making another one the default, and only an active language can become it; the check box says why.
 */
const props = defineProps<{ open: boolean; language?: LanguageDetailsResponse }>();
const emit = defineEmits<{ close: []; saved: [language: LanguageDetailsResponse] }>();
const { t } = useText();

/** Backend `LanguageCode`: two or three letters, optionally a region of two letters or three digits. */
const CODE = /^\s*[A-Za-z]{2,3}(?:-(?:[A-Za-z]{2}|\d{3}))?\s*$/;
/** Backend `LanguageCode.MAX_LENGTH`: the longest code, `abc-419`. */
const CODE_MAX_LENGTH = 7;
/** Backend `Language.NAME_MAX_LENGTH`. */
const NAME_MAX_LENGTH = 100;

interface LanguageForm {
  code: string;
  name: string;
  active: boolean;
  defaultLanguage: boolean;
}

const EMPTY: LanguageForm = { code: '', name: '', active: true, defaultLanguage: false };

const form = useForm<LanguageForm, LanguageDetailsResponse>({
  id: 'language',
  initial: EMPTY,
  rules: {
    code: [required(), pattern(CODE, textKey('web.languages.codeInvalid'))],
    name: [required(), maxLength(NAME_MAX_LENGTH)],
  },
  labels: { code: textKey('web.languages.code'), name: textKey('web.languages.name') },
  save: (values, { version }) => (props.language === undefined
    ? call(api.createLanguage({ body: { code: values.code.trim(), name: values.name, active: values.active } }))
    : call(api.updateLanguage({ path: { code: props.language.code }, body: { name: values.name,
      active: values.active, defaultLanguage: values.defaultLanguage, version } }))),
  saved: (language) => ({ values: { ...language }, version: language.version }),
  reload: async () => {
    if (props.language !== undefined) {
      loadLanguage(await call(api.language({ path: { code: props.language.code } })));
    }
  },
});

/** The language as loaded (also after "reload") is the default language. */
const loadedDefault = ref(false);

/** Why "active" cannot be changed now, if it cannot (backend `LanguageService.update`). */
const activeLock = computed<TextKey | undefined>(() => {
  if (props.language?.code === FALLBACK) {
    return textKey('web.languages.fallbackActive');
  }
  return form.values.defaultLanguage ? textKey('web.languages.defaultActive') : undefined;
});
/** Why "default language" cannot be changed now, if it cannot. */
const defaultLock = computed<TextKey | undefined>(() => {
  if (loadedDefault.value) {
    return textKey('web.languages.defaultStays');
  }
  return form.values.active ? undefined : textKey('web.languages.defaultNeedsActive');
});

function loadLanguage(language: LanguageDetailsResponse | undefined): void {
  loadedDefault.value = language?.defaultLanguage === true;
  form.load(language === undefined ? EMPTY : { code: language.code, name: language.name, active: language.active,
    defaultLanguage: language.defaultLanguage }, language?.version);
}

watch(() => [props.open, props.language] as const, ([open, language]) => {
  if (open) {
    loadLanguage(language);
  }
}, { immediate: true });

async function close(): Promise<void> {
  if (await form.confirmDiscard()) {
    emit('close');
  }
}

async function submit(): Promise<void> {
  const saved = await form.submit();
  if (saved !== undefined) {
    emit('saved', saved);
  }
}
</script>

<template>
  <UiDialog :open="open" :title="language === undefined ? t('web.languages.add') : t('web.languages.edit', [language.name])"
    :close-label="t('web.dialog.close')" @close="close">
    <form class="language-form" novalidate @submit.prevent="submit">
      <UiTextField v-if="language === undefined" v-bind="form.bind('code')" :label="t('web.languages.code')"
        :hint="t('web.languages.codeHint')" :maxlength="CODE_MAX_LENGTH" autocapitalize="none" :spellcheck="false" />
      <UiTextField v-bind="form.bind('name')" :label="t('web.languages.name')" :maxlength="NAME_MAX_LENGTH" />
      <UiCheckbox v-bind="form.bind<boolean>('active')" :label="t('web.languages.active')"
        :disabled="activeLock !== undefined" :hint="activeLock === undefined ? undefined : t(activeLock)" />
      <UiCheckbox v-if="language !== undefined" v-bind="form.bind<boolean>('defaultLanguage')"
        :label="t('web.languages.defaultLanguage')" :disabled="defaultLock !== undefined"
        :hint="defaultLock === undefined ? undefined : t(defaultLock)" />
      <FormStatus :form="form" />
      <FormActions :form="form" @cancel="close" />
    </form>
  </UiDialog>
</template>

<style scoped>
.language-form {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-3);
}
</style>
