import { defineStore } from 'pinia';
import { api, call, ErrorCode, isApiError, type MeResponse, type SettingResponse } from '@/api';
import { isChoice, useColorScheme, type ColorSchemeChoice } from '@/shared/composables/useColorScheme';
import {
  DEFAULT_CURRENCY, DEFAULT_TIME_ZONE, DEFAULT_WEEK_START, isWeekDay, setInstallationCurrency, setInstallationTimeZone,
  setInstallationWeekStart,
} from '@/shared/format';
import { textKey } from '@/shared/i18n';
import { useNoticeStore } from './notices';

/** The settings the web app applies (backend GeneralSettings); readable by every signed-in user. */
export const SettingKey = {
  TIME_ZONE: 'general.timeZone',
  CURRENCY: 'general.currency',
  WEEK_START: 'general.weekStart',
  COLOR_SCHEME_DEFAULT: 'general.colorScheme',
  USER_COLOR_SCHEME: 'user.colorScheme',
} as const;

/** Answers the application handles itself (cancelled, the session ended or needs a new password). */
const SESSION_CODES = [ErrorCode.ABORTED, ErrorCode.UNAUTHENTICATED, ErrorCode.PASSWORD_CHANGE_REQUIRED];

/** The server names colour schemes in capitals (enum ColorScheme). */
function toChoice(value: unknown): ColorSchemeChoice | undefined {
  const choice = typeof value === 'string' ? value.toLowerCase() : undefined;
  return isChoice(choice) ? choice : undefined;
}

/** The value that applies: the stored one, else the default (a setting never set or reset to its default). */
function valueOf(settings: readonly SettingResponse[], key: string): unknown {
  const setting = settings.find((candidate) => candidate.key === key);
  return setting?.value ?? setting?.defaultValue;
}

/**
 * Q-NF-5, Q-UX-6: the settings of the installation that the client applies (time zone, currency, week start into the
 * seams of shared/format) and the user's colour scheme. Loaded with the session (start, sign-in, after the password
 * change), reset to the defaults after sign-out. A page that changes settings passes the server's answer to
 * `applySettings`/`applyUserSettings`, so the change shows at once in this browser.
 */
export const usePreferencesStore = defineStore('preferences', () => {
  const colorScheme = useColorScheme();
  let signedIn = false;
  /** Version of `user.colorScheme` (API-C-6); `undefined` = never stored. */
  let colorSchemeVersion: number | undefined;

  function adoptFrom(user: MeResponse): void {
    colorScheme.adopt(toChoice(user.colorScheme) ?? 'system', false);
  }

  function applySettings(settings: readonly SettingResponse[]): void {
    const timeZone = valueOf(settings, SettingKey.TIME_ZONE);
    const currency = valueOf(settings, SettingKey.CURRENCY);
    const weekStart = valueOf(settings, SettingKey.WEEK_START);
    if (typeof timeZone === 'string') {
      setInstallationTimeZone(timeZone);
    }
    if (typeof currency === 'string') {
      setInstallationCurrency(currency);
    }
    if (isWeekDay(weekStart)) {
      setInstallationWeekStart(weekStart);
    }
  }

  /**
   * Q-UX-6: the user's own choice wins and is kept in the browser for the next start; without one, the choice made in
   * this browser while signed out applies (and is stored at the user with the next change), else the installation's
   * default. A scheme kept from another user's setting is never taken over.
   */
  function applyUserSettings(settings: readonly SettingResponse[], installation: readonly SettingResponse[] = []):
    void {
    const own = settings.find((setting) => setting.key === SettingKey.USER_COLOR_SCHEME);
    colorSchemeVersion = own?.version ?? undefined;
    const chosen = toChoice(own?.value);
    if (chosen !== undefined) {
      colorScheme.adopt(chosen, true);
      return;
    }
    const browser = colorScheme.browserChoice;
    if (browser !== undefined) {
      colorScheme.adopt(browser, true);
      return;
    }
    colorScheme.adopt(toChoice(valueOf(installation, SettingKey.COLOR_SCHEME_DEFAULT)) ?? 'system', false);
  }

  /**
   * After the session is known: reads both lists at once; a failure keeps the defaults (the next start retries), and
   * the scheme of `/me` when the user's own settings are the ones that failed.
   */
  async function load(user: MeResponse): Promise<void> {
    signedIn = true;
    colorScheme.followUser(true);
    const [installation, own] = await Promise.allSettled([call(api.getSettings()), call(api.getMySettings())]);
    const installationSettings = installation.status === 'fulfilled' ? installation.value : [];
    applySettings(installationSettings);
    if (own.status === 'fulfilled') {
      applyUserSettings(own.value, installationSettings);
    } else {
      adoptFrom(user);
    }
  }

  /**
   * Q-UX-6: a user with a pending password change can read no setting (the server answers 403
   * `PASSWORD_CHANGE_REQUIRED` to `GET /settings` and `GET /me/settings`), but `/me` names the scheme that applies: the
   * own choice, else the installation's default. Decided (M1-W0b, A5): it wins over a choice made in this browser while
   * signed out, because `/me` does not say which of the two it is; for the same reason nothing is kept in the browser.
   */
  function applyPending(user: MeResponse): void {
    adoptFrom(user);
  }

  /** After sign-out: the defaults again (the anonymous pages cannot read the settings); the browser's choice stays. */
  function forget(): void {
    signedIn = false;
    colorScheme.followUser(false);
    colorSchemeVersion = undefined;
    setInstallationTimeZone(DEFAULT_TIME_ZONE);
    setInstallationCurrency(DEFAULT_CURRENCY);
    setInstallationWeekStart(DEFAULT_WEEK_START);
  }

  async function putColorScheme(choice: ColorSchemeChoice): Promise<SettingResponse[]> {
    const change = { key: SettingKey.USER_COLOR_SCHEME, value: choice.toUpperCase(),
      ...(colorSchemeVersion === undefined ? {} : { version: colorSchemeVersion }) };
    return call(api.changeMySettings({ body: { settings: [change] } }));
  }

  /** Stores a choice at the user; a 409 (changed on another device meanwhile) is resolved in favour of this choice. */
  async function saveColorScheme(choice: ColorSchemeChoice): Promise<void> {
    try {
      let answer: SettingResponse[];
      try {
        answer = await putColorScheme(choice);
      } catch (error) {
        if (!isApiError(error, ErrorCode.CONCURRENT_MODIFICATION)) {
          throw error;
        }
        const current = await call(api.getMySettings());
        colorSchemeVersion = current.find((setting) => setting.key === SettingKey.USER_COLOR_SCHEME)?.version;
        answer = await putColorScheme(choice);
      }
      colorSchemeVersion = answer.find((setting) => setting.key === SettingKey.USER_COLOR_SCHEME)?.version;
    } catch (error) {
      if (!isApiError(error)) {
        throw error;
      }
      // The choice applies in this browser all the same; a session answer is handled by the application.
      if (!SESSION_CODES.some((code) => isApiError(error, code))) {
        useNoticeStore().show(textKey('web.colorScheme.notSaved'));
      }
    }
  }

  /** Q-UX-6: one save at a time, and only the latest choice is sent: quick changes never end with an older one. */
  let saving: Promise<void> = Promise.resolve();
  let unsaved: ColorSchemeChoice | undefined;

  function queueSave(choice: ColorSchemeChoice): void {
    unsaved = choice;
    saving = saving.then(async () => {
      const latest = unsaved;
      unsaved = undefined;
      if (latest !== undefined && signedIn) {
        await saveColorScheme(latest);
      }
    });
  }

  colorScheme.onChoose((choice) => {
    if (signedIn) {
      queueSave(choice);
    }
  });

  return { load, applyPending, forget, applySettings, applyUserSettings, saveColorScheme };
});
