import { defineStore } from 'pinia';
import { computed, ref } from 'vue';
import { api, ApiError, call, ErrorCode, isApiError, type MeResponse, type Permission } from '@/api';
import { dismissQuestions } from '@/shared/composables/confirmation';
import { clearBookedNotices } from '@/shared/booking/confirmation';
import { clearPageNotices } from '@/shared/composables/pageNotices';
import { textKey } from '@/shared/i18n';
import { flushViewSaves } from '@/shared/list/viewMemory';
import { useLanguageStore } from './language';
import { useNoticeStore } from './notices';

/** Q-UX-2: how long signing out waits for pending list view saves; then it signs out anyway. */
export const SIGN_OUT_SAVE_WAIT_MS = 2000;

export interface SignInForm {
  username: string;
  password: string;
  rememberMe: boolean;
}

/**
 * The signed-in user (W01, Q-SEC-7): sign-in, sign-out, the forced password change and the user's permissions. The
 * server decides; the user interface only hides what the user may not do.
 */
export const useSessionStore = defineStore('session', () => {
  const user = ref<MeResponse | null>(null);
  let restoring: Promise<void> | undefined;
  /** N2: the language switch running now; a later choice waits for it, and only the latest choice is applied. */
  let languageQueue: Promise<void> = Promise.resolve();
  let latestLanguageChoice: string | null = null;

  const signedIn = computed(() => user.value !== null);
  const mustChangePassword = computed(() => user.value?.mustChangePassword === true);

  /** Whether the user holds at least one of the permissions; an empty list needs only a signed-in user. */
  function holdsAny(permissions: readonly Permission[]): boolean {
    if (user.value === null) {
      return false;
    }
    const held = user.value.permissions;
    return permissions.length === 0 || permissions.some((permission) => held.includes(permission));
  }

  /**
   * At start, once: the session of an earlier visit (cookie) and the languages at the same time, then the texts. Only
   * 401 means "not signed in"; any other failure (5xx, a proxy's page, no connection, texts not loadable) rejects,
   * and the next navigation tries again (F1). The texts are loaded even then, so the failure is shown in them.
   */
  function restore(): Promise<void> {
    restoring ??= load().catch((error: unknown) => {
      restoring = undefined;
      throw error;
    });
    return restoring;
  }

  async function load(): Promise<void> {
    const language = useLanguageStore();
    const [me, languages] = await Promise.allSettled([currentUserOrNull(), language.loadLanguages()]);
    if (languages.status === 'rejected') {
      throw languages.reason;
    }
    const known = me.status === 'fulfilled' ? me.value : null;
    await Promise.all([language.start(known), loadPreferences(known)]);
    if (me.status === 'rejected') {
      throw me.reason;
    }
    user.value = me.value;
  }

  /**
   * Q-NF-5, Q-UX-6: the installation's settings and the user's colour scheme, once the user may read them. While a
   * password change is pending the server answers no settings: the scheme then comes from the user (`/me`).
   */
  async function loadPreferences(signedInUser: MeResponse | null): Promise<void> {
    if (signedInUser === null) {
      return;
    }
    const store = await preferences();
    if (signedInUser.mustChangePassword === true) {
      store.applyPending(signedInUser);
    } else {
      await store.load(signedInUser);
    }
  }

  async function signIn(form: SignInForm): Promise<void> {
    const signedInUser = await call(api.login({ body: form }));
    user.value = signedInUser;
    await Promise.all([useLanguageStore().adoptUser(signedInUser), loadPreferences(signedInUser)]);
  }

  async function signOut(): Promise<void> {
    await flushViewSaves(SIGN_OUT_SAVE_WAIT_MS);
    try {
      await call(api.logout());
    } finally {
      await expire();
    }
  }

  /** The session ended (401 on any request): forget the user and keep only the sign-in texts. */
  async function expire(): Promise<void> {
    if (user.value === null) {
      return;
    }
    user.value = null;
    dismissQuestions();
    clearPageNotices();
    clearBookedNotices();
    (await preferences()).forget();
    await useLanguageStore().forgetUser();
  }

  /** Reads the user again (permissions or a pending password change may have changed on the server). */
  async function refresh(): Promise<void> {
    user.value = await call(api.me());
  }

  /**
   * W01.3: the new password; field errors of the server (D13) come back as ApiError. The language shown on the password
   * page (chosen there, kept in the browser across a reload, N1) is then stored at the user; if that fails, the notice
   * says so (the password is changed all the same).
   */
  async function changePassword(currentPassword: string, newPassword: string): Promise<void> {
    await call(api.changePassword({ body: { currentPassword, newPassword } }));
    await refresh();
    await loadPreferences(user.value);
    const chosen = useLanguageStore().current;
    if (user.value !== null && user.value.language !== chosen) {
      try {
        user.value = await saveLanguage(chosen, user.value.version);
      } catch {
        useNoticeStore().show(textKey('web.login.languageFailed'));
      }
    }
  }

  /**
   * W00.3, F2: switches the language, all or nothing: its texts are loaded and, when signed in, the language is stored
   * at the user (PATCH /me with the version) before anything changes. If either fails, the language stays as it was
   * in the user interface, the browser and the server, and the error is thrown. With a pending password change the
   * server accepts no PATCH /me (403): the language is shown and stored in the browser now, at the user after the
   * password change (H3). N2: a choice made while another switch runs waits for it; only the latest choice is applied.
   */
  function chooseLanguage(code: string): Promise<void> {
    latestLanguageChoice = code;
    const run = languageQueue.then(() => (latestLanguageChoice === code ? switchLanguageTo(code) : undefined));
    languageQueue = run.catch(() => undefined);
    return run;
  }

  async function switchLanguageTo(code: string): Promise<void> {
    if (code === useLanguageStore().current) {
      return;
    }
    const switchLanguage = await useLanguageStore().prepare(code);
    if (user.value !== null && !mustChangePassword.value && user.value.language !== code) {
      user.value = await saveLanguage(code, user.value.version);
    }
    switchLanguage();
  }

  async function saveLanguage(code: string, version: number): Promise<MeResponse> {
    try {
      return await call(api.updateProfile({ body: { language: code, version } }));
    } catch (error) {
      if (!isApiError(error, ErrorCode.CONCURRENT_MODIFICATION)) {
        throw error;
      }
      // Changed elsewhere meanwhile (another tab): the language is the user's latest wish, so save it on top.
      const latest = await call(api.me());
      return call(api.updateProfile({ body: { language: code, version: latest.version } }));
    }
  }

  return {
    user, signedIn, mustChangePassword, holdsAny, restore, refresh, signIn, signOut, expire, changePassword,
    chooseLanguage,
  };
});

const UNAUTHORIZED_STATUS = 401;

/**
 * The preferences store (settings of the installation, the user's colour scheme), loaded with the first session: the
 * sign-in page neither needs nor ships it.
 */
async function preferences(): Promise<{
  load(user: MeResponse): Promise<void>; applyPending(user: MeResponse): void; forget(): void;
}> {
  const { usePreferencesStore } = await import('./preferences');
  return usePreferencesStore();
}

/** The signed-in user, or `null` for a 401 (with or without problem body); anything else is thrown. */
async function currentUserOrNull(): Promise<MeResponse | null> {
  try {
    return await call(api.me());
  } catch (error) {
    if (error instanceof ApiError && error.status === UNAUTHORIZED_STATUS) {
      return null;
    }
    throw error;
  }
}
