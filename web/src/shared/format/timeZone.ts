import { readonly, ref, type Ref } from 'vue';

/** Q-NF-5: the installation's time zone until the settings deliver it (a later package sets it from there). */
export const DEFAULT_TIME_ZONE = 'Europe/Berlin';

const zone = ref(DEFAULT_TIME_ZONE);

/**
 * The time zone of the installation (Q-NF-5), the one seam for it: instants are shown in it and "today" is the date in
 * it, whatever the browser's time zone is. Dates without time (`YYYY-MM-DD`) never depend on it.
 */
export const installationTimeZone: Readonly<Ref<string>> = readonly(zone);

/** The time zone of this device: only to say that it is another one; nothing is shown or read in it. */
export const browserTimeZone = (): string => new Intl.DateTimeFormat().resolvedOptions().timeZone;

/** Sets the installation's time zone (from the settings, once they are loaded). */
export function setInstallationTimeZone(timeZone: string): void {
  zone.value = timeZone;
}
