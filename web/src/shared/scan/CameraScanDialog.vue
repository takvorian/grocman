<script setup lang="ts">
import { computed, nextTick, useTemplateRef, watch } from 'vue';
import { isFocusLost } from '@/shared/composables/focusReturn';
import { contentOf, putBack, type InputContent } from '@/shared/composables/scannerInput';
import { useStoredMessages } from '@/shared/form';
import { textKey, useText, type TextKey } from '@/shared/i18n';
import { isTopModal, UiButton, UiDialog, UiMessage, UiSelectField } from '@/shared/ui';
import type { CameraProblem } from './camera';
import { CODE_MAX_LENGTH } from './codeText';
import { placeAround, usePlaceScanner } from './scanPlace';
import { useCameraScan, type CodeCheck } from './useCameraScan';

/**
 * W04.4, W05.1, W27.1: the picture of the camera; the first code that counts at the place (`check`) goes to it. A hand
 * scanner used meanwhile does the same as the camera: whoever opened the dialog wants to give a code, and it goes where that of the
 * camera would. So the dialog is a place that takes scans, by the rules of every other one (`usePlaceScanner`). Opened by `CameraScan`.
 */
const props = defineProps<{ check: CodeCheck }>();
const emit = defineEmits<{ read: [code: string]; close: [] }>();
const { t } = useText();
const messages = useStoredMessages();
const content = useTemplateRef<HTMLElement>('content');
const video = useTemplateRef<HTMLVideoElement>('video');

const PROBLEM_TEXTS: Record<CameraProblem, TextKey> = {
  INSECURE: textKey('web.scan.problem.insecure'),
  UNSUPPORTED: textKey('web.scan.problem.unsupported'),
  DENIED: textKey('web.scan.problem.denied'),
  BLOCKED: textKey('web.scan.problem.blocked'),
  NO_CAMERA: textKey('web.scan.problem.noCamera'),
  IN_USE: textKey('web.scan.problem.inUse'),
  ENDED: textKey('web.scan.problem.ended'),
  FAILED: textKey('web.scan.problem.failed'),
  NO_DECODER: textKey('web.scan.problem.noDecoder'),
};
/** Nothing changes these while the page is open. */
const LASTING: readonly CameraProblem[] = ['INSECURE', 'UNSUPPORTED'];

const scan = useCameraScan({
  video, check: (code) => props.check(code), isCovered: () => !isTopModal(content.value), read: (code) => emit('read', code),
});
const { isLive, problem, refused, cameras, camera } = scan;
const canRetry = computed(() => problem.value !== undefined && !LASTING.includes(problem.value));
const choices = computed(() => cameras.value.map(({ id, name }, index) => ({
  value: id, label: name || t('web.scan.unnamedCamera', [String(index + 1)]) })));

/** A code of another kind can be a long address. */
const shortened = (code: string): string => (code.length > CODE_MAX_LENGTH ? `${code.slice(0, CODE_MAX_LENGTH)}…` : code);

/** "Try again" goes with its problem. */
watch(problem, async () => {
  await nextTick();
  if (isFocusLost() && isTopModal(content.value)) {
    content.value?.focus();
  }
});

usePlaceScanner<InputContent | undefined>({
  place: () => placeAround(content.value),
  isBlocked: () => false,
  before: contentOf,
  scanned(code, before) {
    if (before !== undefined) {
      putBack(before);
    }
    scan.take(code);
  },
});
</script>

<template>
  <UiDialog open :title="t('web.scan.title')" :close-label="t('web.dialog.close')" @close="emit('close')">
    <div ref="content" class="camera-scan-dialog" data-focus-home tabindex="-1">
      <div v-show="problem === undefined" class="camera-scan-dialog__picture">
        <video ref="video" muted playsinline :aria-label="t('web.scan.picture')"></video>
      </div>
      <p v-if="problem === undefined" class="camera-scan-dialog__state" role="status">
        {{ isLive ? t('web.scan.hint') : t('web.scan.starting') }}
      </p>
      <UiMessage v-else>{{ t(PROBLEM_TEXTS[problem]) }}</UiMessage>
      <UiMessage v-if="refused !== undefined" tone="info" politeness="polite">
        <span :key="refused.count" class="camera-scan-dialog__refused">
          {{ t('web.scan.refused', [shortened(refused.code), messages.text(refused.reason)]) }}
        </span>
      </UiMessage>
      <UiSelectField v-if="choices.length > 1" id="scan-camera" :model-value="camera" :label="t('web.scan.camera')"
        :options="choices" @update:model-value="scan.restart($event)" />
    </div>
    <template #footer>
      <UiButton v-if="canRetry" :label="t('web.scan.again')" @click="scan.restart()" />
      <UiButton variant="secondary" :label="t('web.form.cancel')" @click="emit('close')" />
    </template>
  </UiDialog>
</template>

<style scoped>
.camera-scan-dialog {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-3);
  outline: none;
}

/* as high before the picture is there, so that nothing jumps; the buttons stay in view on a phone held sideways */
.camera-scan-dialog__picture {
  display: grid;
  height: min(24rem, 45vh);
  background: var(--app-background);
  border-radius: var(--app-radius);
  overflow: hidden;
}

.camera-scan-dialog__picture > video {
  width: 100%;
  height: 100%;
  min-height: 0;
  object-fit: contain;
}

.camera-scan-dialog__state {
  margin: 0;
}

.camera-scan-dialog__refused {
  overflow-wrap: anywhere;
}
</style>
