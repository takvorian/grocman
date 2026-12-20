import { beforeEach, describe, expect, it } from 'vitest';
import { nextTick } from 'vue';
import {
  COLOR_SCHEME_STORAGE_KEY, createColorScheme, DARK_SCHEME_CLASS, resetColorScheme, useColorScheme,
} from './useColorScheme';

function fakeSystem(dark: boolean) {
  const listeners: ((event: { matches: boolean }) => void)[] = [];
  return {
    query: {
      matches: dark,
      addEventListener: (_type: string, listener: (event: { matches: boolean }) => void) => listeners.push(listener),
    },
    change(matches: boolean) {
      listeners.forEach((listener) => listener({ matches }));
    },
  };
}

function environment(system: ReturnType<typeof fakeSystem>, stored: string | null = null) {
  const values = new Map<string, string>(stored === null ? [] : [[COLOR_SCHEME_STORAGE_KEY, stored]]);
  return {
    storage: { getItem: (key: string) => values.get(key) ?? null, setItem: (key: string, value: string) => values.set(key, value),
      removeItem: (key: string) => values.delete(key) },
    matchMedia: () => system.query as unknown as MediaQueryList,
    root: document.createElement('html'),
    values,
  };
}

describe('colour scheme (Q-UX-6)', () => {
  beforeEach(() => {
    resetColorScheme();
  });

  it('follows the system by default, also when it changes', async () => {
    const system = fakeSystem(true);
    const env = environment(system);
    const scheme = createColorScheme(env);
    expect(scheme.choice.value).toBe('system');
    expect(scheme.effective.value).toBe('dark');
    expect(env.root.classList.contains(DARK_SCHEME_CLASS)).toBe(true);
    expect(env.root.style.colorScheme).toBe('dark');

    system.change(false);
    await nextTick();
    expect(scheme.effective.value).toBe('light');
    expect(env.root.classList.contains(DARK_SCHEME_CLASS)).toBe(false);
  });

  it('is switchable and remembered in the browser', async () => {
    const env = environment(fakeSystem(false));
    const scheme = createColorScheme(env);
    scheme.choose('dark');
    await nextTick();
    expect(env.root.classList.contains(DARK_SCHEME_CLASS)).toBe(true);
    expect(env.values.get(COLOR_SCHEME_STORAGE_KEY)).toBe('dark');

    scheme.choose('light');
    await nextTick();
    expect(scheme.effective.value).toBe('light');
    expect(env.root.classList.contains(DARK_SCHEME_CLASS)).toBe(false);
  });

  it('starts with the remembered choice; an unknown stored value means system', () => {
    expect(createColorScheme(environment(fakeSystem(false), 'dark')).effective.value).toBe('dark');
    expect(createColorScheme(environment(fakeSystem(true), 'purple')).choice.value).toBe('system');
  });

  it('the application uses one instance on the document root', async () => {
    window.localStorage.setItem(COLOR_SCHEME_STORAGE_KEY, 'dark');
    const scheme = useColorScheme();
    expect(useColorScheme()).toBe(scheme);
    await nextTick();
    expect(document.documentElement.classList.contains(DARK_SCHEME_CLASS)).toBe(true);
    scheme.choose('light');
    await nextTick();
    expect(document.documentElement.classList.contains(DARK_SCHEME_CLASS)).toBe(false);
  });
});
