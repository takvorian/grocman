import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { revealHeading } from './revealHeading';

describe('showing the chosen record (W07.1, Q-UX-1)', () => {
  let heading: HTMLElement;
  let link: HTMLElement;
  let input: HTMLElement;
  const scroll = vi.fn();

  function placeAt(top: number): void {
    vi.spyOn(heading, 'getBoundingClientRect').mockReturnValue({ top } as DOMRect);
  }

  beforeEach(() => {
    document.body.innerHTML = '<a href="#x">Gram</a><input><h2 tabindex="-1">Unit</h2>';
    [link, input, heading] = ['a', 'input', 'h2'].map((tag) => document.querySelector(tag) as HTMLElement) as
      [HTMLElement, HTMLElement, HTMLElement];
    heading.scrollIntoView = scroll;
    scroll.mockClear();
    link.focus();
  });
  afterEach(() => {
    document.body.innerHTML = '';
  });

  it('Q-UX-1: a heading out of view or far down is focused and scrolled to the top', () => {
    for (const top of [-20, window.innerHeight * 0.9, window.innerHeight * 3]) {
      link.focus();
      placeAt(top);
      revealHeading(heading, link);
      expect(heading).toHaveFocus();
      expect(scroll).toHaveBeenLastCalledWith({ block: 'start' });
    }
    expect(scroll).toHaveBeenCalledTimes(3);
  });

  it('Q-UX-1: a heading in view is focused without moving the page', () => {
    placeAt(150);
    revealHeading(heading, link);
    expect(heading).toHaveFocus();
    expect(scroll).not.toHaveBeenCalled();
  });

  it('W10.3: a heading far down stays where it is when its whole section is in view', () => {
    const section = document.body.appendChild(document.createElement('section'));
    section.append(heading);
    placeAt(window.innerHeight * 0.7);
    const bottom = vi.spyOn(section, 'getBoundingClientRect');
    bottom.mockReturnValue({ bottom: window.innerHeight } as DOMRect);
    revealHeading(heading, link);
    expect(heading).toHaveFocus();
    expect(scroll).not.toHaveBeenCalled();
    bottom.mockReturnValue({ bottom: window.innerHeight + 1 } as DOMRect);
    revealHeading(heading, heading);
    expect(scroll).toHaveBeenCalledTimes(1);
  });

  it('W07.1: a field entered since the choice keeps the focus; one that had it before does not', () => {
    placeAt(150);
    input.focus();
    revealHeading(heading, link);
    expect(input).toHaveFocus();
    revealHeading(heading, input);
    expect(heading).toHaveFocus();
    expect(() => revealHeading(null, link)).not.toThrow();
  });

  it('N3, W07.1: the focus moves only from where it was at the choice, or from nowhere', () => {
    const menuItem = document.body.appendChild(document.createElement('div'));
    menuItem.tabIndex = -1;
    placeAt(window.innerHeight * 3);
    menuItem.focus();
    revealHeading(heading, link);
    expect(menuItem).toHaveFocus();
    expect(scroll).not.toHaveBeenCalled();
    menuItem.remove(); // what had the focus is gone: it is on the body
    revealHeading(heading, link);
    expect(heading).toHaveFocus();
  });
});
