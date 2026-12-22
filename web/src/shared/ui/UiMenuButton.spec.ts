import { cleanup, render, screen } from '@testing-library/vue';
import { settle } from '@/test/app';
import userEvent from '@testing-library/user-event';
import { describe, expect, it, vi } from 'vitest';
import { installUiKit } from './install';
import type { MenuEntry } from './menu';
import UiMenuButton from './UiMenuButton.vue';

/** Opening and choosing are tested through the pages that use it (keys, lists); here only what it adds. */
function renderMenu(disabled: boolean) {
  const select = vi.fn();
  const entries: MenuEntry[] = [{ kind: 'action', id: 'edit', label: 'Edit', select }];
  render(UiMenuButton, { props: { id: 'menu', label: 'Actions', entries, disabled },
    global: { plugins: [{ install: installUiKit }] } });
  return { select, user: userEvent.setup() };
}

describe('menu button (W00.6, shared)', () => {
  it('W00.6: disabled, the button says so and opens nothing', async () => {
    const { user } = renderMenu(true);
    const button = screen.getByRole('button', { name: 'Actions' });
    expect(button).toBeDisabled();
    await user.click(button);
    expect(screen.queryByRole('menu')).toBeNull();
    expect(button).toHaveAttribute('aria-expanded', 'false');
  });

  it('M1-W0b (C3) W00.6: a click before the menu has loaded opens it once it is there; a second click takes it back',
    async () => {
      const { user } = renderMenu(false); // a new instance: its menu is loaded asynchronously, also from the cache
      const button = screen.getByRole('button', { name: 'Actions' });
      button.click();
      expect(document.querySelector('.p-menu')).toBeNull();
      expect(await screen.findByRole('menuitem', { name: 'Edit' })).toBeInTheDocument();
      await user.keyboard('{Escape}');
      cleanup();

      renderMenu(false);
      const again = screen.getByRole('button', { name: 'Actions' });
      again.click();
      again.click();
      await settle();
      expect(screen.queryByRole('menuitem')).toBeNull();
      await user.click(again); // loaded now: an ordinary click
      expect(await screen.findByRole('menuitem', { name: 'Edit' })).toBeInTheDocument();
    });

  it('W00.6: enabled by default', () => {
    renderMenu(false);
    expect(screen.getByRole('button', { name: 'Actions' })).toBeEnabled();
  });
});
