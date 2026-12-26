import { screen } from '@testing-library/vue';
import userEvent from '@testing-library/user-event';
import { describe, expect, it, vi } from 'vitest';
import { confirm } from '@/shared/composables/confirmation';
import { textKey } from '@/shared/i18n';
import { renderApp, settle } from '@/test/app';
import { testUser } from '@/test/fakeServer';

describe('an open question (W00.7, Q-UX-1)', () => {
  it('W00.7, Q-UX-1: a click beside it answers nothing and leaves the focus in it; Escape answers "cancel" at once', async () => {
    await renderApp('/', { user: testUser() });
    const user = userEvent.setup({ delay: null });
    const answered = vi.fn();
    void confirm({ title: textKey('web.form.unsavedTitle'), message: textKey('web.form.unsavedMessage'),
      confirm: textKey('web.form.discard'), cancel: textKey('web.form.keepEditing') }).then(answered);
    const question = await screen.findByRole('alertdialog', { name: 'Discard changes?' });
    await settle();
    expect(question).toContainElement(document.activeElement as HTMLElement);
    await user.click(document.querySelector('.ui-dialog__mask') as Element);
    await settle();
    expect(answered).not.toHaveBeenCalled();
    expect(question).toContainElement(document.activeElement as HTMLElement);
    await user.keyboard('{Escape}');
    await settle();
    expect(answered).toHaveBeenCalledWith(false);
    expect(question).not.toBeInTheDocument();
  });
});
