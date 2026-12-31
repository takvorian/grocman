<script setup lang="ts">
import { usePassedAttributes } from './passedAttributes';
import { onBeforeUnmount, onMounted, ref } from 'vue';
import { LAYER } from './layers';
import { useModal } from './modal';

/**
 * A panel sliding in from the left over the page (D10, Q-UX-1: the navigation below 1,024 px), a modal dialog:
 * focus moves into it and stays there, the page behind is inert, Escape and the mask close it, and on closing the
 * focus returns to the element that opened it. N3: it closes itself when `closeWhen` (a media query, e.g. the desktop
 * layout) starts to match, and the focus goes to the element `fallbackFocusId` when the opener cannot take it.
 */
const props = defineProps<{ id: string; open: boolean; label: string; closeWhen: string; fallbackFocusId: string }>();
const emit = defineEmits<{ close: [] }>();
const root = ref<HTMLElement | null>(null);
const panel = ref<HTMLElement | null>(null);

const onKeydown = useModal({
  open: () => props.open,
  root,
  panel,
  isFrame: true,
  fallbackFocusId: () => props.fallbackFocusId,
  close: () => emit('close'),
});

let closeQuery: MediaQueryList | null = null;
function closeWhenMatching(event: MediaQueryListEvent): void {
  if (event.matches && props.open) {
    emit('close');
  }
}
onMounted(() => {
  closeQuery = window.matchMedia(props.closeWhen);
  closeQuery.addEventListener('change', closeWhenMatching);
});

onBeforeUnmount(() => {
  closeQuery?.removeEventListener('change', closeWhenMatching);
});
defineOptions({ inheritAttrs: false });
const passed = usePassedAttributes();
</script>

<template>
  <Teleport to="body">
    <div v-if="open" ref="root" class="ui-drawer" :style="{ zIndex: LAYER.drawer }">
      <div class="ui-drawer__mask" @click="emit('close')"></div>
      <div
        :id="id"
        ref="panel"
        v-bind="passed"
        class="ui-drawer__panel"
        role="dialog"
        aria-modal="true"
        :aria-label="label"
        tabindex="-1"
        @keydown="onKeydown"
      >
        <slot />
      </div>
    </div>
  </Teleport>
</template>

<style>
.ui-drawer {
  position: fixed;
  inset: 0;
}

.ui-drawer__mask {
  position: absolute;
  inset: 0;
  background: rgb(0 0 0 / 45%);
}

.ui-drawer__panel {
  position: absolute;
  /* the panel keeps clear of the notices, which lie above the mask (LAYER) */
  inset: 0 auto var(--app-notice-area-height, 0px) 0;
  width: min(var(--app-nav-width), 85vw);
  overflow-y: auto;
  background: var(--app-nav-background);
  color: var(--app-nav-text);
  outline: none;
}
</style>
