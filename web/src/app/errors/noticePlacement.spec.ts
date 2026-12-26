import { render, screen } from '@testing-library/vue';
import userEvent from '@testing-library/user-event';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { h } from 'vue';
import { renderApp } from '@/test/app';
import { onPage } from '@/test/events';
import { testUser } from '@/test/fakeServer';
import { confirm } from '@/shared/composables/confirmation';
import { clearPageNotices, showPageNotice } from '@/shared/composables/pageNotices';
import { textKey } from '@/shared/i18n';
import { LAYER, NOTICE_AREA_HEIGHT, UiDialog } from '@/shared/ui';
import { installUiKit } from '@/shared/ui/install';

/**
 * W00, H6: the notices never cover a control. jsdom has no layout: these tests prove the stacking and the reserved
 * strip – the notices lie outside the header, below the open user menu, the navigation drawer and a dialog, and their
 * measured height is handed to the layers that leave it free – but not the geometry itself (that the strip is at the
 * bottom and the dialog stops above it); the browser check of the work package covers that.
 */
function zIndexOf(element: Element): number {
  for (let current: Element | null = element; current !== null; current = current.parentElement) {
    const value = (current as HTMLElement).style.zIndex;
    if (value !== '') {
      return Number(value);
    }
  }
  return 0;
}

const MESSAGE = 'The language could not be changed. Please try again.';

async function withNotice() {
  const app = await renderApp('/', { user: testUser() });
  app.notices.show(textKey('web.login.languageFailed'));
  const notice = (await onPage(() => screen.queryByText(MESSAGE))).closest('[style]') ?? document.body;
  return { app, notice, user: userEvent.setup() };
}

describe('placement of the notices (W00, H6)', () => {
  afterEach(() => {
    vi.unstubAllGlobals();
  });

  it('W00: a notice is outside the header, below the user menu and above the mask of the drawer', async () => {
    const { notice, user } = await withNotice();
    const header = document.querySelector('.app-header');
    expect(header).not.toBeNull();
    expect(header?.contains(notice)).toBe(false);
    expect(zIndexOf(notice)).toBe(LAYER.notices);

    await user.click(screen.getByRole('button', { name: /User menu/ }));
    const entry = await screen.findByRole('menuitem', { name: 'Dark' });
    expect(zIndexOf(entry)).toBeGreaterThan(zIndexOf(notice));
    await user.keyboard('{Escape}');

    await user.click(screen.getByRole('button', { name: 'Open navigation' }));
    const drawer = await screen.findByRole('dialog');
    expect(zIndexOf(drawer)).toBe(LAYER.drawer);
    expect(zIndexOf(notice)).toBeGreaterThan(zIndexOf(drawer)); // its panel keeps clear of the notices' strip
  });

  it('W00: with a dialog open a notice lies above its mask, is announced and dismissable; the focus goes back', async () => {
    const { app, notice, user } = await withNotice();
    const answer = confirm({ title: textKey('web.record.gone.title'), message: textKey('web.record.gone.text'),
      confirm: textKey('web.record.gone.back'), cancel: textKey('web.confirm.cancel') });
    const dialog = await screen.findByRole('alertdialog');
    expect(zIndexOf(dialog)).toBe(LAYER.dialog);
    expect(zIndexOf(notice)).toBeGreaterThan(zIndexOf(dialog)); // the panel keeps clear of the notices' strip
    expect(notice.closest('[inert]')).toBeNull();
    expect(document.querySelector('.app-header')?.closest('[inert]')).not.toBeNull(); // the page behind is inert
    const cancel = screen.getByRole('button', { name: 'Cancel' });
    await vi.waitFor(() => expect(dialog).toContainElement(document.activeElement as HTMLElement));
    cancel.focus();
    await user.click(screen.getByRole('button', { name: 'Close message' }));
    expect(app.notices.notices).toEqual([]);
    await vi.waitFor(() => expect(cancel).toHaveFocus()); // W00.7: back where it was, not on the page's body
    await user.keyboard('{Escape}');
    expect(await answer).toBe(false);
    expect(screen.queryByRole('alertdialog')).toBeNull();
  });

  it.each(['question', 'dialog'] as const)('W00.7, Q-UX-1: a click on the text of a notice leaves the focus in the open '
    + '%s, and Escape closes it at once; the notice can still be dismissed by mouse and keyboard', async (kind) => {
    const { app, user } = await withNotice();
    app.notices.show(textKey('web.record.gone.text'));
    const closed = vi.fn();
    if (kind === 'question') {
      void confirm({ title: textKey('web.record.gone.title'), message: textKey('web.record.gone.text'),
        confirm: textKey('web.record.gone.back'), cancel: textKey('web.confirm.cancel') }).then(closed);
    } else {
      render(UiDialog, { props: { open: true, title: 'New unit', closeLabel: 'Close', onClose: closed },
        slots: { default: () => h('input', { 'aria-label': 'Name' }) },
        global: { plugins: [{ install: installUiKit }] } });
    }
    const modal = await screen.findByRole(kind === 'question' ? 'alertdialog' : 'dialog');
    await vi.waitFor(() => expect(modal).toContainElement(document.activeElement as HTMLElement));
    const inside = document.activeElement;
    await user.click(screen.getByText(MESSAGE));
    expect(inside).toHaveFocus();

    const close = screen.getAllByRole('button', { name: 'Close message' })[0] as HTMLElement;
    await user.pointer({ keys: '[MouseLeft>]', target: close });
    expect(close).toHaveFocus(); // its press is not prevented
    await user.pointer({ keys: '[/MouseLeft]', target: close });
    await vi.waitFor(() => expect(inside).toHaveFocus());
    screen.getByRole('button', { name: 'Close message' }).focus();
    await user.keyboard('{Enter}');
    expect(app.notices.notices).toEqual([]);
    await vi.waitFor(() => expect(inside).toHaveFocus());
    expect(closed).not.toHaveBeenCalled();
    await user.keyboard('{Escape}');
    await vi.waitFor(() => expect(closed).toHaveBeenCalledTimes(1));
    if (kind === 'question') {
      expect(closed).toHaveBeenCalledWith(false);
    }
  });

  it('W00.7, Q-UX-1: without an open modal the text of a notice can be pressed as any other, to mark it', async () => {
    await withNotice();
    const press = new MouseEvent('mousedown', { bubbles: true, cancelable: true });
    screen.getByText(MESSAGE).dispatchEvent(press);
    expect(press.defaultPrevented).toBe(false);
  });

  it('W00, M1-W0b (N2) Q-UX-1: dismissing a notice without a modal returns the focus to where it was, else to the '
    + 'heading of the page', async () => {
    const { app, user } = await withNotice();
    await user.click(screen.getByRole('button', { name: 'Close message' }));
    expect(app.notices.notices).toEqual([]);
    await vi.waitFor(() => expect(screen.getByRole('heading', { level: 1 })).toHaveFocus());

    app.notices.show(textKey('web.record.gone.text'));
    const close = await screen.findByRole('button', { name: 'Close message' });
    const menu = screen.getByRole('button', { name: /User menu/ });
    menu.focus();
    await user.click(close);
    expect(app.notices.notices).toEqual([]);
    await vi.waitFor(() => expect(menu).toHaveFocus());
  });

  it('W00: the height of the notices is reserved for dialogs and the end of the page, and freed again', async () => {
    let report: () => void = () => undefined;
    vi.stubGlobal('ResizeObserver', class {
      constructor(callback: () => void) {
        report = callback;
      }

      observe(): void {}

      disconnect(): void {}
    });
    const { app, notice } = await withNotice();
    vi.spyOn(notice, 'getBoundingClientRect').mockReturnValue(new DOMRect(0, 600, 400, 96.2));
    report();
    expect(document.documentElement.style.getPropertyValue(NOTICE_AREA_HEIGHT)).toBe('97px');
    app.view.unmount();
    expect(document.documentElement.style.getPropertyValue(NOTICE_AREA_HEIGHT)).toBe('');
  });

  it('W00.7: a notice that something went well looks different from a failure and does not interrupt; a failure is the default', async () => {
    await renderApp('/', { user: testUser() });
    showPageNotice({ key: textKey('web.products.bulk.import.left.done'), args: [] }, 'information');
    showPageNotice({ key: textKey('web.products.bulk.import.left.nothing'), args: [] });
    const good = (await screen.findByText('The CSV file of products was imported.')).closest('[role]');
    const bad = screen.getByText(/^The CSV file of products was not imported/).closest('[role]');
    expect([good?.getAttribute('role'), bad?.getAttribute('role')]).toEqual(['status', 'alert']);
    expect(good?.className).not.toBe(bad?.className);
    clearPageNotices();
  });
});
