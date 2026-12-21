import type { RouteLocationRaw, Router } from 'vue-router';

/**
 * M1-W0 (4), W00.7: the page's own way on after a successful save (back to the list). Leaving waits for a running
 * save, so a link the user clicked meanwhile (or Back, or signing out) is still under way when the save answers: the
 * user's own navigation wins, and nothing happens here. Call it right after `form.submit()` (and whatever the page
 * does after saving): `if (await form.submit() !== undefined) await navigateAfterSave(form, router, { name: 'x' })`.
 */
export async function navigateAfterSave(form: { leaveRequested(): boolean }, router: Router, to: RouteLocationRaw):
  Promise<void> {
  if (!form.leaveRequested()) {
    await router.push(to);
  }
}
