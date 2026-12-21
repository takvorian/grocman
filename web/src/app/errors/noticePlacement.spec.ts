import { screen } from '@testing-library/vue';
import userEvent from '@testing-library/user-event';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { renderApp } from '@/test/app';
import { testUser } from '@/test/fakeServer';
import { confirm } from '@/shared/composables/confirmation';
import { textKey } from '@/shared/i18n';
import { LAYER, NOTICE_AREA_HEIGHT } from '@/shared/ui';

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
  const notice = (await screen.findByText(MESSAGE)).closest('[style]') ?? document.body;
  return { app, notice, user: userEvent.setup() };
}

describe('placement of the notices (W00, H6)', () => {
  afterEach(() => {
    vi.unstubAllGlobals();
  });

  it('W00: a notice is outside the header and below the user menu, the drawer and dialogs', async () => {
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
    expect(zIndexOf(drawer)).toBeGreaterThan(zIndexOf(notice));
  });

  it('W00: a dialog opened while a notice is shown lies above it and leaves it announced and dismissable', async () => {
    const { app, notice, user } = await withNotice();
    void confirm({ title: textKey('web.record.gone.title'), message: textKey('web.record.gone.text'),
      confirm: textKey('web.record.gone.back'), cancel: textKey('web.confirm.cancel') });
    expect(zIndexOf(await screen.findByRole('alertdialog'))).toBeGreaterThan(zIndexOf(notice));
    expect(notice.closest('[inert]')).toBeNull();
    expect(document.querySelector('.app-header')?.closest('[inert]')).not.toBeNull(); // the page behind is inert
    await user.click(screen.getByRole('button', { name: 'Close message' }));
    expect(app.notices.notices).toEqual([]);
    expect(screen.getByRole('alertdialog')).toBeInTheDocument();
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
});
