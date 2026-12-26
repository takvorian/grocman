import type { ShallowRef } from 'vue';
import { onBeforeRouteUpdate } from 'vue-router';

/**
 * W00.7: a dialog of a tab goes with its tab when the address changes to another one ("back", a link in the dialog):
 * its input is asked about before. Another page asks itself.
 */
export function guardTabDialog(dialog: Readonly<ShallowRef<{ confirmDiscard(): Promise<boolean> } | null>>): void {
  onBeforeRouteUpdate((to, from) => (to.path !== from.path || to.query.tab === from.query.tab || dialog.value === null
    ? true : dialog.value.confirmDiscard()));
}
