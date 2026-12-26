import { computed, readonly, ref, watchEffect, type ComputedRef, type Ref } from 'vue';

/** Q-UX-6: the user's choice; `system` follows the operating system. */
export const COLOR_SCHEME_CHOICES = ['light', 'dark', 'system'] as const;
export type ColorSchemeChoice = (typeof COLOR_SCHEME_CHOICES)[number];
export type ColorScheme = Exclude<ColorSchemeChoice, 'system'>;

/** Class on the root element that switches the UI kit and the design tokens to dark (see shared/ui). */
export const DARK_SCHEME_CLASS = 'app-dark';
/**
 * Browser storage of the scheme in effect, so the sign-in page of the next visit already shows it: the browser's own
 * choice, or a copy of the signed-in user's setting (`user.colorScheme`).
 */
export const COLOR_SCHEME_STORAGE_KEY = 'grocman.colorScheme';
/**
 * The choice made in this browser while no user's setting applied. A copy of one user's setting never reaches the next
 * user: a user without an own setting gets this one (or the installation's default), not the copy.
 */
export const BROWSER_COLOR_SCHEME_STORAGE_KEY = 'grocman.colorScheme.browser';
const SYSTEM_DARK_QUERY = '(prefers-color-scheme: dark)';

export interface ColorSchemeEnvironment {
  storage: Pick<Storage, 'getItem' | 'setItem' | 'removeItem'>;
  matchMedia: (query: string) => Pick<MediaQueryList, 'matches' | 'addEventListener'>;
  root: HTMLElement;
}

export interface ColorSchemeControl {
  choice: Readonly<Ref<ColorSchemeChoice>>;
  /** The scheme in effect: the choice, or the system's for `system`. */
  effective: ComputedRef<ColorScheme>;
  /** The choice made in this browser while no user's setting applied, if any. */
  readonly browserChoice: ColorSchemeChoice | undefined;
  /**
   * The user's choice: applied, kept in the browser and reported to the listeners (they store it at the user). While
   * a user's setting applies (`followUser(true)`), it is not the browser's own choice.
   */
  choose(choice: ColorSchemeChoice): void;
  /**
   * A choice from elsewhere (the user's setting, the browser's own choice, the installation's default): applied
   * without reporting it; kept for the next start only with `remember` (else the browser's own choice is kept again,
   * if there is one).
   */
  adopt(choice: ColorSchemeChoice, remember: boolean): void;
  /** Whether a signed-in user's setting applies now (set by the preferences of the session). */
  followUser(following: boolean): void;
  /** Calls the listener after every `choose`; returns its removal. */
  onChoose(listener: (choice: ColorSchemeChoice) => void): () => void;
}

export function isChoice(value: unknown): value is ColorSchemeChoice {
  return (COLOR_SCHEME_CHOICES as readonly unknown[]).includes(value);
}

/** Creates the colour scheme state for an environment and keeps the root class in step with it. */
export function createColorScheme(environment: ColorSchemeEnvironment): ColorSchemeControl {
  const stored = environment.storage.getItem(COLOR_SCHEME_STORAGE_KEY);
  const choice = ref<ColorSchemeChoice>(isChoice(stored) ? stored : 'system');
  const systemQuery = environment.matchMedia(SYSTEM_DARK_QUERY);
  const systemDark = ref(systemQuery.matches);
  systemQuery.addEventListener('change', (event) => {
    systemDark.value = event.matches;
  });
  const effective = computed<ColorScheme>(() => {
    if (choice.value === 'system') {
      return systemDark.value ? 'dark' : 'light';
    }
    return choice.value;
  });
  watchEffect(() => {
    environment.root.classList.toggle(DARK_SCHEME_CLASS, effective.value === 'dark');
    environment.root.style.colorScheme = effective.value;
  });
  const listeners = new Set<(choice: ColorSchemeChoice) => void>();
  let followingUser = false;
  return {
    choice: readonly(choice),
    effective,
    get browserChoice() {
      const own = environment.storage.getItem(BROWSER_COLOR_SCHEME_STORAGE_KEY);
      return isChoice(own) ? own : undefined;
    },
    choose(next: ColorSchemeChoice) {
      choice.value = next;
      environment.storage.setItem(COLOR_SCHEME_STORAGE_KEY, next);
      if (!followingUser) {
        environment.storage.setItem(BROWSER_COLOR_SCHEME_STORAGE_KEY, next);
      }
      listeners.forEach((listener) => listener(next));
    },
    adopt(next: ColorSchemeChoice, remember: boolean) {
      choice.value = next;
      const kept = remember ? next : this.browserChoice;
      if (kept !== undefined) {
        environment.storage.setItem(COLOR_SCHEME_STORAGE_KEY, kept);
      } else {
        environment.storage.removeItem(COLOR_SCHEME_STORAGE_KEY);
      }
    },
    followUser(following: boolean) {
      followingUser = following;
    },
    onChoose(listener) {
      listeners.add(listener);
      return () => listeners.delete(listener);
    },
  };
}

let instance: ColorSchemeControl | undefined;

/** Q-UX-6: the application's colour scheme (one instance, created on first use). */
export function useColorScheme(): ColorSchemeControl {
  instance ??= createColorScheme({
    storage: window.localStorage,
    matchMedia: (query) => window.matchMedia(query),
    root: document.documentElement,
  });
  return instance;
}

/** For tests: forget the instance so that the next use reads the environment again. */
export function resetColorScheme(): void {
  instance = undefined;
}
