import { render, screen } from '@testing-library/vue';
import userEvent from '@testing-library/user-event';
import { describe, expect, it, vi } from 'vitest';
import { h, nextTick } from 'vue';
import { installUiKit } from './install';
import UiDialog from './UiDialog.vue';

describe('a click beside a dialog (W00.7, Q-UX-1)', () => {
  it.each(['dialog', 'alertdialog'] as const)(
    'W00.7, Q-UX-1: %s: a click beside it leaves it open and the focus in it; Escape closes at once',
    async (role) => {
      const close = vi.fn();
      const user = userEvent.setup();
      render(UiDialog, { props: { open: true, title: 'New unit', closeLabel: 'Close', role, onClose: close },
        slots: { default: () => h('input', { 'aria-label': 'Name' }) },
        global: { plugins: [{ install: installUiKit }] } });
      await nextTick();
      const field = screen.getByRole('textbox', { name: 'Name' });
      expect(field).toHaveFocus();
      await user.click(document.querySelector('.ui-dialog__mask') as Element);
      expect(field).toHaveFocus();
      expect(close).not.toHaveBeenCalled();
      await user.keyboard('{Escape}');
      expect(close).toHaveBeenCalledTimes(1);
    });
});
