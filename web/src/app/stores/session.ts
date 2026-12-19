import { defineStore } from 'pinia';
import { computed, ref } from 'vue';
import { api, call, ErrorCode, isApiError, type MeResponse, type Permission } from '@/api';
import { useLanguageStore } from './language';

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

  /** At start, once: the session of an earlier visit (cookie) if it is still valid, then the language. */
  function restore(): Promise<void> {
    restoring ??= (async () => {
      user.value = await currentUserOrNull();
      await useLanguageStore().start(user.value);
    })().catch((error: unknown) => {
      restoring = undefined; // the server was not reachable: try again with the next navigation
      throw error;
    });
    return restoring;
  }

  async function signIn(form: SignInForm): Promise<void> {
    const signedInUser = await call(api.login({ body: form }));
    user.value = signedInUser;
    await useLanguageStore().adoptUser(signedInUser);
  }

  async function signOut(): Promise<void> {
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
    await useLanguageStore().forgetUser();
  }

  /** Reads the user again (permissions or a pending password change may have changed on the server). */
  async function refresh(): Promise<void> {
    user.value = await call(api.me());
  }

  /** W01.3: the new password; field errors of the server (D13) come back as ApiError. */
  async function changePassword(currentPassword: string, newPassword: string): Promise<void> {
    await call(api.changePassword({ body: { currentPassword, newPassword } }));
    await refresh();
  }

  /** W00.3: shows the language at once and, when signed in, stores it at the user (PATCH /me with the version). */
  async function chooseLanguage(code: string): Promise<void> {
    await useLanguageStore().choose(code);
    if (user.value !== null && user.value.language !== code) {
      user.value = await saveLanguage(code, user.value.version);
    }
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

async function currentUserOrNull(): Promise<MeResponse | null> {
  try {
    return await call(api.me());
  } catch (error) {
    if (isApiError(error, ErrorCode.UNAUTHENTICATED)) {
      return null;
    }
    throw error;
  }
}
