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
 * `busy`: the action it started is running. It takes no press then but stays in the Tab order and keeps the focus
 * (Q-UX-1): a disabled element loses it to the page, where neither Escape nor Tab reach the dialog any more. So it is
 * `aria-disabled`, also where `disabled` applies as well.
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

/** Enter in a field presses the submit button of its form: while it is busy that submits nothing either. */
function press(event: MouseEvent): void {
  if (props.busy) {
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
    :disabled="props.disabled && !props.busy"
    :aria-disabled="props.busy || undefined"
    :fluid="props.fullWidth"
    :severity="severity"
    :text="props.variant === 'quiet'"
    @click="press"
  >
    <template v-if="props.icon !== undefined && !props.busy" #icon>
      <UiIcon :name="props.icon" />
    </template>
  </Button>
</template>

<style scoped>
.ui-button[aria-disabled='true'] {
  cursor: default;
  opacity: 0.6;
}
</style>
