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

  function fail(target: string): void {
    failedTarget.value = target;
  }

  /** Tries the requested page again; the router's guard starts over. */
  async function retry(router: Router): Promise<void> {
    const target = failedTarget.value ?? '/';
    failedTarget.value = null;
    await router.replace(target);
  }

  return { failed, fail, retry };
});
