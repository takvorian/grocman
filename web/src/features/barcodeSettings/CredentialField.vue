<script setup lang="ts">
import { computed, nextTick } from 'vue';
import { useText } from '@/shared/i18n';
import { FieldErrors, UiButton, UiTextField, type FieldMessage } from '@/shared/ui';
import { KEEP, REMOVE, replaceWith, type CredentialInput, type CredentialState } from './credentials';

/**
 * W23.4, Q-SEC-9: a credential of a barcode service (the key, the value of a header). A stored one is never shown,
 * only "stored" with "change", which opens an input, and with `removable` "remove"; both take effect when the form is
 * saved. Without a stored value the input is there at once. The element with the id of the field is always the one the
 * user goes on with (the input, "change" or "keep"), so the form finds it when the server asks for the value again.
 */
const props = withDefaults(defineProps<{
  id: string;
  label: string;
  state: CredentialState;
  errors?: readonly FieldMessage[];
  hint?: string;
  removable?: boolean;
}>(), { errors: () => [], hint: undefined, removable: false });
const emit = defineEmits<{ blur: [] }>();
const value = defineModel<CredentialInput>({ required: true });
const { t } = useText();

/** The code of the server for a credential that would go to another server than the one it was entered for. */
const REENTER = 'SECRET_REENTER';

const labelId = computed(() => `${props.id}-label`);
const statusId = computed(() => `${props.id}-status`);
const errorsId = computed(() => `${props.id}-errors`);
const removing = computed(() => value.value.change === 'REMOVE');
const typing = computed(() => value.value.change === 'REPLACE' || (props.state === 'none' && !removing.value));
/** Nothing is stored: a plain input, without anything to say about a stored value. */
const plain = computed(() => typing.value && props.state === 'none');
const inputHint = computed(() => {
  const about = t('web.barcodeSettings.credential.hint');
  return plain.value && props.hint !== undefined ? `${props.hint} ${about}` : about;
});
const status = computed(() => {
  if (removing.value) {
    return t('web.barcodeSettings.credential.removed');
  }
  if (typing.value) {
    return t('web.barcodeSettings.credential.replaced');
  }
  return props.state === 'stored' ? t('web.barcodeSettings.credential.stored')
    : t('web.barcodeSettings.credential.unreadable');
});
/** A key that is reported as not stored can still be there (it no longer decrypts): the server asks for it again. */
const canRemove = computed(() => props.removable && !removing.value
  && (props.state !== 'none' || props.errors.some(({ code }) => code === REENTER)));
const canKeep = computed(() => removing.value || (typing.value && props.state !== 'none'));

const text = computed({
  get: () => value.value.text,
  set: (typed: string) => {
    value.value = typed === '' && props.state === 'none' ? KEEP : replaceWith(typed);
  },
});

async function choose(next: CredentialInput): Promise<void> {
  value.value = next;
  await nextTick();
  document.getElementById(props.id)?.focus();
}
</script>

<template>
  <div class="credential" :role="plain ? undefined : 'group'" :aria-labelledby="plain ? undefined : labelId">
    <span v-if="!plain" :id="labelId" class="credential__label">{{ label }}</span>
    <span v-if="!plain" :id="statusId" class="credential__status"
      :class="{ 'credential__status--problem': state === 'unreadable' }">
      {{ status }}
    </span>
    <UiTextField v-if="typing" :id="id" v-model="text" type="password" autocomplete="new-password" :spellcheck="false"
      autocapitalize="off" :label="plain ? label : t('web.barcodeSettings.credential.newValue', [label])"
      :errors="errors" :hint="inputHint" @blur="emit('blur')" />
    <small v-if="hint !== undefined && !plain" class="credential__hint">{{ hint }}</small>
    <div v-if="!typing || canKeep || canRemove" class="credential__actions">
      <UiButton v-if="!typing && !removing" :id="id" variant="secondary" icon="edit"
        :aria-describedby="errors.length > 0 ? `${statusId} ${errorsId}` : statusId"
        :label="t('web.barcodeSettings.credential.change')" @click="choose(replaceWith(''))" />
      <UiButton v-if="canKeep" :id="removing ? id : undefined" variant="secondary" icon="undo"
        :aria-describedby="removing ? statusId : undefined"
        :label="t('web.barcodeSettings.credential.keep')" @click="choose(KEEP)" />
      <UiButton v-if="canRemove" variant="secondary" icon="delete" :aria-describedby="plain ? undefined : statusId"
        :label="t('web.barcodeSettings.credential.remove')" @click="choose(REMOVE)" />
    </div>
    <FieldErrors v-if="!typing" :id="errorsId" :errors="errors" />
  </div>
</template>

<style scoped>
.credential {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-1);
  min-width: 0;
}

.credential__label {
  color: var(--app-text-muted);
  font-size: 0.875rem;
}

.credential__status {
  font-weight: 600;
}

.credential__status--problem {
  color: var(--app-error);
}

.credential__hint {
  color: var(--app-text-muted);
  font-size: 0.8125rem;
}

.credential__actions {
  display: flex;
  flex-wrap: wrap;
  gap: var(--app-space-2);
}
</style>
