import { render, screen } from '@testing-library/vue';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';
import { defineComponent, h, ref } from 'vue';
import { settle } from '@/test/app';
import { installUiKit } from './install';
import UiMessage from './UiMessage.vue';

/** A page with a control and a message, the message inside a list or panel (`home`) or not. */
function renderPage(home: boolean) {
  render(defineComponent(() => {
    const shown = ref(true);
    return () => h('main', [h('h1', 'Page'), h('button', 'Row'),
      h('section', { 'aria-label': 'Panel', ...(home ? { 'data-focus-home': '', tabindex: '-1' } : {}) }, shown.value
        ? [h(UiMessage, { dismissLabel: 'Close', onDismiss: () => {
          shown.value = false;
        } }, () => 'Refused.')] : [])]);
  }), { global: { plugins: [{ install: installUiKit }] } });
  return userEvent.setup();
}

async function close(user: ReturnType<typeof userEvent.setup>): Promise<void> {
  await user.click(screen.getByRole('button', { name: 'Close' }));
  await settle();
  expect(screen.queryByText('Refused.')).toBeNull();
}

describe('closing a message (W00.7, Q-UX-1)', () => {
  it('M1-W0b (N2) Q-UX-1: the focus returns to the control the user came from', async () => {
    const user = renderPage(true);
    screen.getByRole('button', { name: 'Row' }).focus();
    await close(user);
    expect(screen.getByRole('button', { name: 'Row' })).toHaveFocus();
  });

  it('M1-W0b (N2) Q-UX-1: else to the list or panel around the message, else to the heading of the page', async () => {
    const user = renderPage(true);
    await close(user);
    expect(screen.getByRole('region', { name: 'Panel' })).toHaveFocus();
    document.body.innerHTML = '';
    const other = renderPage(false);
    await close(other);
    expect(screen.getByRole('heading', { name: 'Page' })).toHaveFocus();
  });
});
