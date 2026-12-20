<script setup lang="ts">
import { computed, onBeforeUnmount, ref } from 'vue';
import { api, call } from '@/api';
import { useFormat } from '@/shared/format';
import { useText } from '@/shared/i18n';
import { UiButton, UiQrCode } from '@/shared/ui';
import { pairingContent, pairingDeadline, serverBaseUrl } from './pairing';

/**
 * W23.5, A01.1, D5: the QR code with which the Android app signs in without typing address and password. A one-time
 * code (`POST /auth/pairing`, valid five minutes, a new one invalidates the earlier) is shown as QR code with its
 * remaining validity; when it runs out it disappears and a new one can be created. The code lives only in this
 * component: never stored, logged or put into the address. It is not shown as text: the app reads it only by scanning
 * (A01.1 offers no manual entry of the code). The countdown runs on this browser's clock from the moment the answer
 * arrived, so a clock that differs from the server's neither hides the code at once nor keeps it too long.
 */
const TICK_MS = 1000;
const MS_PER_SECOND = 1000;

const { t } = useText();
const format = useFormat();
const pairing = ref<{ content: string; expiresAt: number }>();
const now = ref(Date.now());
const busy = ref(false);
let timer: ReturnType<typeof setInterval> | undefined;

const remainingSeconds = computed(() => (pairing.value === undefined ? 0
  : Math.max(0, (pairing.value.expiresAt - now.value) / MS_PER_SECOND)));

function stop(): void {
  if (timer !== undefined) {
    clearInterval(timer);
    timer = undefined;
  }
}

function forget(): void {
  stop();
  pairing.value = undefined;
}

function tick(): void {
  now.value = Date.now();
  if (pairing.value !== undefined && now.value >= pairing.value.expiresAt) {
    forget();
  }
}

async function create(): Promise<void> {
  if (busy.value) {
    return;
  }
  busy.value = true;
  try {
    const answer = await call(api.createPairingCode());
    stop();
    now.value = Date.now();
    pairing.value = { content: pairingContent(answer.code, serverBaseUrl()),
      expiresAt: pairingDeadline(answer.expiresAt, now.value) };
    timer = setInterval(tick, TICK_MS);
  } finally {
    busy.value = false;
  }
}

onBeforeUnmount(forget);
</script>

<template>
  <section class="app-pairing" aria-labelledby="app-pairing-title">
    <h2 id="app-pairing-title" class="app-pairing__title">{{ t('web.profile.pairing') }}</h2>
    <p class="app-pairing__intro">{{ t('web.profile.pairingIntro') }}</p>
    <div v-if="pairing !== undefined" class="app-pairing__code">
      <UiQrCode :content="pairing.content" :label="t('web.profile.pairingImage')" />
      <p class="app-pairing__validity">{{ t('web.profile.pairingValidity', [format.relativeDuration(remainingSeconds)]) }}</p>
    </div>
    <p v-else class="app-pairing__none">{{ t('web.profile.pairingNone') }}</p>
    <div>
      <UiButton :label="pairing === undefined ? t('web.profile.pairingCreate') : t('web.profile.pairingRenew')"
        :busy="busy" variant="secondary" @click="create" />
    </div>
  </section>
</template>

<style scoped>
.app-pairing {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-3);
}

.app-pairing__title {
  margin: 0;
  font-size: 1.125rem;
}

.app-pairing__intro,
.app-pairing__validity,
.app-pairing__none {
  margin: 0;
}

.app-pairing__intro,
.app-pairing__none {
  color: var(--app-text-muted);
}

.app-pairing__code {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: var(--app-space-2);
}
</style>
