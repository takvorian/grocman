import { defineStore } from 'pinia';
import { computed, ref } from 'vue';
import type { Router } from 'vue-router';

/**
 * F1: the application could not start because the server cannot be reached (or answered something else than the user
 * or 401). The page then shows that with a retry instead of the sign-in page; the requested page is kept.
 */
export const useStartupStore = defineStore('startup', () => {
  const failedTarget = ref<string | null>(null);
  const failed = computed(() => failedTarget.value !== null);

  let failures = 0;
  function fail(target: string): void {
    failures += 1;
    failedTarget.value = target;
  }

  /**
   * Tries the requested page again; the router's guard starts over. The failure stays shown until the page is there, or
   * the button pressed would go with it and leave an empty page without the focus (Q-UX-1).
   */
  async function retry(router: Router): Promise<void> {
    const target = failedTarget.value ?? '/';
    const before = failures;
    await router.replace(target);
    if (failures === before) {
      failedTarget.value = null;
    }
  }

  return { failed, fail, retry };
});
