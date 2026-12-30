<script setup lang="ts">
import { computed, onScopeDispose, ref, shallowRef, useId, watch } from 'vue';
import { api, call, requestTimeout, type GrocyConnectionResponse } from '@/api';
import { useFormat } from '@/shared/format';
import { textKey, useText, type TextKey } from '@/shared/i18n';
import { UiButton, UiMessage } from '@/shared/ui';
import { CONNECTION_TEXTS } from './connectionTexts';

/**
 * W26.2 "check connection": with the settings as saved (as the test mail, D69); unsaved changes are not checked, and the
 * page says so beside the button. A result belongs to the settings it was made with: it goes when others are saved.
 */
const props = defineProps<{
  /** The connection on the page differs from the saved one. */
  unsaved: boolean;
  /** Changes whenever the connection is saved. */
  savedState: string;
}>();
const emit = defineEmits<{
  /** What is known about the saved connection now: `undefined` as long as it was not checked. */
  checked: [isConnected: boolean | undefined];
}>();
const { t } = useText();
const format = useFormat();

/** The server answers after about 20 s at the latest. */
const TIMEOUT_MS = 40_000;
const noteId = useId();
const isRunning = ref(false);
const result = shallowRef<GrocyConnectionResponse>();
const isOutdated = ref(false);
const left = new AbortController();
onScopeDispose(() => left.abort());

function forget(): void {
  result.value = undefined;
  isOutdated.value = false;
  emit('checked', undefined);
}
watch(() => props.savedState, forget);

async function check(): Promise<void> {
  const asked = props.savedState;
  isRunning.value = true;
  forget();
  try {
    const answer = await call(api.checkGrocyConnection({ headers: requestTimeout(TIMEOUT_MS), signal: left.signal }));
    if (asked === props.savedState) {
      result.value = answer;
      emit('checked', answer.status === 'OK');
    } else {
      isOutdated.value = true;
    }
  } finally {
    isRunning.value = false;
  }
}

/** What Grocy said about itself, as far as it did. */
const facts = computed(() => {
  const { version, releaseDate, timeZone, httpStatus } = result.value ?? {};
  const all: { label: TextKey; value: string | undefined }[] = [
    { label: textKey('web.import.connection.version'), value: version },
    { label: textKey('web.import.connection.releaseDate'), value: releaseDate && format.date(releaseDate) },
    { label: textKey('web.import.connection.timeZone'), value: timeZone },
    { label: textKey('web.import.connection.httpStatus'), value: httpStatus?.toString() },
  ];
  return all.filter(({ value }) => value !== undefined);
});
</script>

<template>
  <div class="connection-check">
    <p :id="noteId" class="connection-check__note">
      {{ unsaved ? t('web.import.connection.unsaved') : t('web.import.connection.note') }}
    </p>
    <UiButton variant="secondary" :label="t('web.import.connection.check')" :busy="isRunning"
      :aria-describedby="noteId" @click="check" />
    <p v-if="isRunning" class="connection-check__note" role="status">{{ t('web.import.connection.running') }}</p>
    <UiMessage v-if="isOutdated" tone="info" politeness="polite">{{ t('web.import.connection.outdated') }}</UiMessage>
    <template v-if="result !== undefined">
      <UiMessage :tone="result.status === 'OK' ? 'info' : 'error'"
        :politeness="result.status === 'OK' ? 'polite' : 'assertive'">
        {{ t(CONNECTION_TEXTS[result.status]) }}
      </UiMessage>
      <UiMessage v-if="result.newerThanTested" tone="info" politeness="polite">
        {{ t('web.import.connection.newer') }}
      </UiMessage>
      <dl v-if="facts.length > 0" class="connection-check__facts">
        <template v-for="fact in facts" :key="fact.label">
          <dt>{{ t(fact.label) }}</dt>
          <dd>{{ fact.value }}</dd>
        </template>
      </dl>
    </template>
  </div>
</template>

<style scoped>
.connection-check {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: var(--app-space-2);
}

.connection-check__note {
  margin: 0;
}

.connection-check__facts {
  display: grid;
  grid-template-columns: max-content minmax(0, 1fr);
  gap: var(--app-space-1) var(--app-space-4);
  margin: 0;
}

.connection-check__facts dt {
  color: var(--app-text-muted);
}

.connection-check__facts dd {
  margin: 0;
  overflow-wrap: anywhere;
}
</style>
