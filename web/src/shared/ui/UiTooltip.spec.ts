import { fireEvent, render, screen } from '@testing-library/vue';
import userEvent from '@testing-library/user-event';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { defineComponent, h, ref } from 'vue';
import { installUiKit, LAYER, UiButton, UiDialog } from '.';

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

  it('W00.9: a mouse that leaves does not take it from the button that has the keyboard focus', async () => {
    await userEvent.setup().tab();
    vi.useFakeTimers();
    await fireEvent.pointerEnter(button());
    await fireEvent.pointerLeave(button());
    await vi.advanceTimersByTimeAsync(1000);
    expect(hint()).not.toBeNull();
  });

  it('W00.9: a finger does not open it, which would only cover what is touched next', async () => {
    vi.useFakeTimers();
    await fireEvent(button(), Object.assign(new Event('pointerenter'), { pointerType: 'touch' }));
    await vi.advanceTimersByTimeAsync(1000);
    expect(hint()).toBeNull();
    await fireEvent(button(), Object.assign(new Event('pointerenter'), { pointerType: 'mouse' }));
    await vi.advanceTimersByTimeAsync(300);
    expect(hint()).not.toBeNull();
  });
});

describe('the hint of a pictogram in a dialog (W00.9, W00.7)', () => {
  it('Q-UX-1: the Escape that takes the hint away leaves the dialog, the next one closes it', async () => {
    const close = vi.fn();
    render(defineComponent({ setup: () => () => h(UiDialog, { open: true, title: 'Dialog', closeLabel: 'Close', onClose: close },
      { default: () => h(UiButton, { icon: 'bookingSplit', tooltip: 'Split', 'aria-label': 'Split: Eggs' }) }) }),
    { global: { plugins: [{ install: installUiKit }], stubs: { transition: false } } });
    const user = userEvent.setup();
    const inDialog = screen.getByRole('button', { name: 'Split: Eggs' });
    await vi.waitFor(() => expect(screen.getByRole('dialog')).toContainElement(document.activeElement as HTMLElement));
    while (document.activeElement !== inDialog) {
      await user.tab();
    }
    expect(hint()).toHaveTextContent('Split');
    await user.keyboard('{Escape}');
    expect(hint()).toBeNull();
    expect(close).not.toHaveBeenCalled();
    await user.keyboard('{Escape}');
    expect(close).toHaveBeenCalledOnce();
  });
});
