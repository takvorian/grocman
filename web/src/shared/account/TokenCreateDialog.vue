<script setup lang="ts">
import { nextTick, ref, useId } from 'vue';
import { confirm } from '@/shared/composables/confirmation';
import { calendarDate, FormActions, FormStatus, maxLength, required, useForm, type Validator } from '@/shared/form';
import { installationTimeZone } from '@/shared/format';
import { textKey, useText } from '@/shared/i18n';
import { UiButton, UiDialog, UiDateField, UiMessage, UiTextField } from '@/shared/ui';
import { earliestExpiry, endOfDay, type TokenSource } from './tokens';

/**
 * W24.2, Q-SEC-3: creates an access token (label, optional expiry date) and then shows it once. The token lives only
 * in this component while the dialog is open – never in a store, a list, the address or a log – and is gone when the
 * dialog closes; the server keeps only its hash, so it can never be shown again. Closing it by Escape or × before the
 * token was copied asks first; "done" and a close after copying do not.
 */
const props = defineProps<{ open: boolean; source: TokenSource }>();
const emit = defineEmits<{ close: []; created: [] }>();
const { t } = useText();
const id = useId();

/** AccessToken.NAME_MAX_LENGTH of the server. */
const NAME_MAX_LENGTH = 100;

/** The token just created: shown until the dialog closes. */
const issued = ref<{ name: string; token: string }>();
const copyState = ref<'idle' | 'copied' | 'failed'>('idle');

const notInPast: Validator = (value) => (typeof value === 'string' && value !== ''
  && value < earliestExpiry(installationTimeZone.value)
  ? { code: 'NOT_IN_FUTURE', key: textKey('web.users.tokens.expiryInPast') } : undefined);

const EMPTY = { name: '', expiresAt: '' };

const form = useForm({
  id: `${id}-token`,
  initial: EMPTY,
  rules: { name: [required(), maxLength(NAME_MAX_LENGTH)], expiresAt: [calendarDate(), notInPast] },
  save: (values) => props.source.create({
    name: values.name.trim(),
    ...(values.expiresAt === '' ? {} : { expiresAt: endOfDay(installationTimeZone.value, values.expiresAt) }),
  }),
});

async function submit(): Promise<void> {
  const result = await form.submit();
  if (result !== undefined) {
    form.load(EMPTY);
    copyState.value = 'idle';
    issued.value = { name: result.accessToken.name, token: result.token };
    emit('created');
    await nextTick();
    tokenField()?.focus(); // the form with the focused button is gone: the focus stays in the dialog, at the token
  }
}

function tokenField(): HTMLInputElement | undefined {
  const field = document.getElementById(`${id}-issued`);
  return field instanceof HTMLInputElement ? field : undefined;
}

function forgetToken(): void {
  issued.value = undefined;
  copyState.value = 'idle';
}

function finish(): void {
  forgetToken();
  emit('close');
}

/** Escape, × or "cancel": a token not copied yet is lost for good, so that is asked first. */
async function close(): Promise<void> {
  if (issued.value !== undefined) {
    if (copyState.value === 'copied' || await confirm({
      title: textKey('web.users.tokens.closeTitle'), message: textKey('web.users.tokens.closeMessage'),
      confirm: textKey('web.users.tokens.closeConfirm'), cancel: textKey('web.users.tokens.closeCancel'),
      destructive: true,
    })) {
      finish();
    }
    return;
  }
  if (await form.confirmDiscard()) {
    emit('close');
  }
}

/** Copies the token; where the browser offers no clipboard (plain http), the field is selected for copying by hand. */
async function copy(): Promise<void> {
  const token = issued.value?.token;
  if (token === undefined) {
    return;
  }
  try {
    await navigator.clipboard.writeText(token);
    copyState.value = 'copied';
  } catch {
    copyState.value = 'failed';
    const field = tokenField();
    field?.focus();
    field?.select();
  }
}
</script>

<template>
  <UiDialog :open="open" :title="issued === undefined ? t('web.users.tokens.createTitle') : t('web.users.tokens.issuedTitle')"
    :close-label="t('web.dialog.close')" @close="close">
    <form v-if="issued === undefined" novalidate class="token-dialog" @submit.prevent="submit">
      <UiTextField v-bind="form.bind('name')" :label="t('web.users.tokens.name')" :maxlength="NAME_MAX_LENGTH"
        autocomplete="off" />
      <UiDateField v-bind="form.bind('expiresAt')" :label="t('web.users.tokens.expiresAt')"
        :hint="t('web.users.tokens.expiryHint')" />
      <FormStatus :form="form" />
      <FormActions :form="form" :save-label="t('web.users.tokens.create')" @cancel="close" />
    </form>
    <div v-else class="token-dialog">
      <UiMessage tone="info">{{ t('web.users.tokens.issuedWarning') }}</UiMessage>
      <UiTextField :id="`${id}-issued`" :model-value="issued.token" :label="t('web.users.tokens.issuedToken', [issued.name])"
        readonly autocomplete="off" :spellcheck="false" autocapitalize="off" class="token-dialog__token" />
      <p class="token-dialog__copy-state" role="status">
        <template v-if="copyState === 'copied'">{{ t('web.users.tokens.copied') }}</template>
        <template v-else-if="copyState === 'failed'">{{ t('web.users.tokens.copyFailed') }}</template>
      </p>
      <div class="token-dialog__actions">
        <UiButton variant="secondary" :label="t('web.users.tokens.copy')" @click="copy" />
        <UiButton :label="t('web.users.tokens.done')" @click="finish" />
      </div>
    </div>
  </UiDialog>
</template>

<style scoped>
.token-dialog {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-4);
}

.token-dialog__token {
  font-family: ui-monospace, SFMono-Regular, Consolas, monospace;
}

.token-dialog__copy-state {
  margin: 0;
}

.token-dialog__actions {
  display: flex;
  flex-wrap: wrap;
  justify-content: flex-end;
  gap: var(--app-space-2);
}
</style>
