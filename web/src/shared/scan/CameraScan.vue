<script setup lang="ts">
import { nextTick, ref } from 'vue';
import { useText } from '@/shared/i18n';
import { UiButton, UiLiveRegion, useAnnouncer } from '@/shared/ui';
import { isCameraOffered } from './camera';
import CameraScanDialog from './CameraScanDialog.vue';
import type { CodeCheck } from './useCameraScan';

/**
 * W04.4, W05.1, W27.1, FM-QR-2: the button that reads a barcode or the QR code of a label with the camera of the device.
 * `read` gets the code once the dialog has closed and the focus is back on the button: hand it to what takes a scan of a
 * hand scanner at that place, never treat it another way. `check` says which codes count there. Without https or
 * localhost browsers offer no camera: then there is no button. `blocked` as for `UiButton`: another action runs that can
 * start while this button has the focus; it keeps the focus then and opens no camera.
 */
defineProps<{ check: CodeCheck; disabled?: boolean; blocked?: boolean }>();
const emit = defineEmits<{ read: [code: string] }>();
const { t } = useText();
const announcer = useAnnouncer();
const isOffered = isCameraOffered();
const isOpen = ref(false);

async function codeRead(code: string): Promise<void> {
  isOpen.value = false;
  announcer.announce(t('web.scan.read', [code]));
  await nextTick();
  emit('read', code);
}
</script>

<template>
  <div v-if="isOffered" class="camera-scan">
    <UiButton variant="secondary" icon="camera" :label="t('web.scan.open')" :disabled="disabled" :blocked="blocked"
      aria-haspopup="dialog" @click="isOpen = true" />
    <UiLiveRegion :announcer="announcer" />
    <CameraScanDialog v-if="isOpen" :check="check" @read="codeRead" @close="isOpen = false" />
  </div>
</template>

<style scoped>
.camera-scan {
  position: relative; /* the live region stays here and widens no page */
}
</style>
