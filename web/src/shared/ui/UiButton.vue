<script setup lang="ts">
import { usePassedAttributes } from './passedAttributes';
import { computed } from 'vue';
import Button from 'openvue/button';
import type { IconName } from './icons';
import UiIcon from './UiIcon.vue';
import UiTooltip from './UiTooltip.vue';

/**
 * `primary`: the main action of a form; `secondary`: a side action; `quiet`: without frame (toolbars, links);
 * `danger`: an action that destroys something (the confirm button of a delete question).
 */
export type ButtonVariant = 'primary' | 'secondary' | 'quiet' | 'danger';

/**
 * A button (D10). Without `label` it shows only its icon and needs an `aria-label`; other attributes (`aria-*`) go to
 * the button element.
 * `busy`: the action it started is running. It takes no press then but stays in the Tab order and keeps the focus
 * (Q-UX-1): a disabled element loses it to the page, where neither Escape nor Tab reach the dialog any more. So it is
 * `aria-disabled`, also where `disabled` applies as well.
 * `blocked`: like that, but for the action of another button that runs (saving in another way): without the sign of
 * being busy. For a button that may have the focus when the other action starts, as a shortcut starts it from anywhere.
 * `tooltip`: what a button that shows only its icon does (W00.9), shown under the mouse and with the keyboard's focus
 * (`UiTooltip`); it does not replace the `aria-label`.
 */
const props = withDefaults(defineProps<{
  label?: string;
  icon?: IconName;
  variant?: ButtonVariant;
  type?: 'button' | 'submit';
  busy?: boolean;
  blocked?: boolean;
  disabled?: boolean;
  fullWidth?: boolean;
  tooltip?: string;
}>(), {
  label: undefined, icon: undefined, variant: 'primary', type: 'button', busy: false, blocked: false, disabled: false,
  fullWidth: false, tooltip: undefined,
});
const emit = defineEmits<{ click: [event: MouseEvent] }>();
const SEVERITIES: Record<ButtonVariant, string | undefined> = {
  primary: undefined, secondary: 'secondary', quiet: undefined, danger: 'danger',
};
const severity = computed(() => SEVERITIES[props.variant]);
const takesNoPress = computed(() => props.busy || props.blocked);
defineOptions({ inheritAttrs: false });
const passed = usePassedAttributes();

/** Enter in a field presses the submit button of its form: while it takes no press that submits nothing either. */
function press(event: MouseEvent): void {
  if (takesNoPress.value) {
    event.preventDefault();
  } else {
    emit('click', event);
  }
}
</script>

<template>
  <Button v-bind="passed"
    class="ui-button"
    :type="props.type"
    :label="props.label"
    :loading="props.busy"
    :disabled="props.disabled && !takesNoPress"
    :aria-disabled="takesNoPress || undefined"
    :aria-busy="props.busy || undefined"
    :fluid="props.fullWidth"
    :severity="severity"
    :text="props.variant === 'quiet'"
    @click="press"
  >
    <template v-if="props.icon !== undefined && !props.busy" #icon>
      <UiIcon :name="props.icon" />
      <UiTooltip v-if="props.tooltip !== undefined" :text="props.tooltip" />
    </template>
  </Button>
</template>

<style scoped>
/* The kit spares only disabled buttons its colours for hovering and pressing: here they are those of the button at rest. */
.ui-button[aria-disabled='true'] {
  --p-button-primary-hover-background: var(--p-button-primary-background);
  --p-button-primary-hover-border-color: var(--p-button-primary-border-color);
  --p-button-primary-hover-color: var(--p-button-primary-color);
  --p-button-primary-active-background: var(--p-button-primary-background);
  --p-button-primary-active-border-color: var(--p-button-primary-border-color);
  --p-button-primary-active-color: var(--p-button-primary-color);
  --p-button-secondary-hover-background: var(--p-button-secondary-background);
  --p-button-secondary-hover-border-color: var(--p-button-secondary-border-color);
  --p-button-secondary-hover-color: var(--p-button-secondary-color);
  --p-button-secondary-active-background: var(--p-button-secondary-background);
  --p-button-secondary-active-border-color: var(--p-button-secondary-border-color);
  --p-button-secondary-active-color: var(--p-button-secondary-color);
  --p-button-danger-hover-background: var(--p-button-danger-background);
  --p-button-danger-hover-border-color: var(--p-button-danger-border-color);
  --p-button-danger-hover-color: var(--p-button-danger-color);
  --p-button-danger-active-background: var(--p-button-danger-background);
  --p-button-danger-active-border-color: var(--p-button-danger-border-color);
  --p-button-danger-active-color: var(--p-button-danger-color);
  --p-button-text-primary-hover-background: transparent;
  --p-button-text-primary-active-background: transparent;

  cursor: default;
  opacity: 0.6;
}
</style>
