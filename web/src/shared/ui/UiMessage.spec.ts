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

describe('a message the page takes away while it has the focus (Q-UX-1, W05.1)', () => {
  /** `part`: what goes, the message alone or the whole part of the page around it. */
  function renderReplaced(part: 'message' | 'page', home = false) {
    const shown = ref(true);
    render(defineComponent(() => () => h('main', [h('h1', 'Page'), h('button', 'Row'), part === 'page' && !shown.value ? []
      : h('div', [h('section', { 'aria-label': 'Panel', ...(home ? { 'data-focus-home': '', tabindex: '-1' } : {}) }, shown.value ? [h(UiMessage, { key: 'refused', dismissLabel: 'Close' }, () => 'Refused.')] : [h(UiMessage, { key: 'waiting' }, () => 'Waiting.')])])])),
    { global: { plugins: [{ install: installUiKit }] } });
    return async () => {
      shown.value = false;
      await settle();
      expect(screen.queryByText('Refused.')).toBeNull();
    };
  }

  it('Q-UX-1: the focus goes to the part of the page around it, else to the heading; never to the body', async () => {
    const replace = renderReplaced('message', true);
    screen.getByRole('button', { name: 'Close' }).focus();
    await replace();
    expect(screen.getByRole('region', { name: 'Panel' })).toHaveFocus();
    document.body.innerHTML = '';
    const other = renderReplaced('message');
    screen.getByRole('button', { name: 'Close' }).focus();
    await other();
    expect(screen.getByRole('heading', { name: 'Page' })).toHaveFocus();
  });

  it.each([['stays', false], ['goes as a whole', true]])('Q-UX-1: directly in the content of a page that %s', async (_name, pageGoes) => {
    const shown = ref(true);
    render(defineComponent(() => () => h('main', shown.value
      ? [h('h1', { key: 1 }, 'Page'), h(UiMessage, { key: 'refused', dismissLabel: 'Close' }, () => 'Refused.')]
      : [h('h1', { key: pageGoes ? 2 : 1 }, 'Page')])), { global: { plugins: [{ install: installUiKit }] } });
    screen.getByRole('button', { name: 'Close' }).focus();
    shown.value = false;
    await settle();
    expect(screen.queryByText('Refused.')).toBeNull();
    expect(pageGoes ? document.body : screen.getByRole('heading', { name: 'Page' })).toHaveFocus();
  });

  it('Q-UX-1: a focus elsewhere stays, and a page that goes as a whole is left to whoever swaps it', async () => {
    const replace = renderReplaced('message');
    screen.getByRole('button', { name: 'Row' }).focus();
    await replace();
    expect(screen.getByRole('button', { name: 'Row' })).toHaveFocus();
    document.body.innerHTML = '';
    const swap = renderReplaced('page');
    screen.getByRole('button', { name: 'Close' }).focus();
    await swap();
    expect(document.body).toHaveFocus();
  });
});
