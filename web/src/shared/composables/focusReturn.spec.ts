import { afterEach, describe, expect, it, vi } from 'vitest';
import { effectScope, nextTick, ref } from 'vue';
import { keepingFocus, rememberFocus, returnFocusWhenDisabled } from './focusReturn';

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

  it.each([{ at: 'row', then: 'list' }, { at: 'other', then: 'other' }])('Q-UX-1: a control disabled by an answer gives its focus to the list around it; one elsewhere ($at) stays', async ({ at, then }) => {
    page(LIST);
    const disabled = ref(false);
    const scope = effectScope();
    scope.run(() => returnFocusWhenDisabled(() => byId('row'), () => disabled.value));
    byId(at).focus();
    disabled.value = true;
    byId('row').setAttribute('disabled', '');
    await nextTick();
    await nextTick();
    expect(byId(then)).toHaveFocus();
    scope.stop();
  });

  it('Q-UX-1: a control disabled while nothing has the focus takes it nowhere: the user has clicked on the page', async () => {
    page(LIST);
    const disabled = ref(false);
    const scope = effectScope();
    scope.run(() => returnFocusWhenDisabled(() => byId('row'), () => disabled.value));
    disabled.value = true;
    await nextTick();
    await nextTick();
    expect(document.body).toHaveFocus();
    scope.stop();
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

  const DIALOG = '<main><h1>Units</h1><input id="field"><button id="save">Save</button>'
    + '<div id="message" tabindex="-1">Refused.</div></main>';

  /** As a save does: the pressed button is disabled while it runs (the test setup then takes the focus from it). */
  async function save(): Promise<void> {
    byId('save').setAttribute('disabled', '');
    await Promise.resolve();
    await Promise.resolve();
    expect(document.body).toHaveFocus();
    byId('save').removeAttribute('disabled');
  }

  it('M1-W0b (C2) Q-UX-1: after an action the focus is on its button again, after a refusal on the message', async () => {
    page(DIALOG);
    byId('save').focus();
    await keepingFocus(save, () => undefined);
    expect(byId('save')).toHaveFocus();
    await keepingFocus(save, () => 'message');
    expect(byId('message')).toHaveFocus();
  });

  it('M1-W0b (C2) Q-UX-1: also when the action fails; without its message element the button has the focus', async () => {
    page(DIALOG);
    byId('save').focus();
    await expect(keepingFocus(async () => {
      await save();
      throw new Error('failed');
    }, () => 'missing')).rejects.toThrow('failed');
    expect(byId('save')).toHaveFocus();
  });

  it('M1-W0b (C2) Q-UX-1: a refusal takes the focus from no field', async () => {
    page(DIALOG);
    byId('field').focus();
    await keepingFocus(() => Promise.resolve(), () => 'message');
    expect(byId('field')).toHaveFocus();
  });

  it('M1-W0b (N4) Q-UX-1: the way back to the control or its list does not scroll; a refusal comes into view', async () => {
    const focus = vi.spyOn(HTMLElement.prototype, 'focus');
    const lastCall = () => [focus.mock.contexts.at(-1), focus.mock.calls.at(-1)?.[0]];
    page(DIALOG);
    byId('save').focus();
    await keepingFocus(save);
    expect(lastCall()).toEqual([byId('save'), { preventScroll: true }]);
    await keepingFocus(save, () => 'message');
    expect(lastCall()).toEqual([byId('message'), undefined]);
    page(LIST);
    byId('row').focus();
    const restore = rememberFocus();
    byId('row').remove();
    await restore();
    expect(lastCall()).toEqual([byId('list'), { preventScroll: true }]);
    focus.mockRestore();
  });

  it('M1-W0b (N8) Q-UX-1: a refusal answered before the browser took the focus from the button moves it to the message',
    async () => {
      page(DIALOG);
      byId('save').focus();
      await keepingFocus(() => Promise.resolve(), () => 'message');
      expect(byId('message')).toHaveFocus();
    });
});
