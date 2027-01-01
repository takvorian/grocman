import { render, screen, within } from '@testing-library/vue';
import userEvent from '@testing-library/user-event';
import { describe, expect, it, vi } from 'vitest';
import { computed, defineComponent, h, nextTick, ref } from 'vue';
import { defineFeature } from '@/app/features/feature';
import { FEATURES } from '@/app/features/registry';
import { renderApp, setUpApp, settle, withSetup, type AppOptions } from '@/test/app';
import { onPage, pageBecomes, routeIs } from '@/test/events';
import { demoFeature } from '@/test/demo/demoFeature';
import {
  DEMO_PATH, demoItem, installDemoServer, TAKEN_NAME, UNSHOWN_FIELD_TRIGGER, type DemoItem,
} from '@/test/demo/demoServer';
import { api, ApiError, call } from '@/api';
import { appI18n, textKey } from '@/shared/i18n';
import { installUiKit, UiTextField } from '@/shared/ui';
import FormActions from './FormActions.vue';
import FormStatus from './FormStatus.vue';
import { hasUnsavedChanges } from './unsavedChanges';
import { useForm } from './useForm';
import { required } from './validators';
import { RELEASE_WITHOUT_CLICK_MS } from './pointerInteraction';
import { jsonResponse, problemResponse, testUser } from '@/test/fakeServer';
import { simulateKeys } from '@/test/products/scannerKeys';

const keys = simulateKeys();

const ITEM_PATH = `${DEMO_PATH}/7`;

async function renderEdit(options: AppOptions & { item?: DemoItem } = {}) {
  const items = [options.item ?? demoItem(7, { name: 'Butter', quantity: 1234.5, note: 'old' })];
  const app = await renderApp('/demo/7', {
    user: testUser(), features: [...FEATURES, demoFeature], ...options,
    before: (server) => {
      installDemoServer(server, items);
      options.before?.(server);
    },
  });
  await pageBecomes(() => expect(screen.getByRole('textbox', { name: /^(Name)$/ })).toHaveValue(items[0]?.name));
  return { ...app, items, user: userEvent.setup() };
}

function field(name: string | RegExp): HTMLElement {
  return screen.getByRole('textbox', { name });
}

async function lastPatch(server: { requestsTo(method: string, path: string): Request[] }): Promise<unknown> {
  const request = server.requestsTo('PATCH', ITEM_PATH).at(-1);
  return request === undefined ? undefined : request.clone().json();
}

/** Holds the answers to PATCH of the demo item until `answer(response)`: a save under way. */
function holdSave(server: Parameters<NonNullable<AppOptions['before']>>[0]): { answer: (response: Response) => void } {
  let answer: (response: Response) => void = () => undefined;
  server.on('PATCH', ITEM_PATH, () => new Promise<Response>((resolve) => {
    answer = resolve;
  }));
  return { answer: (response) => answer(response) };
}

describe('form building block (W00.7)', () => {
  it('W00.7: a field is checked when it is left; the error is at the field and goes away once it is right',
    async () => {
      const { user } = await renderEdit();
      await user.clear(field('Name'));
      expect(screen.queryByText('Please fill in this field.')).toBeNull(); // not while typing
      await user.tab();
      expect(await screen.findByText('Please fill in this field.')).toBeInTheDocument();
      expect(field('Name')).toHaveAttribute('aria-invalid', 'true');
      expect(field('Name')).toHaveAccessibleDescription('Please fill in this field.');
      await user.type(field('Name'), 'B');
      expect(screen.queryByText('Please fill in this field.')).toBeNull();
      expect(field('Name')).not.toHaveAttribute('aria-invalid');
    });

  /** Whether the message was on the page when the element got its click (the click lands before anything moves). */
  function messageAtClick(element: HTMLElement, message: string): { shown: boolean | undefined } {
    const seen: { shown: boolean | undefined } = { shown: undefined };
    element.addEventListener('click', () => {
      seen.shown = screen.queryByText(message) !== null;
    });
    return seen;
  }

  it('M1-W0 (2) W00.7: leaving a field by pressing the mouse elsewhere shows its message only after the click',
    async () => {
      const { user } = await renderEdit();
      await user.clear(field('Name'));
      const active = screen.getByRole('checkbox', { name: 'Active' });
      const atClick = messageAtClick(active, 'Please fill in this field.');
      await user.pointer({ keys: '[MouseLeft>]', target: active });
      expect(field('Name')).not.toHaveFocus();
      await settle();
      expect(screen.queryByText('Please fill in this field.')).toBeNull(); // the press has not become a click yet
      await user.pointer({ keys: '[/MouseLeft]', target: active });
      expect(atClick.shown).toBe(false);
      expect(active).toBeChecked(); // the click reached the check box
      expect(await screen.findByText('Please fill in this field.')).toBeInTheDocument();
    });

  it('M1-W0 (2) W00.7: a tap behaves the same; a press that ends without a click shows the message a moment later',
    async () => {
      const { user } = await renderEdit();
      await user.clear(field('Name'));
      const active = screen.getByRole('checkbox', { name: 'Active' });
      const atClick = messageAtClick(active, 'Please fill in this field.');
      await user.pointer([{ keys: '[TouchA>]', target: active }, { keys: '[/TouchA]', target: active }]);
      expect(atClick.shown).toBe(false);
      expect(await screen.findByText('Please fill in this field.')).toBeInTheDocument();

      await user.type(field('Name'), 'B');
      await user.clear(field('Name'));
      vi.useFakeTimers({ toFake: ['setTimeout', 'clearTimeout'] });
      try {
        field('Name').dispatchEvent(new PointerEvent('pointerdown', { bubbles: true }));
        field('Name').blur(); // e.g. the window lost the focus during a drag
        field('Name').dispatchEvent(new PointerEvent('pointerup', { bubbles: true }));
        vi.advanceTimersByTime(RELEASE_WITHOUT_CLICK_MS - 1);
        await nextTick();
        expect(screen.queryByText('Please fill in this field.')).toBeNull();
        vi.advanceTimersByTime(1);
      } finally {
        vi.useRealTimers();
      }
      expect(await screen.findByText('Please fill in this field.')).toBeInTheDocument();
    });

  it('M1-W0 (2) W00.7: pressing "Save" after leaving a field saves with one click and shows nothing before it',
    async () => {
      const { user, server } = await renderEdit();
      await user.clear(field('Note'));
      await user.type(field('Note'), 'new');
      await user.clear(field('Name'));
      const save = screen.getByRole('button', { name: 'Save' });
      const atClick = messageAtClick(save, 'Please fill in this field.');
      await user.click(save);
      expect(atClick.shown).toBe(false);
      expect(field('Name')).toHaveFocus(); // the save ran on this click: it checked the form and focused the field
      expect(screen.getByText('Please correct the marked fields.')).toBeInTheDocument();
      await user.type(field('Name'), 'Milk');
      await user.click(save);
      await vi.waitFor(() => expect(server.requestsTo('PATCH', ITEM_PATH)).toHaveLength(1));
    });

  it('W00.7: on save every field is checked and the first invalid one gets the focus; nothing is sent',
    async () => {
      const { user, server } = await renderEdit();
      await user.clear(field('Quantity'));
      await user.type(field('Quantity'), 'abc');
      await user.clear(field('Amount 2'));
      await user.clear(field('Name'));
      await user.type(field('Name'), 'x'.repeat(41));
      await user.click(screen.getByRole('button', { name: 'Save' }));
      expect(field('Name')).toHaveFocus();
      expect(field('Name')).toHaveAccessibleDescription('At most 40 characters are allowed.');
      expect(field('Quantity')).toHaveAccessibleDescription('Please enter a number, for example 1,234.5.');
      expect(field('Amount 2')).toHaveAccessibleDescription('Please fill in this field.');
      expect(screen.getByText('Please correct the marked fields.')).toBeInTheDocument();
      expect(server.requestsTo('PATCH', ITEM_PATH)).toHaveLength(0);
    });

  it('W00.7: PATCH sends only the changed fields with the version; a cleared field is null', async () => {
    const { user, server, router } = await renderEdit();
    await user.clear(field('Note'));
    await user.clear(field('Quantity'));
    await user.type(field('Quantity'), '1,234.5678');
    await user.click(screen.getByRole('button', { name: 'Save' }));
    await routeIs(router, (route) => expect(route.name).toBe('demoList'));
    expect(await lastPatch(server)).toEqual({ note: null, quantity: 1234.5678, version: 0 });
  });

  it('W00.7: decimal input follows the language: German 1.234,5 is 1234.5; more decimals are an error, not cut',
    async () => {
      const { user, server } = await renderEdit({ user: testUser({ language: 'de' }) });
      expect(screen.getByRole('textbox', { name: 'Menge' })).toHaveValue('1234,5');
      const quantity = screen.getByRole('textbox', { name: 'Menge' });
      await user.clear(quantity);
      await user.type(quantity, '1.5');
      await user.tab();
      expect(quantity).toHaveAccessibleDescription('Bitte geben Sie eine Zahl ein, zum Beispiel 1.234,5.');
      await user.clear(quantity);
      await user.type(quantity, '2,12345');
      await user.tab();
      expect(quantity).toHaveAccessibleDescription('Erlaubt sind höchstens 4 Nachkommastellen.');
      await user.clear(quantity);
      await user.type(quantity, '1.234,50');
      expect(screen.queryByRole('button', { name: 'Speichern' })).toBeInTheDocument();
      await user.clear(quantity);
      await user.type(quantity, '1 234,75'); // a space is no group separator in German
      await user.tab();
      expect(quantity).toHaveAccessibleDescription('Bitte geben Sie eine Zahl ein, zum Beispiel 1.234,5.');
      await user.clear(quantity);
      await user.type(quantity, '1.234,750');
      await user.click(screen.getByRole('button', { name: 'Speichern' }));
      await vi.waitFor(() => expect(server.requestsTo('PATCH', ITEM_PATH)).toHaveLength(1));
      expect(await lastPatch(server)).toEqual({ quantity: 1234.75, version: 0 });
    });

  it('W00.7: server field errors appear at their fields, nested ones too, and go away when the field changes',
    async () => {
      const { user } = await renderEdit();
      await user.clear(field('Name'));
      await user.type(field('Name'), TAKEN_NAME);
      await user.clear(field('Amount 2'));
      await user.type(field('Amount 2'), '-1');
      await user.click(screen.getByRole('button', { name: 'Save' }));
      expect(await screen.findByText('This name is already taken.')).toBeInTheDocument();
      expect(field('Amount 2')).toHaveAccessibleDescription('Must not be negative.');
      expect(field('Name')).toHaveFocus();
      expect(screen.getByText('Please correct the marked fields.')).toBeInTheDocument();
      await user.type(field('Name'), 's');
      expect(screen.queryByText('This name is already taken.')).toBeNull();
      expect(field('Amount 2')).toHaveAttribute('aria-invalid', 'true');
    });

  it('W00.7: an error of a field the form does not show, and other failures, are the form\'s message', async () => {
    const { user, server } = await renderEdit();
    await user.clear(field('Note'));
    await user.type(field('Note'), UNSHOWN_FIELD_TRIGGER);
    await user.click(screen.getByRole('button', { name: 'Save' }));
    expect(await screen.findByText('The internal code is invalid.')).toBeInTheDocument();
    server.on('PATCH', ITEM_PATH, () => new Response('<html>proxy</html>', { status: 502 }));
    await user.type(field('Note'), 'x');
    await user.click(screen.getByRole('button', { name: 'Save' }));
    expect(await screen.findByText('The server could not process this. Your input is kept; please try again.')).toBeInTheDocument();
    server.on('PATCH', ITEM_PATH, () => jsonResponse({ type: 'about:blank', status: 422, code: 'RULE', detail:
      'Not possible now.', instance: '/x' }, { status: 422, headers: { 'Content-Type': 'application/problem+json' } }));
    await user.click(screen.getByRole('button', { name: 'Save' }));
    expect(await screen.findByText('Not possible now.')).toBeInTheDocument();
    server.on('PATCH', ITEM_PATH, () => Promise.reject(new TypeError('offline')));
    await user.click(screen.getByRole('button', { name: 'Save' }));
    expect(await screen.findByText('The server cannot be reached. Your input is kept; please try again.'))
      .toBeInTheDocument();
    expect(field('Note')).toHaveValue(`${UNSHOWN_FIELD_TRIGGER}x`);
  });

  it('M1-W0 (6) Q-I18N-3: after a language switch the server\'s reason is replaced by "save again"',
    async () => {
      const { user, server } = await renderEdit();
      server.on('PATCH', ITEM_PATH, () => problemResponse(422, 'RULE', 'Not possible now.'));
      await user.type(field('Note'), 'x');
      await user.click(screen.getByRole('button', { name: 'Save' }));
      expect(await screen.findByText('Not possible now.')).toBeInTheDocument();
      server.on('PATCH', '/api/v1/me', async (request) => jsonResponse({ ...server.user,
        language: (await request.json() as { language: string }).language, version: 1 }));
      await user.click(screen.getByRole('radio', { name: 'Deutsch' }));
      expect(await screen.findByText('Die Begründung des Servers liegt in dieser Sprache nicht vor. Bitte speichern '
        + 'Sie erneut, um sie zu sehen.')).toBeInTheDocument();
      expect(screen.queryByText('Not possible now.')).toBeNull();
      await user.click(screen.getByRole('radio', { name: 'English' }));
      expect(await screen.findByText('Not possible now.')).toBeInTheDocument(); // back in the answer's language
    });

  it('M1-W0 (6) Q-I18N-3: a switch while the save runs: field and form messages are in the language it was sent in',
    async () => {
      const { user, server } = await renderEdit();
      const held = holdSave(server);
      await user.type(field('Name'), '!');
      await user.click(screen.getByRole('button', { name: 'Save' }));
      await vi.waitFor(() => expect(server.requestsTo('PATCH', ITEM_PATH)).toHaveLength(1));
      server.on('PATCH', '/api/v1/me', async (request) => jsonResponse({ ...server.user,
        language: (await request.json() as { language: string }).language, version: (server.user?.version ?? 0) + 1 }));
      await user.click(screen.getByRole('radio', { name: 'Deutsch' }));
      await vi.waitFor(() => expect(document.documentElement.lang).toBe('de'));
      held.answer(problemResponse(400, 'VALIDATION_FAILED', 'Invalid input.', { errors: [
        { field: 'name', code: 'X', message: 'An English field message.' },
        { field: 'internal', code: 'X', message: 'An English form message.' }] }));
      await vi.waitFor(() => expect(field('Name'))
        .toHaveAccessibleDescription('Bitte prüfen Sie diese Eingabe und speichern Sie erneut.'));
      expect(screen.getByText(/^Die Begründung des Servers liegt in dieser Sprache nicht vor\./)).toBeInTheDocument();
      expect(screen.queryByText(/An English/)).toBeNull();
      await user.click(screen.getByRole('radio', { name: 'English' }));
      await vi.waitFor(() => expect(field('Name')).toHaveAccessibleDescription('An English field message.'));
      expect(screen.getByText('An English form message.')).toBeInTheDocument();
    });

  it('W00.7: 409 says that someone else changed it; "reload" shows the current state, never overwrites', async () => {
    const { user, server, items } = await renderEdit();
    Object.assign(items[0] as DemoItem, { name: 'Butter (changed elsewhere)', version: 4 });
    await user.clear(field('Name'));
    await user.type(field('Name'), 'Mine');
    await user.click(screen.getByRole('button', { name: 'Save' }));
    expect(await screen.findByText(/Someone else has changed this entry in the meantime/)).toBeInTheDocument();
    expect(items[0]?.name).toBe('Butter (changed elsewhere)');
    await user.click(screen.getByRole('button', { name: 'Reload' }));
    await vi.waitFor(() => expect(field('Name')).toHaveValue('Butter (changed elsewhere)'));
    expect(screen.queryByText(/Someone else/)).toBeNull();
    await user.type(field('Name'), '!');
    await user.click(screen.getByRole('button', { name: 'Save' }));
    await vi.waitFor(() => expect(items[0]?.name).toBe('Butter (changed elsewhere)!'));
    expect(await lastPatch(server)).toEqual({ name: 'Butter (changed elsewhere)!', version: 4 });
  });

  it('W00.7: a running save shows itself and a second click sends nothing', async () => {
    let release: (() => void) | undefined;
    const { user, server, items } = await renderEdit();
    server.on('PATCH', ITEM_PATH, async () => {
      await new Promise<void>((resolve) => {
        release = resolve;
      });
      return jsonResponse({ ...items[0], name: 'Saved', version: 1 });
    });
    await user.type(field('Name'), '!');
    const save = screen.getByRole('button', { name: 'Save' });
    await user.click(save);
    await user.click(save);
    expect(save).toHaveAttribute('aria-disabled', 'true');
    expect(save).toHaveFocus();
    await user.keyboard('{Enter}');
    await user.type(field('Name'), '{Enter}'); // presses the submit button of the form
    expect(server.requestsTo('PATCH', ITEM_PATH)).toHaveLength(1);
    release?.();
    await vi.waitFor(() => expect(server.requestsTo('PATCH', ITEM_PATH)).toHaveLength(1));
  });

  it('W00.7: leaving the page with changes asks; "keep editing" stays, "discard" leaves', async () => {
    const { user, router } = await renderEdit();
    await user.type(field('Name'), '!');
    await user.click(screen.getByRole('link', { name: 'Start' }));
    const question = await screen.findByRole('alertdialog', { name: 'Discard changes?' });
    expect(question).toHaveAccessibleDescription(
      'You have changes that are not saved yet. Do you want to discard them?');
    expect(within(question).getByRole('button', { name: 'Keep editing' })).toHaveFocus();
    await user.click(within(question).getByRole('button', { name: 'Keep editing' }));
    await settle();
    expect(router.currentRoute.value.name).toBe('demoEdit');
    expect(field('Name')).toHaveValue('Butter!');
    await user.click(screen.getByRole('link', { name: 'Start' }));
    await user.click(await screen.findByRole('button', { name: 'Discard changes' }));
    await routeIs(router, (route) => expect(route.name).toBe('home'));
  });

  it('M1-W0 (4) W00.7: leaving while a save is under way waits for its answer; then the clicked link wins',
    async () => {
      const { user, router, server, items } = await renderEdit();
      const held = holdSave(server);
      await user.type(field('Name'), '!');
      await user.click(screen.getByRole('button', { name: 'Save' }));
      await vi.waitFor(() => expect(server.requestsTo('PATCH', ITEM_PATH)).toHaveLength(1));
      await user.click(screen.getByRole('link', { name: 'Start' }));
      await settle();
      expect(router.currentRoute.value.name).toBe('demoEdit');
      held.answer(jsonResponse({ ...items[0], name: 'Butter!', version: 1 }));
      // the user's own navigation wins over the page's way back to the list after saving
      await routeIs(router, (route) => expect(route.name).toBe('home'));
      await settle();
      expect(router.currentRoute.value.name).toBe('home');
      expect(screen.queryByRole('alertdialog')).toBeNull();
    });

  it('M1-W0 (4) W00.7: without a click during the save the page goes on to the list as before', async () => {
    const { user, router, server, items } = await renderEdit();
    const held = holdSave(server);
    await user.type(field('Name'), '!');
    await user.click(screen.getByRole('button', { name: 'Save' }));
    await vi.waitFor(() => expect(server.requestsTo('PATCH', ITEM_PATH)).toHaveLength(1));
    held.answer(jsonResponse({ ...items[0], name: 'Butter!', version: 1 }));
    await routeIs(router, (route) => expect(route.name).toBe('demoList'));
  });

  it('M1-W0 (5) W00.7: while leaving waits for the save the page says so; a second click replaces the first',
    async () => {
      const { user, router, server, items } = await renderEdit();
      const held = holdSave(server);
      await user.type(field('Name'), '!');
      await user.click(screen.getByRole('button', { name: 'Save' }));
      await vi.waitFor(() => expect(server.requestsTo('PATCH', ITEM_PATH)).toHaveLength(1));
      const waiting = 'Saving. The page changes once the save is finished.';
      expect(screen.queryByText(waiting)).toBeNull();
      await user.click(screen.getByRole('link', { name: 'Start' }));
      expect(await screen.findByText(waiting)).toBeInTheDocument();
      // A status, read when the screen reader is idle: it reports a state and interrupts nothing.
      const notice = screen.getByText(waiting).closest('[aria-live]');
      expect(notice).toHaveAttribute('role', 'status');
      expect(notice).toHaveAttribute('aria-live', 'polite');
      expect(screen.getByRole('main')).toHaveAttribute('aria-busy', 'true');
      await user.click(screen.getByRole('link', { name: 'Keys' }));
      await settle();
      expect(screen.getAllByText(waiting)).toHaveLength(1);
      held.answer(jsonResponse({ ...items[0], name: 'Butter!', version: 1 }));
      await routeIs(router, (route) => expect(route.name).toBe('keys'));
      await settle();
      expect(router.currentRoute.value.name).toBe('keys');
      expect(screen.queryByText(waiting)).toBeNull();
      expect(screen.getByRole('main')).not.toHaveAttribute('aria-busy');
    });

  it('M1-W0 (5) W00.7: two clicks during a save that is refused ask once, for the last click', async () => {
    const { user, router, server } = await renderEdit();
    const held = holdSave(server);
    await user.type(field('Name'), '!');
    await user.click(screen.getByRole('button', { name: 'Save' }));
    await vi.waitFor(() => expect(server.requestsTo('PATCH', ITEM_PATH)).toHaveLength(1));
    await user.click(screen.getByRole('link', { name: 'Keys' }));
    await user.click(screen.getByRole('link', { name: 'Start' }));
    held.answer(problemResponse(422, 'BUSINESS_RULE_VIOLATED', 'Refused.'));
    const question = await screen.findByRole('alertdialog', { name: 'Discard changes?' });
    await user.click(within(question).getByRole('button', { name: 'Discard changes' }));
    await routeIs(router, (route) => expect(route.name).toBe('home'));
    await settle();
    expect(screen.queryByRole('alertdialog')).toBeNull();
    expect(router.currentRoute.value.name).toBe('home');
  });

  it.each([
    ['422', () => problemResponse(422, 'BUSINESS_RULE_VIOLATED', 'Refused.')],
    ['409', () => problemResponse(409, 'CONCURRENT_MODIFICATION', 'Changed elsewhere.')],
  ])('W00.7: leaving during a save that is refused (%s) asks after the answer; "keep editing" stays',
    async (_status, refusal) => {
      const { user, router, server } = await renderEdit();
      const held = holdSave(server);
      await user.type(field('Name'), '!');
      await user.click(screen.getByRole('button', { name: 'Save' }));
      await vi.waitFor(() => expect(server.requestsTo('PATCH', ITEM_PATH)).toHaveLength(1));
      await user.click(screen.getByRole('link', { name: 'Start' }));
      await settle();
      expect(screen.queryByRole('alertdialog')).toBeNull();
      held.answer(refusal());
      const question = await screen.findByRole('alertdialog', { name: 'Discard changes?' });
      await user.click(within(question).getByRole('button', { name: 'Keep editing' }));
      await settle();
      expect(router.currentRoute.value.name).toBe('demoEdit');
      expect(field('Name')).toHaveValue('Butter!');
    });

  it('W00.7: signing out while a save is under way waits for its answer and then signs out without a question',
    async () => {
      const { user, server, session, items } = await renderEdit();
      const held = holdSave(server);
      await user.type(field('Name'), '!');
      await user.click(screen.getByRole('button', { name: 'Save' }));
      await vi.waitFor(() => expect(server.requestsTo('PATCH', ITEM_PATH)).toHaveLength(1));
      await user.click(screen.getByRole('button', { name: /User menu/ }));
      await user.click(within(await screen.findByRole('menuitem', { name: 'Sign out' })).getByText('Sign out'));
      await settle();
      expect(server.requestsTo('POST', '/api/v1/auth/logout')).toHaveLength(0);
      held.answer(jsonResponse({ ...items[0], name: 'Butter!', version: 1 }));
      await vi.waitFor(() => expect(session.signedIn).toBe(false));
      expect(screen.queryByRole('alertdialog')).toBeNull();
    });

  it('W00.7: Escape answers "keep editing"; no question without changes or after a successful save', async () => {
    const { user, router } = await renderEdit();
    await user.type(field('Name'), '!');
    await user.click(screen.getByRole('link', { name: 'Start' }));
    await screen.findByRole('alertdialog');
    await user.keyboard('{Escape}');
    await vi.waitFor(() => expect(screen.queryByRole('alertdialog')).toBeNull());
    expect(router.currentRoute.value.name).toBe('demoEdit');
    await user.click(screen.getByRole('button', { name: 'Save' }));
    await routeIs(router, (route) => expect(route.name).toBe('demoList'));
    expect(screen.queryByRole('alertdialog')).toBeNull();
  });

  it('W00.7: reloading or closing the browser tab with changes asks (beforeunload), without changes not',
    async () => {
      const { user } = await renderEdit();
      const unchanged = new Event('beforeunload', { cancelable: true });
      window.dispatchEvent(unchanged);
      expect(unchanged.defaultPrevented).toBe(false);
      await user.type(field('Name'), '!');
      const changed = new Event('beforeunload', { cancelable: true });
      window.dispatchEvent(changed);
      expect(changed.defaultPrevented).toBe(true);
    });

  it('W00.7: the beforeunload listener exists only while a form has changes', async () => {
    const added = vi.spyOn(window, 'addEventListener');
    const removed = vi.spyOn(window, 'removeEventListener');
    const count = (spy: typeof added) => spy.mock.calls.filter(([type]) => type === 'beforeunload').length;
    const { user, router } = await renderEdit();
    expect(count(added)).toBe(0);
    await user.type(field('Name'), '!');
    expect(count(added)).toBe(1);
    await user.click(screen.getByRole('button', { name: 'Save' }));
    await routeIs(router, (route) => expect(route.name).toBe('demoList'));
    expect(count(removed)).toBe(1);
  });

  it('W00.7: an open question is dismissed when the session ends; the sign-in page asks nothing', async () => {
    const { user, router, server } = await renderEdit();
    await user.type(field('Name'), '!');
    await user.click(screen.getByRole('link', { name: 'Start' }));
    await screen.findByRole('alertdialog');
    server.user = null;
    server.on('GET', '/api/v1/settings', () => problemResponse(401, 'UNAUTHENTICATED', 'Please sign in.'));
    await call(api.getSettings()).catch(() => undefined);
    await routeIs(router, (route) => expect(route.name).toBe('login'));
    await settle();
    expect(screen.queryByRole('alertdialog')).toBeNull();
    expect(screen.getByRole('button', { name: 'Sign in' })).toBeInTheDocument();
  });

  it('W00.7: an open dialog locks the page scroll, a question above it too, and both give it back', async () => {
    await renderApp('/demo', { user: testUser(), features: [...FEATURES, demoFeature],
      before: (server) => installDemoServer(server, [demoItem(1)]) });
    const user = userEvent.setup();
    document.body.style.overflow = 'auto';
    await user.click(await screen.findByRole('button', { name: 'New item' }));
    await screen.findByRole('dialog');
    expect(document.body.style.overflow).toBe('hidden');
    await user.type(within(screen.getByRole('dialog')).getByRole('textbox', { name: 'Name' }), 'Bread');
    await user.keyboard('{Escape}');
    await screen.findByRole('alertdialog');
    expect(document.body.style.overflow).toBe('hidden');
    await user.click(screen.getByRole('button', { name: 'Keep editing' }));
    await vi.waitFor(() => expect(screen.queryByRole('alertdialog')).toBeNull());
    expect(document.body.style.overflow).toBe('hidden');
    await user.keyboard('{Escape}');
    await user.click(await screen.findByRole('button', { name: 'Discard changes' }));
    await vi.waitFor(() => expect(screen.queryByRole('dialog')).toBeNull());
    expect(document.body.style.overflow).toBe('auto');
  });

  it('W00.7: signing out with changes asks first; an ended session leads to sign-in without a question',
    async () => {
      const { user, router, server, session } = await renderEdit();
      await user.type(field('Name'), '!');
      await user.click(screen.getByRole('button', { name: /User menu/ }));
      await user.click(within(await screen.findByRole('menuitem', { name: 'Sign out' })).getByText('Sign out'));
      await user.click(await screen.findByRole('button', { name: 'Keep editing' }));
      await settle();
      expect(session.signedIn).toBe(true);
      expect(server.requestsTo('POST', '/api/v1/auth/logout')).toHaveLength(0);
      // the session ends on the server: the next request answers 401
      server.user = null;
      server.on('PATCH', ITEM_PATH, () => new Response(null, { status: 401 }));
      await user.click(screen.getByRole('button', { name: 'Save' }));
      await routeIs(router, (route) => expect(route.name).toBe('login'));
      expect(screen.queryByRole('alertdialog')).toBeNull();
    });

  it('W00.7: a form in a dialog asks before closing with changes; Escape and the close button are the same',
    async () => {
      const items = [demoItem(1)];
      await renderApp('/demo', { user: testUser(), features: [...FEATURES, demoFeature],
        before: (server) => installDemoServer(server, items) });
      const user = userEvent.setup();
      await user.click(await screen.findByRole('button', { name: 'New item' }));
      const dialog = await screen.findByRole('dialog', { name: 'New item' });
      expect(within(dialog).getByRole('textbox', { name: 'Name' })).toHaveFocus();
      await user.keyboard('{Escape}');
      expect(screen.queryByRole('dialog')).toBeNull(); // nothing typed: closes at once
      expect(screen.getByRole('button', { name: 'New item' })).toHaveFocus();
      await user.click(screen.getByRole('button', { name: 'New item' }));
      await user.type(within(await screen.findByRole('dialog')).getByRole('textbox', { name: 'Name' }), 'Bread');
      await user.click(within(screen.getByRole('dialog')).getByRole('button', { name: 'Close dialog' }));
      await user.click(await screen.findByRole('button', { name: 'Keep editing' }));
      expect(within(screen.getByRole('dialog')).getByRole('textbox', { name: 'Name' })).toHaveValue('Bread');
      await user.keyboard('{Escape}');
      await user.click(await screen.findByRole('button', { name: 'Discard changes' }));
      await vi.waitFor(() => expect(screen.queryByRole('dialog')).toBeNull());
      await user.click(screen.getByRole('button', { name: 'New item' }));
      const reopened = await screen.findByRole('dialog');
      expect(within(reopened).getByRole('textbox', { name: 'Name' })).toHaveValue('');
      await user.type(within(reopened).getByRole('textbox', { name: 'Name' }), 'Bread');
      await user.type(within(reopened).getByRole('textbox', { name: 'Quantity' }), '2.5');
      await user.click(within(reopened).getByRole('button', { name: 'Save' }));
      await vi.waitFor(() => expect(screen.queryByRole('dialog')).toBeNull());
      expect(items.map((item) => item.name)).toContain('Bread');
      await vi.waitFor(() => expect(screen.getAllByRole('rowheader').map((cell) => cell.textContent.trim()))
        .toContain('Bread'));
    });

  it('W00.7: a removed row is no longer checked: removing an empty required row lets the form save', async () => {
    const { user, server } = await renderEdit();
    await user.clear(field('Amount 2'));
    await user.click(screen.getByRole('button', { name: 'Remove amount 2' }));
    expect(screen.queryByRole('textbox', { name: 'Amount 2' })).toBeNull();
    await user.click(screen.getByRole('button', { name: 'Save' }));
    await vi.waitFor(() => expect(server.requestsTo('PATCH', ITEM_PATH)).toHaveLength(1));
    expect(await lastPatch(server)).toEqual({ lines: [{ amount: 1 }], version: 0 });
  });

  it('W00.7: errors move with their row when a row before them is removed', async () => {
    const { user } = await renderEdit();
    await user.clear(field('Amount 2'));
    await user.tab();
    expect(field('Amount 2')).toHaveAccessibleDescription('Please fill in this field.');
    await user.click(screen.getByRole('button', { name: 'Remove amount 1' }));
    expect(screen.queryByRole('textbox', { name: 'Amount 2' })).toBeNull();
    expect(field('Amount 1')).toHaveValue('');
    expect(field('Amount 1')).toHaveAccessibleDescription('Please fill in this field.');
  });

  it('W00.7: errors move with their row when rows are reordered', async () => {
    const { user } = await renderEdit();
    await user.clear(field('Amount 2'));
    await user.type(field('Amount 2'), 'x');
    await user.tab();
    await user.click(screen.getByRole('button', { name: 'Move amount 2 up' }));
    expect(field('Amount 1')).toHaveValue('x');
    expect(field('Amount 1')).toHaveAccessibleDescription('Please enter a number, for example 1,234.5.');
    expect(field('Amount 2')).toHaveValue('1');
    expect(field('Amount 2')).not.toHaveAttribute('aria-invalid');
  });

  it('W00.7: a server error of a field that is no longer on the page is the form\'s message', async () => {
    const { user, server } = await renderEdit();
    await user.click(screen.getByRole('button', { name: 'Remove amount 2' }));
    server.on('PATCH', ITEM_PATH, () => problemResponse(400, 'VALIDATION_FAILED', 'Invalid input.',
      { errors: [{ field: 'lines[1].amount', code: 'MIN', message: 'Must not be negative.' }] }));
    await user.click(screen.getByRole('button', { name: 'Save' }));
    expect(await screen.findByText('Must not be negative.')).toBeInTheDocument();
    expect(screen.queryByText('Please correct the marked fields.')).toBeNull();
  });

  it('W00.7: a decimal field sends every digit of DECIMAL(15,4) unchanged, groups included', async () => {
    const { user, server } = await renderEdit();
    const quantity = screen.getByRole('textbox', { name: 'Quantity' });
    await user.clear(quantity);
    await user.type(quantity, '99,999,999,999.9999');
    await user.click(screen.getByRole('button', { name: 'Save' }));
    await vi.waitFor(() => expect(server.requestsTo('PATCH', ITEM_PATH)).toHaveLength(1));
    expect(await lastPatch(server)).toEqual({ quantity: 99999999999.9999, version: 0 });
  });

  it('W00.7: a date must be a real calendar date between 1900 and 9999', async () => {
    const { user, server } = await renderEdit();
    const date = screen.getByLabelText('Best before');
    await user.clear(date);
    await user.type(date, '1899-12-31');
    await user.click(screen.getByRole('button', { name: 'Save' }));
    expect(date).toHaveAccessibleDescription('Please enter a date between 01/01/1900 and 12/31/9999.');
    expect(server.requestsTo('PATCH', ITEM_PATH)).toHaveLength(0);
  });

  it('W00.7: a new row is checked like the others', async () => {
    const { user, server } = await renderEdit();
    await user.click(screen.getByRole('button', { name: 'Add amount' }));
    await user.click(screen.getByRole('button', { name: 'Save' }));
    expect(field('Amount 3')).toHaveFocus();
    expect(field('Amount 3')).toHaveAccessibleDescription('Please fill in this field.');
    await user.type(field('Amount 3'), '3');
    await user.click(screen.getByRole('button', { name: 'Save' }));
    await vi.waitFor(() => expect(server.requestsTo('PATCH', ITEM_PATH)).toHaveLength(1));
    expect(await lastPatch(server)).toEqual({ lines: [{ amount: 1 }, { amount: 2 }, { amount: 3 }], version: 0 });
  });

  it('W00.7: another record under the same page is loaded anew; with changes the user is asked first', async () => {
    const items = [demoItem(7, { name: 'Butter' }), demoItem(8, { name: 'Bread' })];
    const app = await renderApp('/demo/7', { user: testUser(), features: [...FEATURES, demoFeature],
      before: (server) => installDemoServer(server, items) });
    const user = userEvent.setup();
    await vi.waitFor(() => expect(field('Name')).toHaveValue('Butter'));
    await user.click(screen.getByRole('button', { name: 'Save' })); // the focus sits inside the page
    await app.router.push('/demo/8');
    await vi.waitFor(() => expect(field('Name')).toHaveValue('Bread'));
    // the old page took the focus with it: it moves to the new page's heading, not to the body
    expect(screen.getByRole('heading', { level: 1 })).toHaveFocus();
    await user.type(field('Name'), '!');
    await user.click(screen.getByRole('button', { name: 'Save' }));
    await vi.waitFor(() => expect(items[1]?.name).toBe('Bread!'));
    expect(items[0]?.name).toBe('Butter');
    await app.router.push('/demo/7');
    await vi.waitFor(() => expect(field('Name')).toHaveValue('Butter'));
    await user.type(field('Name'), '?');
    void app.router.push('/demo/8');
    await user.click(await screen.findByRole('button', { name: 'Keep editing' }));
    await settle();
    expect(app.router.currentRoute.value.path).toBe('/demo/7');
    expect(field('Name')).toHaveValue('Butter?');
  });

  it('W00.7: a change of the query only keeps the page and its input', async () => {
    const { user, router } = await renderEdit();
    await user.type(field('Name'), '!');
    await router.replace({ path: '/demo/7', query: { tab: 'more' } });
    await settle();
    expect(field('Name')).toHaveValue('Butter!');
  });
});

describe('focus and closing around a save (W00.7, Q-UX-1)', () => {
  const FORM_MESSAGE = 'demo-edit-status';

  async function openDialog() {
    const app = await renderApp('/demo', { user: testUser(), features: [...FEATURES, demoFeature],
      before: (server) => installDemoServer(server, [demoItem(1)]) });
    const user = userEvent.setup();
    await user.click(await onPage(() => screen.queryByRole('button', { name: 'New item' })));
    const dialog = await onPage(() => screen.queryByRole('dialog', { name: 'New item' }));
    await user.type(within(dialog).getByRole('textbox', { name: 'Name' }), 'Bread');
    await user.type(within(dialog).getByRole('textbox', { name: 'Quantity' }), '2');
    return { ...app, user, dialog };
  }

  it('M1-W0b (C1) W00.7: a dialog does not close and asks nothing while its save runs; the answer closes it',
    async () => {
      const { user, server, dialog } = await openDialog();
      const original = server.handlerFor('POST', DEMO_PATH);
      let answer: () => void = () => undefined;
      server.on('POST', DEMO_PATH, async (request) => {
        await new Promise<void>((resolve) => {
          answer = resolve;
        });
        return original(request);
      });
      await user.click(within(dialog).getByRole('button', { name: 'Save' }));
      await vi.waitFor(() => expect(server.requestsTo('POST', DEMO_PATH)).toHaveLength(1));
      await user.click(within(dialog).getByRole('button', { name: 'Close dialog' }));
      await user.keyboard('{Escape}');
      await settle();
      expect(screen.queryByRole('alertdialog')).toBeNull();
      expect(dialog).toBeInTheDocument();
      expect(within(dialog).getByRole('textbox', { name: 'Name' })).toHaveValue('Bread');
      answer();
      await vi.waitFor(() => expect(screen.queryByRole('dialog')).toBeNull());
    });

  it.each([
    { by: 'the keyboard', press: async (user: ReturnType<typeof userEvent.setup>, save: HTMLElement) => {
      save.focus();
      await user.keyboard('{Enter}');
    } },
    { by: 'the mouse', press: (user: ReturnType<typeof userEvent.setup>, save: HTMLElement) => user.click(save) },
  ])('Q-UX-1, W00.7: while a dialog saves, the pressed button keeps the focus and Tab stays in the dialog ($by)', async ({ press }) => {
    const { user, server, dialog } = await openDialog();
    const original = server.handlerFor('POST', DEMO_PATH);
    let answer: () => void = () => undefined;
    server.on('POST', DEMO_PATH, async (request) => {
      await new Promise<void>((resolve) => {
        answer = resolve;
      });
      return original(request);
    });
    const save = within(dialog).getByRole('button', { name: 'Save' });
    await press(user, save);
    await vi.waitFor(() => expect(server.requestsTo('POST', DEMO_PATH)).toHaveLength(1));
    await settle();
    expect(save).toHaveAttribute('aria-disabled', 'true');
    expect(save).toHaveFocus();
    await user.tab();
    expect(dialog).toContainElement(document.activeElement as HTMLElement);
    await user.tab({ shift: true });
    expect(save).toHaveFocus();
    answer();
    await vi.waitFor(() => expect(screen.queryByRole('dialog')).toBeNull());
    expect(document.body).not.toHaveFocus();
    expect(server.requestsTo('POST', DEMO_PATH)).toHaveLength(1);
  });

  it('M1-W0b (C2) W00.7, Q-UX-1: after a refusal without field the message has the focus; Escape works', async () => {
    const { user, server, dialog } = await openDialog();
    server.on('POST', DEMO_PATH, () => problemResponse(409, 'RULE', 'Not possible now.'));
    await user.click(within(dialog).getByRole('button', { name: 'Save' }));
    const message = await within(dialog).findByText('Not possible now.');
    await vi.waitFor(() => expect(document.activeElement).toContainElement(message));
    expect(dialog).toContainElement(document.activeElement as HTMLElement);
    expect(document.activeElement).not.toBe(dialog);
    await user.keyboard('{Escape}');
    expect(await screen.findByRole('alertdialog', { name: 'Discard changes?' })).toBeInTheDocument();
  });

  it('M1-W0b (C2) W00.7: a refusal at a field gives that field the focus; Enter in a field keeps it there', async () => {
    const { user, server } = await renderEdit();
    await user.clear(field('Name'));
    await user.type(field('Name'), TAKEN_NAME);
    await user.click(screen.getByRole('button', { name: 'Save' }));
    await vi.waitFor(() => expect(field('Name')).toHaveFocus());
    server.on('PATCH', ITEM_PATH, () => problemResponse(422, 'RULE', 'Not possible now.'));
    // a person: right after the name, at the speed of a test, these keys would be the end of a scan (W04.4, D88)
    keys.likePerson();
    await user.type(field('Name'), 'x{Enter}');
    expect(await screen.findByText('Not possible now.')).toBeInTheDocument();
    await settle();
    expect(field('Name')).toHaveFocus();
  });

  it('M1-W0b (C2) W00.7: "reload" after a conflict moves the focus from the message to the first field', async () => {
    const { user, items } = await renderEdit();
    Object.assign(items[0] as DemoItem, { version: 4 });
    await user.type(field('Name'), '!');
    await user.click(screen.getByRole('button', { name: 'Save' }));
    await vi.waitFor(() => expect(document.getElementById(FORM_MESSAGE)).toHaveFocus());
    await user.click(screen.getByRole('button', { name: 'Reload' }));
    await vi.waitFor(() => expect(field('Name')).toHaveFocus());
  });

  it('M1-W0b (C2) W00.7, Q-UX-1: after any save in place the focus is never on the page: done, refused or failed',
    async () => {
      let answer: () => Promise<unknown> = () => Promise.resolve({});
      const Page = defineComponent({
        setup() {
          const form = useForm({ id: 'place', initial: { name: 'Milk' }, save: () => answer() });
          return () => h('form', { onSubmit: (event: Event) => {
            event.preventDefault();
            void form.submit().catch(() => undefined);
          } }, [h(UiTextField, { ...form.bind('name'), label: '–' }), h(FormStatus, { form }), h(FormActions, { form })]);
        },
      });
      await renderApp('/place', { user: testUser(),
        features: [defineFeature({ name: 'place', routes: [{ path: 'place', name: 'place', component: Page }] })] });
      const user = userEvent.setup();
      const save = await screen.findByRole('button', { name: 'Save' });
      const problem = new ApiError(422, 'RULE', 'Not possible now.');
      for (const [next, focused] of [[() => Promise.resolve({}), save], [() => Promise.reject(problem), 'message'],
        [() => Promise.reject(new Error('broken')), save]] as const) {
        let settled = false;
        answer = async () => {
          await settle(); // a browser would have taken the focus from a disabled button by now
          expect(save).toHaveFocus();
          settled = true;
          return next();
        };
        await user.click(save);
        await vi.waitFor(() => expect(settled).toBe(true));
        await vi.waitFor(() => expect(focused === 'message' ? document.getElementById('place-status') : focused)
          .toHaveFocus());
      }
    });
});

describe('the last question before a save (D62)', () => {
  it('W00.7: "no" saves nothing and keeps the input; a failure is shown like that of the save; values are those of the press', async () => {
    setUpApp();
    const save = vi.fn((values: { name: string }) => Promise.resolve(values));
    let answer: (isReady: boolean) => void = () => undefined;
    const ready = vi.fn(() => new Promise<boolean>((resolve) => { answer = resolve; }));
    const form = withSetup(() => useForm({ id: 'asked', initial: { name: 'Milk' }, ready, save }));
    form.set('name', 'Butter');
    const refused = form.submit();
    await vi.waitUntil(() => ready.mock.calls.length === 1);
    expect(form.busy.value).toBe(true);
    answer(false);
    expect(await refused).toBeUndefined();
    expect([save.mock.calls.length, form.busy.value, form.dirty.value, form.values.name]).toEqual([0, false, true, 'Butter']);
    ready.mockRejectedValueOnce(new ApiError(400, 'VALIDATION_FAILED', 'No.', [{ field: 'name', code: 'INVALID', message: 'Not this.' }]));
    expect(await form.submit()).toBeUndefined();
    expect(form.errorsOf('name')).toEqual([expect.objectContaining({ message: 'Not this.' })]);
    form.set('name', 'Cheese');
    const saved = form.submit();
    await vi.waitUntil(() => ready.mock.calls.length === 3);
    form.set('name', 'late');
    answer(true);
    await saved;
    expect(save).toHaveBeenCalledExactlyOnceWith({ name: 'Cheese' }, expect.anything());
  });
});

describe('proposals for single fields (W00.7, W19)', () => {
  const LINE = { amount: '', unit: 'g', dueDate: '' };
  function lined() {
    setUpApp();
    return withSetup(() => {
      const form = useForm({ id: 'lined', initial: { keyId: '', lines: [LINE] }, save: () => Promise.resolve({}),
        rules: { 'lines[].dueDate': [(value) => (value === '' ? { code: 'EMPTY', key: textKey('web.form.required') } : undefined)] } });
      return { form, rows: form.rows<typeof LINE>('lines') };
    });
  }

  it('W00.7: fills a field inside a row although the user has entered another one of it, and makes no input of its own', () => {
    const { form } = lined();
    form.set('lines[0].amount', '5');
    form.propose('lines[0].dueDate', '2026-12-31');
    form.propose('lines[0].unit', 'kg');
    expect(form.values.lines).toEqual([{ amount: '5', unit: 'kg', dueDate: '2026-12-31' }]);
    expect(form.loaded.value.lines).toEqual([{ amount: '', unit: 'kg', dueDate: '2026-12-31' }]); // the amount stays input
    expect(form.dirty.value).toBe(true);
    form.set('lines[0].amount', '');
    expect(form.dirty.value).toBe(false);
    form.propose('lines[0].dueDate', '2027-01-31'); // follows what it depends on, as long as the user leaves it alone
    expect(form.values.lines[0]?.dueDate).toBe('2027-01-31');
  });

  it('W00.7: never replaces input, not even an emptied field; giving the input up shows the proposal', () => {
    const { form } = lined();
    form.propose('keyId', '8');
    form.set('keyId', '');
    form.set('lines[0].dueDate', '2026-01-01');
    form.propose('keyId', '9');
    form.propose('lines[0].dueDate', '2027-01-31');
    expect(form.values).toMatchObject({ keyId: '', lines: [{ dueDate: '2026-01-01' }] });
    form.reset();
    expect(form.values).toMatchObject({ keyId: '9', lines: [{ dueDate: '2027-01-31' }] });
  });

  it('W00.7: takes the message of a field it fills away, and no other one', () => {
    const { form } = lined();
    const fields = ['lines[0].dueDate', 'lines[0].amount'].map((path) => form.bind(path));
    fields.forEach(({ onVnodeMounted }, index) => onVnodeMounted({ component: { index } } as never));
    form.touch('lines[0].dueDate');
    expect(form.errorsOf('lines[0].dueDate')).toHaveLength(1);
    form.propose('lines[0].unit', 'kg');
    expect(form.errorsOf('lines[0].dueDate')).toHaveLength(1);
    form.propose('lines[0].dueDate', '2026-12-31');
    expect(form.errorsOf('lines[0].dueDate')).toEqual([]);
  });

  it('W00.7: finds its row after rows were added, moved and removed; an added row has input where it differs from what was added', () => {
    const { form, rows } = lined();
    rows.add({ ...LINE, unit: 'l' });
    form.set('lines[1].dueDate', '2026-01-01');
    rows.move(1, 0);
    form.propose('lines[0].unit', 'ml');
    form.propose('lines[0].dueDate', '2027-01-31');
    form.propose('lines[1].dueDate', '2027-02-28');
    expect(form.values.lines).toEqual([{ amount: '', unit: 'ml', dueDate: '2026-01-01' }, { amount: '', unit: 'g', dueDate: '2027-02-28' }]);
    rows.remove(0);
    form.propose('lines[0].dueDate', '2027-03-31');
    expect(form.values.lines).toEqual([{ amount: '', unit: 'g', dueDate: '2027-03-31' }]);
    form.load({ keyId: '', lines: [LINE, LINE] });
    form.propose('lines[1].unit', 'kg');
    expect(form.dirty.value).toBe(false);
  });

  /** Two empty lines, and what the form says of them: to the page, to whoever leaves, and to the server. */
  function twoLines() {
    setUpApp();
    const save = vi.fn<(values: object, context: { changes: object }) => Promise<object>>()
      .mockRejectedValue(new ApiError(422, 'RULE', 'No.'));
    return withSetup(() => {
      const form = useForm({ id: 'two', initial: { note: '', lines: [LINE, LINE] }, save });
      const isChange = async (): Promise<boolean> => {
        await form.submit();
        const sent = Object.keys(save.mock.lastCall?.[1].changes ?? {});
        expect([form.dirty.value, hasUnsavedChanges()]).toEqual(Array(2).fill(sent.includes('lines')));
        return sent.includes('lines');
      };
      return { form, rows: form.rows<typeof LINE>('lines'), isChange };
    });
  }
  type Two = ReturnType<typeof twoLines>;
  const propose = ({ form }: Two): void => form.propose('lines[0].dueDate', '2026-12-31');
  const add = ({ rows }: Two): void => rows.add(LINE);
  const drop = ({ rows }: Two): void => rows.remove(2);
  const swap = ({ rows }: Two): void => rows.move(0, 1);
  const back = ({ rows }: Two): void => rows.move(1, 0);

  it.each<[string, ((two: Two) => void)[]]>([
    ['add, remove, propose', [add, drop, propose]], ['add, propose, remove', [add, propose, drop]], ['propose, add, remove', [propose, add, drop]],
    ['move, back, propose', [swap, back, propose]], ['move, propose, back', [swap, propose, back]], ['propose, move, back', [propose, swap, back]],
    ['add, propose into the new row, remove', [add, ({ form }) => form.propose('lines[2].dueDate', '2026-12-31'), drop]],
  ])('W00.7, W19.4: a proposal is never a change of the user, also with rows that come and go: %s', async (_name, steps) => {
    const two = twoLines();
    steps.forEach((step) => step(two));
    expect(await two.isChange()).toBe(false);
    expect(two.form.loaded.value.lines).toEqual(two.form.values.lines);
    two.form.set('lines[1].amount', '5');
    expect(await two.isChange()).toBe(true);
    two.form.set('lines[1].amount', '');
    expect(await two.isChange()).toBe(false);
  });

  it.each<[string, (two: Two) => void]>([['added', add], ['removed', ({ rows }) => rows.remove(1)], ['moved', swap]])(
    'W00.7: a row that was %s is a change of the user, before and after a proposal', async (_name, step) => {
      const two = twoLines();
      step(two);
      expect(await two.isChange()).toBe(true);
      propose(two);
      expect(two.form.values.lines[0]?.dueDate).toBe('2026-12-31');
      expect(await two.isChange()).toBe(true);
      two.form.reset();
      expect(await two.isChange()).toBe(false);
      expect(two.form.values.lines).toHaveLength(2);
    });

  it('W00.7: a row with a proposal that is moved stays a change until it is moved back; the next proposal finds it', async () => {
    const two = twoLines();
    propose(two);
    swap(two);
    expect(await two.isChange()).toBe(true);
    two.form.propose('lines[1].dueDate', '2027-01-31');
    expect(two.form.values.lines.map(({ dueDate }) => dueDate)).toEqual(['', '2027-01-31']);
    back(two);
    expect(await two.isChange()).toBe(false);
    expect(two.form.values.lines.map(({ dueDate }) => dueDate)).toEqual(['2027-01-31', '']);
  });

  it('W00.7: a newer state, or "reload" with the same one, after proposals: rows of the user stay a change, untouched ones follow', async () => {
    const two = twoLines();
    const { form } = two;
    propose(two);
    add(two);
    form.propose('lines[2].unit', 'kg');
    form.rebase(form.loaded.value, 2);
    expect(await two.isChange()).toBe(true);
    expect(form.values.lines.map(({ unit, dueDate }) => [unit, dueDate])).toEqual([['g', '2026-12-31'], ['g', ''], ['kg', '']]);
    form.propose('lines[2].unit', 'l'); // still follows what it depends on
    form.propose('lines[0].dueDate', '2027-01-31');
    expect(form.values.lines.map(({ unit, dueDate }) => [unit, dueDate])).toEqual([['g', '2027-01-31'], ['g', ''], ['l', '']]);
    drop(two);
    expect(await two.isChange()).toBe(false);
    form.rebase({ note: 'new', lines: [{ ...LINE, unit: 'ml' }] }, 3);
    expect(form.values).toEqual({ note: 'new', lines: [{ ...LINE, unit: 'ml' }] });
    expect(await two.isChange()).toBe(false);
  });

  it('W00.7: a row the newer state does not have any more is one of the user', async () => {
    const two = twoLines();
    swap(two);
    two.form.rebase({ note: '', lines: [LINE] }, 2);
    propose(two); // into the row that is gone there
    expect(two.form.values.lines.map(({ dueDate }) => dueDate)).toEqual(['2026-12-31', '']);
    expect(two.form.loaded.value.lines).toEqual([LINE]);
    expect(await two.isChange()).toBe(true);
    two.rows.remove(0);
    expect(await two.isChange()).toBe(false);
  });

  it('W00.7: what is entered into an added row does not get into the object it was added from', () => {
    const { form, rows } = twoLines();
    const empty = { ...LINE };
    rows.add(empty);
    form.set('lines[2].amount', '5');
    rows.add(empty);
    expect(empty).toEqual(LINE);
    expect(form.values.lines[3]).toEqual(LINE);
  });

  it('W00.7: rows replaced as a whole are compared as they are', async () => {
    const two = twoLines();
    add(two);
    two.form.set('lines', [{ ...LINE }, { ...LINE }]);
    expect(await two.isChange()).toBe(false);
    two.form.set('lines', [{ ...LINE }, { ...LINE }, { ...LINE }]);
    two.rows.move(2, 0);
    propose(two);
    expect(await two.isChange()).toBe(true);
    two.rows.remove(0);
    expect(await two.isChange()).toBe(false);
  });
});

describe('messages of a form in the language of the page (Q-I18N-3)', () => {
  it('M1-W0b (D) Q-I18N-3: own messages with numbers and the label of a field not shown follow a switch', async () => {
    const { user, server } = await renderEdit();
    server.on('PATCH', '/api/v1/me', async (request) => jsonResponse({ ...server.user,
      language: (await request.json() as { language: string }).language, version: (server.user?.version ?? 0) + 1 }));
    await user.clear(field('Quantity'));
    await user.type(field('Quantity'), 'abc');
    await user.tab();
    await vi.waitFor(() => expect(field('Quantity')).toHaveAccessibleDescription(/1,234\.5/));
    await user.click(screen.getByRole('radio', { name: 'Deutsch' }));
    await vi.waitFor(() => expect(field('Menge')).toHaveAccessibleDescription(/1\.234,5/));
  });
});

describe('the fields that would keep a form from being saved (W05.4, D66)', () => {
  it('W05.4: only fields on the page count, as they come and go, and nothing is said at them', async () => {
    const isOnPage = ref(true);
    let form: ReturnType<typeof useForm<{ name: string; days: string }>> | undefined;
    render(defineComponent(() => {
      const made = useForm({ id: 'asked', initial: { name: '', days: '' }, save: () => Promise.resolve({}),
        rules: { name: [required()], days: [required()] } });
      form = made;
      return () => [h(UiTextField, { ...made.bind('name'), label: 'Name' }),
        isOnPage.value ? h(UiTextField, { ...made.bind('days'), label: 'Days' }) : null];
    }), { global: { plugins: [appI18n, { install: installUiKit }] } });
    const invalid = computed(() => form?.invalidFields(() => true));
    await nextTick();
    expect(invalid.value).toEqual(['name', 'days']);
    expect(form?.invalidFields((path) => path !== 'name')).toEqual(['days']);
    expect(form?.errorsOf('name')).toEqual([]);
    isOnPage.value = false;
    await nextTick();
    expect(invalid.value).toEqual(['name']);
    form?.set('name', 'Milk');
    expect(invalid.value).toEqual([]);
    isOnPage.value = true;
    await nextTick();
    expect(invalid.value).toEqual(['days']);
  });
});
