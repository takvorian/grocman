import { render, screen } from '@testing-library/vue';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { defineComponent, effectScope, h, nextTick } from 'vue';
import { ANNOUNCEMENT_DELAY_MS, useAnnouncer, type Announcer } from './announcer';
import UiLiveRegion from './UiLiveRegion.vue';

function inScope(): { announcer: Announcer; stop: () => void } {
  const scope = effectScope();
  const announcer = scope.run(() => useAnnouncer()) as Announcer;
  return { announcer, stop: () => scope.stop() };
}

describe('announcements for screen readers (M1-W0 (3))', () => {
  afterEach(() => {
    vi.useRealTimers();
  });

  it('M1-W0 (3) empties the region first and sets the text in a later task', () => {
    vi.useFakeTimers();
    const { announcer } = inScope();
    announcer.announce('Saved.');
    expect(announcer.text.value).toBe('');
    vi.advanceTimersByTime(ANNOUNCEMENT_DELAY_MS - 1);
    expect(announcer.text.value).toBe('');
    vi.advanceTimersByTime(1);
    expect(announcer.text.value).toBe('Saved.');
  });

  it('M1-W0 (3) the same text again is emptied and set again, never changed by a mark', () => {
    vi.useFakeTimers();
    const { announcer } = inScope();
    announcer.announce('Alpha, position 3 of 3.');
    vi.advanceTimersByTime(ANNOUNCEMENT_DELAY_MS);
    announcer.announce('Alpha, position 3 of 3.');
    expect(announcer.text.value).toBe('');
    vi.advanceTimersByTime(ANNOUNCEMENT_DELAY_MS);
    expect(announcer.text.value).toBe('Alpha, position 3 of 3.');
  });

  it('M1-W0 (3) only the last of quick announcements is read; clear and the end of the scope drop a waiting one', () => {
    vi.useFakeTimers();
    const { announcer, stop } = inScope();
    announcer.announce('first');
    announcer.announce('second');
    vi.advanceTimersByTime(ANNOUNCEMENT_DELAY_MS);
    expect(announcer.text.value).toBe('second');
    announcer.announce('third');
    announcer.clear();
    vi.advanceTimersByTime(ANNOUNCEMENT_DELAY_MS);
    expect(announcer.text.value).toBe('');
    announcer.announce('fourth');
    stop();
    vi.advanceTimersByTime(ANNOUNCEMENT_DELAY_MS);
    expect(announcer.text.value).toBe('');
  });

  it('M1-W0 (3) the live region is polite (a status) by default, assertive on request, atomic and not visible',
    async () => {
      vi.useFakeTimers();
      const Host = defineComponent({
        setup() {
          const polite = useAnnouncer();
          const assertive = useAnnouncer();
          polite.announce('Entries: 3');
          assertive.announce('Alpha picked up.');
          return () => h('div', [
            h(UiLiveRegion, { announcer: polite }),
            h(UiLiveRegion, { announcer: assertive, politeness: 'assertive' }),
          ]);
        },
      });
      const { container } = render(Host);
      vi.advanceTimersByTime(ANNOUNCEMENT_DELAY_MS);
      await nextTick();
      const status = screen.getByRole('status');
      expect(status).toHaveTextContent('Entries: 3');
      expect(status).toHaveAttribute('aria-live', 'polite');
      const assertive = container.querySelector('[aria-live="assertive"]');
      expect(assertive).toHaveTextContent('Alpha picked up.');
      expect(assertive).not.toHaveAttribute('role');
      for (const region of [status, assertive]) {
        expect(region).toHaveAttribute('aria-atomic', 'true');
        expect(region).toHaveClass('visually-hidden');
      }
    });
});
