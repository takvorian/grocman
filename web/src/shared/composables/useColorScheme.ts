import { computed, readonly, ref, watchEffect, type ComputedRef, type Ref } from 'vue';

/** Q-UX-6: the user's choice; `system` follows the operating system. */
export const COLOR_SCHEME_CHOICES = ['light', 'dark', 'system'] as const;
export type ColorSchemeChoice = (typeof COLOR_SCHEME_CHOICES)[number];
export type ColorScheme = Exclude<ColorSchemeChoice, 'system'>;

/** Class on the root element that switches the UI kit and the design tokens to dark (see shared/ui). */
export const DARK_SCHEME_CLASS = 'app-dark';
/**
 * Browser storage of the choice: before sign-in it is the only one; signed in, the user's setting (`user.colorScheme`)
 * wins and is copied here, so the sign-in page of the next visit already shows it.
 */
export const COLOR_SCHEME_STORAGE_KEY = 'grocman.colorScheme';
const SYSTEM_DARK_QUERY = '(prefers-color-scheme: dark)';

export interface ColorSchemeEnvironment {
  storage: Pick<Storage, 'getItem' | 'setItem'>;
  matchMedia: (query: string) => Pick<MediaQueryList, 'matches' | 'addEventListener'>;
  root: HTMLElement;
}

export interface ColorSchemeControl {
  choice: Readonly<Ref<ColorSchemeChoice>>;
  /** The scheme in effect: the choice, or the system's for `system`. */
  effective: ComputedRef<ColorScheme>;
  /** Whether this browser has a choice of its own (stored before). */
  readonly chosenInBrowser: boolean;
  /** The user's choice: applied, stored in the browser and reported to the listeners (they store it at the user). */
  choose(choice: ColorSchemeChoice): void;
  /**
   * A choice from elsewhere (the user's setting, the installation's default): applied without reporting it; stored in
   * the browser only with `remember`.
   */
  adopt(choice: ColorSchemeChoice, remember: boolean): void;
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
  return {
    choice: readonly(choice),
    effective,
    get chosenInBrowser() {
      return isChoice(environment.storage.getItem(COLOR_SCHEME_STORAGE_KEY));
    },
    choose(next: ColorSchemeChoice) {
      choice.value = next;
      environment.storage.setItem(COLOR_SCHEME_STORAGE_KEY, next);
      listeners.forEach((listener) => listener(next));
    },
    adopt(next: ColorSchemeChoice, remember: boolean) {
      choice.value = next;
      if (remember) {
        environment.storage.setItem(COLOR_SCHEME_STORAGE_KEY, next);
      }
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
