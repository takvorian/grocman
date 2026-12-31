import { screen, within } from '@testing-library/vue';
import userEvent from '@testing-library/user-event';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { renderApp, settle } from '@/test/app';
import { routeIs } from '@/test/events';
import { withPermissions } from '@/test/fakeServer';
import { switchLanguage } from '@/test/languageSwitch';

/** The bar is so wide at first, and a letter of a tab. */
const [BAR, LETTER] = [300, 10];
let barWidth = BAR;
/** What stays free beside the selected tab. */
const BESIDE = 40;

/** jsdom has no layout: every tab is as wide as its text, and the bar scrolls as far as they go. */
function layOut(): void {
  const scrolled = new WeakMap<Element, number>();
  const widthOf = (item: Element) => item.textContent.trim().length * LETTER;
  const isBar = (element: Element) => element.classList.contains('section-tabs__list');
  const all = (list: Element) => [...list.children].reduce((sum, item) => sum + widthOf(item), 0);
  vi.spyOn(Element.prototype, 'scrollLeft', 'get').mockImplementation(function read(this: Element) {
    return scrolled.get(this) ?? 0;
  });
  vi.spyOn(Element.prototype, 'scrollLeft', 'set').mockImplementation(function write(this: Element, to: number) {
    scrolled.set(this, Math.max(0, Math.min(to, all(this) - barWidth)));
  });
  vi.spyOn(Element.prototype, 'getBoundingClientRect').mockImplementation(function measure(this: Element) {
    const item = this.closest('.section-tabs__item');
    const list = this.closest('.section-tabs__list');
    if (item === null || list === null) {
      return new DOMRect(0, 0, isBar(this) ? barWidth : 0, 0);
    }
    const before = [...list.children].slice(0, [...list.children].indexOf(item)).reduce((sum, other) => sum + widthOf(other), 0);
    return new DOMRect(before - list.scrollLeft, 0, widthOf(item), 0);
  });
}
afterEach(() => {
  vi.restoreAllMocks();
  barWidth = BAR;
});

const bar = (german = false) => within(screen.getByRole('navigation', { name: german ? 'Bereiche der Einstellungen' : 'Settings sections' }));
const list = () => bar().getByRole('list');
function expectInView(german = false): void {
  const { left, right } = bar(german).getByRole('link', { current: 'page' }).getBoundingClientRect();
  expect(left).toBeGreaterThanOrEqual(0);
  expect(right).toBeLessThanOrEqual(barWidth);
}

describe('the selected tab of a section stays in view (W23.1, Q-UX-2)', () => {
  async function openTab(tab: string) {
    layOut();
    const page = vi.fn();
    window.scrollTo = page as typeof window.scrollTo;
    Element.prototype.scrollIntoView = page; // it would scroll the page as well
    const app = await renderApp(`/settings/${tab}`, { user: withPermissions('SETTINGS_ADMIN', 'USER_ADMIN') });
    await settle();
    page.mockClear();
    return { ...app, page };
  }

  it('W23.1: when the page is opened, with a part of the tab behind it', async () => {
    await openTab('import');
    expectInView();
    expect(bar().getByRole('link', { current: 'page' })).toHaveTextContent('Import');
    expect(bar().getByRole('link', { current: 'page' }).getBoundingClientRect().right).toBe(BAR - BESIDE);
  });

  it('W23.1: after a change between the tabs, in both directions, without scrolling the page', async () => {
    const { router, page } = await openTab('general');
    expect(list().scrollLeft).toBe(0);
    await router.push('/settings/system');
    await routeIs(router, ({ path }) => expect(path).toBe('/settings/system'));
    await settle();
    expectInView();
    const far = list().scrollLeft;
    expect(far).toBeGreaterThan(0);
    await router.push('/settings/general');
    await settle();
    expectInView();
    expect(list().scrollLeft).toBe(0);
    expect(page.mock.contexts.filter((element) => element instanceof Element && element.closest('.section-tabs') !== null)).toEqual([]);
  });

  it('W23.1, W00.3: after a switch of the language, whose texts are of other widths', async () => {
    const { server } = await openTab('import');
    const user = userEvent.setup();
    const before = list().scrollLeft;
    await switchLanguage(server, user, 'Deutsch');
    await settle();
    expectInView(true);
    expect(bar(true).getByRole('list').scrollLeft).not.toBe(before);
  });

  it('W23.1: when the window becomes narrower, and not when it only gets another height: a bar scrolled by hand stays', async () => {
    await openTab('import');
    list().scrollLeft = 0; // by hand
    window.dispatchEvent(new Event('resize')); // a phone hides the bars of its browser
    expect(list().scrollLeft).toBe(0);
    barWidth = 200;
    window.dispatchEvent(new Event('resize'));
    expectInView();
    expect(list().scrollLeft).toBeGreaterThan(0);
    list().scrollLeft = 0;
    window.dispatchEvent(new Event('resize'));
    expect(list().scrollLeft).toBe(0);
  });

  it('W23.1: listens to the window only as long as the frame is there', async () => {
    const listening = new Set<unknown>();
    const [add, remove] = [window.addEventListener.bind(window), window.removeEventListener.bind(window)];
    vi.spyOn(window, 'addEventListener').mockImplementation((...args: Parameters<typeof add>) => {
      if (args[0] === 'resize') {
        listening.add(args[1]);
      }
      add(...args);
    });
    vi.spyOn(window, 'removeEventListener').mockImplementation((...args: Parameters<typeof remove>) => {
      listening.delete(args[1]);
      remove(...args);
    });
    const { view } = await openTab('import');
    expect(listening.size).toBeGreaterThan(0);
    view.unmount();
    expect([...listening]).toEqual([]);
  });
});
