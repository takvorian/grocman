import { watch } from 'vue';
import { showPageNotice, type PageMessage } from '@/shared/composables/pageNotices';
import { textKey } from '@/shared/i18n';

/** Of all that is said here of scans only the last is shown. */
const TOPIC = 'scan';
const say = (message: PageMessage): void => showPageNotice(message, 'information', TOPIC);

/**
 * W04.4, Q-SEC-9: a scan is never dropped silently: says in the notice area that one was not used where it was made. It never
 * says which: a program that fills in passwords types as fast as a scanner, also into what is no password field.
 */
export const sayNotUsed = (): void => say({ key: textKey('web.login.scanNotUsed'), args: [] });

/**
 * W04.4, Q-UX-1: what a page says of a scan is neither read out nor in view while the drawer of the navigation lies above
 * it (the page is `inert`): then the notice area says it, too.
 */
export function useSaidAboveDrawer(place: () => HTMLElement | null, message: () => PageMessage | undefined): void {
  watch(message, (said) => {
    if (said !== undefined && place()?.closest('[inert]') instanceof Element) {
      say(said);
    }
  });
}
