import { computed, useAttrs, type ComputedRef } from 'vue';

/**
 * The attributes a wrapper passes on besides its own props (N9): styling, ids, accessibility (including `lang`, the
 * language of a value that is not in the UI's language, and `dir`, its direction) and test hooks.
 */
const PASSED_ATTRIBUTE = /^(class|id|lang|dir|aria-.+|data-.+)$/;

/**
 * The passed-on attributes of a wrapper of the UI kit (D10, N9). Every wrapper sets `inheritAttrs: false` and binds
 * these to its main element, so nothing it does not declare reaches the library component.
 */
export function usePassedAttributes(): ComputedRef<Record<string, unknown>> {
  const attributes = useAttrs();
  return computed(() => {
    void attributes.class; // reading one is what follows later changes: without any at first, nothing else would be read
    return Object.fromEntries(Object.entries(attributes).filter(([name]) => PASSED_ATTRIBUTE.test(name)));
  });
}
