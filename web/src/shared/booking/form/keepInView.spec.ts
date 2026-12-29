import { afterEach, describe, expect, it, vi } from 'vitest';
import { keepInView } from './keepInView';

describe('a message that must be seen (Q-UX-1, D66)', () => {
  afterEach(() => {
    vi.unstubAllGlobals();
  });

  function shown() {
    let resized = (): void => undefined;
    const disconnect = vi.fn();
    vi.stubGlobal('ResizeObserver', class {
      constructor(callback: () => void) {
        resized = callback;
      }

      observe = vi.fn();
      disconnect = disconnect;
    });
    const element = document.createElement('p');
    const scroll = vi.fn();
    element.scrollIntoView = scroll;
    return { stop: keepInView(element, document.body), scroll, disconnect, resize: () => resized() };
  }

  it('D66: comes into view, and again when the content above it has grown', () => {
    const { scroll, resize, stop } = shown();
    expect(scroll).toHaveBeenCalledTimes(1);
    resize();
    expect(scroll).toHaveBeenCalledTimes(2);
    stop();
  });

  it.each(['wheel', 'touchstart', 'pointerdown', 'keydown'])('Q-UX-1: %s: the user decides from then on', (type) => {
    const { disconnect } = shown();
    expect(disconnect).not.toHaveBeenCalled();
    document.dispatchEvent(new Event(type));
    expect(disconnect).toHaveBeenCalledTimes(1);
    document.dispatchEvent(new Event(type));
    expect(disconnect).toHaveBeenCalledTimes(1);
  });
});
