import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { afterPointerInteraction, RELEASE_WITHOUT_CLICK_MS, watchPointerPresses } from './pointerInteraction';

function fire(type: string, target: EventTarget = document.body): void {
  const event = type === 'keydown'
    ? new KeyboardEvent(type, { bubbles: true, key: 'Tab' })
    : new MouseEvent(type, { bubbles: true, cancelable: true });
  target.dispatchEvent(event);
}

/** Leaves a field by a press: the press starts, the field's check is asked for while it runs. */
function checkDuringPress(): ReturnType<typeof vi.fn> {
  fire('pointerdown');
  const check = vi.fn();
  afterPointerInteraction(check);
  expect(check).not.toHaveBeenCalled();
  return check;
}

beforeEach(() => {
  vi.useFakeTimers();
  watchPointerPresses();
});

afterEach(() => {
  fire('keydown');
  vi.useRealTimers();
});

describe('checks held back during a pointer press (M1-W0 (2), W00.7)', () => {
  it('M1-W0 (2) W00.7: without a press the check runs at once (keyboard)', () => {
    const check = vi.fn();
    afterPointerInteraction(check);
    expect(check).toHaveBeenCalledOnce();
  });

  it('M1-W0 (2) W00.7: the click that ends the press releases the check at once, not by the fallback', () => {
    const check = checkDuringPress();
    fire('pointerup');
    fire('click');
    expect(check).toHaveBeenCalledOnce();
    vi.advanceTimersByTime(RELEASE_WITHOUT_CLICK_MS);
    expect(check).toHaveBeenCalledOnce();
  });

  it('M1-W0 (2) W00.7: a click whose propagation is stopped still releases the check right after it', () => {
    const button = document.createElement('button');
    button.addEventListener('click', (event) => {
      event.stopPropagation();
    });
    document.body.append(button);
    const check = checkDuringPress();
    fire('pointerup', button);
    fire('click', button);
    expect(check).not.toHaveBeenCalled();
    vi.advanceTimersByTime(0);
    expect(check).toHaveBeenCalledOnce();
    button.remove();
  });

  it('M1-W0 (2) W00.7: a cancelled press (scrolling) releases the check at once', () => {
    const check = checkDuringPress();
    fire('pointercancel');
    expect(check).toHaveBeenCalledOnce();
  });

  it('M1-W0 (2) W00.7: a key press during the press releases the check at once', () => {
    const check = checkDuringPress();
    fire('keydown');
    expect(check).toHaveBeenCalledOnce();
  });

  it('M1-W0 (2) W00.7: a press released without a click runs the check after the fallback delay, not before', () => {
    const check = checkDuringPress();
    fire('pointerup');
    vi.advanceTimersByTime(RELEASE_WITHOUT_CLICK_MS - 1);
    expect(check).not.toHaveBeenCalled();
    vi.advanceTimersByTime(1);
    expect(check).toHaveBeenCalledOnce();
  });

  it('M1-W0 (2) W00.7: a new press cancels the fallback of the previous one', () => {
    fire('pointerdown');
    fire('pointerup');
    vi.advanceTimersByTime(RELEASE_WITHOUT_CLICK_MS - 1);
    const check = checkDuringPress();
    vi.advanceTimersByTime(RELEASE_WITHOUT_CLICK_MS);
    expect(check).not.toHaveBeenCalled();
    fire('click');
    expect(check).toHaveBeenCalledOnce();
  });
});
