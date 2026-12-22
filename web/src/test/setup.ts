import '@testing-library/jest-dom/vitest';
import { cleanup } from '@testing-library/vue';
import { afterEach } from 'vitest';
import { dropFocusOfDisabledElements } from './browserFocus';

/** jsdom has no matchMedia: a light system scheme that never changes, as a default for tests. */
if (typeof window !== 'undefined' && window.matchMedia === undefined) {
  Object.defineProperty(window, 'matchMedia', {
    configurable: true,
    writable: true,
    value: (query: string) => ({
      matches: false,
      media: query,
      onchange: null,
      addEventListener: () => undefined,
      removeEventListener: () => undefined,
      addListener: () => undefined,
      removeListener: () => undefined,
      dispatchEvent: () => false,
    }),
  });
}

/** jsdom has no ResizeObserver (the UI kit's growing text area uses it): one that never reports, as in a still page. */
if (typeof window !== 'undefined' && window.ResizeObserver === undefined) {
  Object.defineProperty(window, 'ResizeObserver', {
    configurable: true,
    writable: true,
    value: class {
      observe(): void {}
      unobserve(): void {}
      disconnect(): void {}
    },
  });
}

if (typeof document !== 'undefined') {
  dropFocusOfDisabledElements();
}

afterEach(() => {
  cleanup();
});
