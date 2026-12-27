import { fireEvent, render, screen } from '@testing-library/vue';
import userEvent from '@testing-library/user-event';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { defineComponent, h, ref } from 'vue';
import { installUiKit, LAYER, UiButton } from '.';

/** W00.9: the hint of a button that shows only its icon. */
const hint = (): HTMLElement | null => document.querySelector('.ui-tooltip');
const button = () => screen.getByRole('button', { name: 'Split: Milk' });
const busy = ref(false);

beforeEach(() => {
  busy.value = false;
  render(defineComponent({ setup: () => () => [
    h(UiButton, { icon: 'bookingSplit', tooltip: 'Split', 'aria-label': 'Split: Milk', busy: busy.value }),
    h(UiButton, { label: 'Other' })] }), { global: { plugins: [{ install: installUiKit }] } });
});
afterEach(() => void vi.useRealTimers());

describe('the hint of a pictogram (W00.9, Q-UX-1)', () => {
  it('W00.9: the keyboard focus shows it at once, moving on takes it away', async () => {
    const user = userEvent.setup();
    expect(hint()).toBeNull();
    await user.tab();
    expect(button()).toHaveFocus();
    expect(hint()).toHaveTextContent('Split');
    expect(hint()?.style.zIndex).toBe(String(LAYER.popups));
    await user.tab();
    expect(hint()).toBeNull();
  });

  it('W00.9: the mouse shows it after a moment and may move onto it', async () => {
    vi.useFakeTimers();
    await fireEvent.pointerEnter(button());
    await vi.advanceTimersByTimeAsync(299);
    expect(hint()).toBeNull();
    await vi.advanceTimersByTimeAsync(1);
    expect(hint()).toHaveTextContent('Split');
    await fireEvent.pointerLeave(button());
    await fireEvent.pointerEnter(hint() as HTMLElement);
    await vi.advanceTimersByTimeAsync(1000);
    expect(hint()).not.toBeNull();
    await fireEvent.pointerLeave(hint() as HTMLElement);
    await vi.advanceTimersByTimeAsync(150);
    expect(hint()).toBeNull();
  });

  it('W00.9: a mouse that only crosses the button shows nothing', async () => {
    vi.useFakeTimers();
    await fireEvent.pointerEnter(button());
    await fireEvent.pointerLeave(button());
    await vi.advanceTimersByTimeAsync(1000);
    expect(hint()).toBeNull();
  });

  it('Q-UX-1: Escape and a press take it away and leave the focus', async () => {
    const user = userEvent.setup();
    await user.tab();
    await user.keyboard('{Escape}');
    expect(hint()).toBeNull();
    expect(button()).toHaveFocus();
    await user.tab();
    await user.tab({ shift: true });
    expect(hint()).not.toBeNull();
    await user.keyboard('{Enter}');
    expect(hint()).toBeNull();
  });

  it('W00.9: screen readers get only the name of the button; no title doubles it', async () => {
    await userEvent.setup().tab();
    expect(hint()).toHaveAttribute('aria-hidden', 'true');
    expect(button()).toHaveAccessibleName('Split: Milk');
    expect(button()).not.toHaveAttribute('title');
    expect(button()).not.toHaveAttribute('aria-describedby');
  });

  it('W00.9: it goes with its button, also while that is busy', async () => {
    await userEvent.setup().tab();
    busy.value = true;
    await vi.waitFor(() => expect(hint()).toBeNull());
    expect(button()).toHaveFocus();
  });

  it('Q-UX-1: it stays inside the window: above a button at the bottom, not beyond the right edge', async () => {
    const box = (left: number, top: number, width: number, height: number) => ({ left, top, width, height, right: left + width,
      bottom: top + height, x: left, y: top, toJSON: () => undefined });
    vi.spyOn(document.documentElement, 'clientWidth', 'get').mockReturnValue(360);
    vi.spyOn(button(), 'getBoundingClientRect').mockReturnValue(box(330, window.innerHeight - 30, 28, 28));
    vi.spyOn(HTMLSpanElement.prototype, 'getBoundingClientRect').mockReturnValue(box(0, 0, 100, 24));
    await userEvent.setup().tab();
    await vi.waitFor(() => expect(hint()?.style.left).toBe('256px'));
    expect(hint()?.style.top).toBe(`${window.innerHeight - 30 - 6 - 24}px`);
    vi.restoreAllMocks();
  });
});
