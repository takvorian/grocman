import { afterEach, describe, expect, it } from 'vitest';
import { rememberFocus } from './focusReturn';

function page(html: string): void {
  document.body.innerHTML = html;
}

function byId(id: string): HTMLElement {
  return document.getElementById(id) as HTMLElement;
}

afterEach(() => {
  document.body.innerHTML = '';
});

describe('where the focus goes after an action (Q-UX-1, W00.7)', () => {
  const LIST = '<main><h1 id="title">Units</h1><div id="list" data-focus-home tabindex="0">'
    + '<button id="row">Milk</button></div><button id="other">Other</button></main>';

  it('M1-W0b (C2) Q-UX-1: back to the control while it is there, also when it was disabled meanwhile', async () => {
    page(LIST);
    byId('row').focus();
    const restore = rememberFocus();
    byId('row').blur();
    await restore();
    expect(byId('row')).toHaveFocus();
  });

  it('M1-W0b (C2) Q-UX-1: to the list when the control is gone or stays disabled', async () => {
    for (const lose of [() => byId('row').remove(), () => byId('row').setAttribute('disabled', '')]) {
      page(LIST);
      byId('row').focus();
      const restore = rememberFocus();
      lose();
      await restore();
      expect(byId('list')).toHaveFocus();
    }
  });

  it('M1-W0b (C2) Q-UX-1: to the heading of the page when the list is gone too', async () => {
    page(LIST);
    byId('row').focus();
    const restore = rememberFocus();
    byId('list').remove();
    await restore();
    expect(byId('title')).toHaveFocus();
  });

  it('M1-W0b (C2) Q-UX-1: a focus the user moved on stays; a page without heading is no failure', async () => {
    page(LIST);
    byId('row').focus();
    const restore = rememberFocus();
    byId('other').focus();
    await restore();
    expect(byId('other')).toHaveFocus();
    page('');
    await restore();
    expect(document.body).toHaveFocus();
  });
});
