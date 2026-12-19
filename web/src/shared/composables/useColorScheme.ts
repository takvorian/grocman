import { computed, readonly, ref, watchEffect, type ComputedRef, type Ref } from 'vue';

/** Q-UX-6: the user's choice; `system` follows the operating system. */
export const COLOR_SCHEME_CHOICES = ['light', 'dark', 'system'] as const;
export type ColorSchemeChoice = (typeof COLOR_SCHEME_CHOICES)[number];
export type ColorScheme = Exclude<ColorSchemeChoice, 'system'>;

/** Class on the root element that switches the UI kit and the design tokens to dark (see shared/ui). */
export const DARK_SCHEME_CLASS = 'app-dark';
/** Browser storage of the choice; it moves to the user settings in a later package (W23.5). */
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
  choose(choice: ColorSchemeChoice): void;
}

function isChoice(value: string | null): value is ColorSchemeChoice {
  return (COLOR_SCHEME_CHOICES as readonly (string | null)[]).includes(value);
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
  return {
    choice: readonly(choice),
    effective,
    choose(next: ColorSchemeChoice) {
      choice.value = next;
      environment.storage.setItem(COLOR_SCHEME_STORAGE_KEY, next);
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
