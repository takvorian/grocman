<script setup lang="ts">
import { usePassedAttributes } from './passedAttributes';
import { computed } from 'vue';
import Button from 'openvue/button';
import type { IconName } from './icons';
import UiIcon from './UiIcon.vue';

/**
 * `primary`: the main action of a form; `secondary`: a side action; `quiet`: without frame (toolbars, links);
 * `danger`: an action that destroys something (the confirm button of a delete question).
 */
export type ButtonVariant = 'primary' | 'secondary' | 'quiet' | 'danger';

/**
 * A button (D10). Without `label` it shows only its icon and needs an `aria-label`; other attributes (`aria-*`) go to
 * the button element.
 */
const props = withDefaults(defineProps<{
  label?: string;
  icon?: IconName;
  variant?: ButtonVariant;
  type?: 'button' | 'submit';
  busy?: boolean;
  disabled?: boolean;
  fullWidth?: boolean;
}>(), {
  label: undefined, icon: undefined, variant: 'primary', type: 'button', busy: false, disabled: false, fullWidth: false,
});
const emit = defineEmits<{ click: [event: MouseEvent] }>();
const SEVERITIES: Record<ButtonVariant, string | undefined> = {
  primary: undefined, secondary: 'secondary', quiet: undefined, danger: 'danger',
};
const severity = computed(() => SEVERITIES[props.variant]);
defineOptions({ inheritAttrs: false });
const passed = usePassedAttributes();
</script>

<template>
  <Button v-bind="passed"
    class="ui-button"
    :type="props.type"
    :label="props.label"
    :loading="props.busy"
    :disabled="props.disabled || props.busy"
    :fluid="props.fullWidth"
    :severity="severity"
    :text="props.variant === 'quiet'"
    @click="emit('click', $event)"
  >
    <template v-if="props.icon !== undefined && !props.busy" #icon>
      <UiIcon :name="props.icon" />
    </template>
  </Button>
</template>
