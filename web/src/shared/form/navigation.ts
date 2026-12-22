import type { RouteLocationRaw, Router } from 'vue-router';

/**
 * Whether the user started to leave (a link, Back, signing out) while a save ran. `Form` has it; a dialog that saved
 * hands its form on with the saved record (`emit('created', record, form)`), so that the page, which has no form of
 * its own, can still go on with `navigateAfterSave` (M1-W0 (4)).
 */
export interface LeaveRequests {
  leaveRequested(): boolean;
}

/**
 * M1-W0 (4), W00.7: the page's own way on after a successful save (back to the list, to the new record). Leaving
 * waits for a running save, so a link the user clicked meanwhile (or Back, or signing out) is still under way when
 * the save answers: the user's own navigation wins, and nothing happens here. Call it right after `form.submit()` (and
 * whatever the page does after saving): `if (await form.submit() !== undefined) await navigateAfterSave(form, router,
 * { name: 'x' })`; a page handling a dialog's saved record passes the form the dialog handed on. Resolves to whether
 * it left the way to the user (`false`) or went on itself (`true`). `false` does not mean that the page goes away: the
 * user's navigation may keep it (another query) or end in "keep editing", so a page that shows what was saved reads it
 * again either way.
 */
export async function navigateAfterSave(form: LeaveRequests, router: Router, to: RouteLocationRaw): Promise<boolean> {
  if (form.leaveRequested()) {
    return false;
  }
  await router.push(to);
  return true;
}
