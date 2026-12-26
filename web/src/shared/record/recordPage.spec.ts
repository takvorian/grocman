import { render, screen, within } from '@testing-library/vue';
import userEvent from '@testing-library/user-event';
import { beforeEach, describe, expect, expectTypeOf, it, vi } from 'vitest';
import { effectScope, nextTick } from 'vue';
import { ApiError } from '@/api';
import { useSessionStore } from '@/app/stores/session';
import { renderApp, settle, withSetup } from '@/test/app';
import { onPage } from '@/test/events';
import { DEMO_TEXTS } from '@/test/demo/demoServer';
import { testUser } from '@/test/fakeServer';
import { switchLanguage } from '@/test/languageSwitch';
import { recordDemoFeature, resetThings, things, type Place, type Thing } from '@/test/record/recordDemo';
import ListAndPanel from './ListAndPanel.vue';
import { useRecordSection } from './recordSection';
import { useReferenceList } from './referenceList';

async function renderRecords(path = '/records') {
  const app = await renderApp(path, { user: testUser(), features: [recordDemoFeature],
    before: (server) => {
      server.extraTexts = DEMO_TEXTS;
    } });
  await onPage(() => screen.queryByRole('link', { name: 'first 1' }));
  return { ...app, user: userEvent.setup({ delay: null }) };
}

const heading = (name: string) => onPage(() => screen.queryByRole('heading', { level: 2, name }));
const nameField = () => screen.getByRole('textbox', { name: 'Name' });
const order = () => within(screen.getByRole('list', { name: 'Demo items' })).getAllByRole('button', { name: /^Move “[^”]*”$/ })
  .map((handle) => handle.getAttribute('aria-label')?.slice('Move “'.length, -1));

beforeEach(() => {
  vi.restoreAllMocks();
  resetThings();
});

describe('the chosen record in the address (W07.1, W08.1)', () => {
  it('W07.1, Q-UX-1: a link chooses the record; its heading takes the focus, also when it is already shown', async () => {
    const { user, router } = await renderRecords('/records?first=1');
    expect(await heading('One')).not.toHaveFocus(); // the address chose it
    await user.click(screen.getByRole('link', { name: 'first 1' }));
    expect(await heading('One')).toHaveFocus();
    await user.click(screen.getByRole('link', { name: 'first 2' }));
    const second = await heading('Two');
    await vi.waitFor(() => expect(second).toHaveFocus());
    expect(router.currentRoute.value.query).toEqual({ first: '2' });
    expect(screen.getByRole('link', { name: 'first 2' })).toHaveAttribute('aria-current', 'true');
  });

  it('W08, W00.7: another list\'s record replaces it; one question about the input, however many lists', async () => {
    const { user, router } = await renderRecords('/records?first=1');
    await heading('One');
    await user.type(nameField(), 'x');
    await user.click(screen.getByRole('link', { name: 'second 2' }));
    const question = await screen.findByRole('alertdialog', { name: 'Discard changes?' });
    await user.click(within(question).getByRole('button', { name: 'Discard changes' }));
    await heading('Two');
    await settle();
    expect(screen.queryByRole('alertdialog')).toBeNull();
    expect(router.currentRoute.value.query).toEqual({ second: '2' });
    expect(screen.getByText('Amount 1')).toBeInTheDocument(); // read only: the facts and the use
    expect(screen.getByRole('definition')).toHaveTextContent('Two');
  });

  it('W07.4: a deleted record leaves the address without a question about its input', async () => {
    const { user, router } = await renderRecords('/records?first=1');
    await heading('One');
    await user.type(nameField(), 'x');
    await user.click(screen.getByRole('button', { name: 'Delete' }));
    await vi.waitFor(() => expect(router.currentRoute.value.query).toEqual({}));
    expect(screen.queryByRole('alertdialog')).toBeNull();
  });
});

describe('an address that names a record of each list (W08, W00.7)', () => {
  it('W08, W00.7: the first list wins, also when the address changes; nothing is asked', async () => {
    const { user, router } = await renderRecords('/records?second=2&first=1');
    await heading('One');
    expect(screen.queryByRole('heading', { level: 2, name: 'Two' })).toBeNull();
    await vi.waitFor(() => expect(router.currentRoute.value.query).toEqual({ first: '1' }));
    await user.click(screen.getByRole('link', { name: 'second 2' })); // a link names its own list only
    await heading('Two');
    expect(router.currentRoute.value.query).toEqual({ second: '2' });
    await router.push('/records?first=3&second=2');
    await heading('Three');
    await vi.waitFor(() => expect(router.currentRoute.value.query).toEqual({ first: '3' }));
    expect(screen.queryByRole('alertdialog')).toBeNull();
  });
});

describe('an address with an empty or a repeated parameter (W08)', () => {
  it.each([
    ['/records?first=&second=2', 'Two', { second: '2' }],
    ['/records?first&second=2', 'Two', { second: '2' }],
    ['/records?first=1&first=2', 'One', { first: '1' }],
    ['/records?first=1&first=2&second=3', 'One', { first: '1' }],
    ['/records?second=2&second=3', 'Two', { second: '2' }],
  ])('W08: an empty one is absent, a repeated one its first value: %s', async (path, name, query) => {
    const { router } = await renderRecords(path);
    await heading(name);
    await vi.waitFor(() => expect(router.currentRoute.value.query).toEqual(query));
    expect(screen.getAllByRole('heading', { level: 2 })).toHaveLength(1);
    expect(screen.queryByRole('alertdialog')).toBeNull();
  });
});

describe('the layout of a list and its panel (Q-UX-1)', () => {
  /** The layout with a field in its panel; jsdom has none, so the test says how tall the panel is. */
  function renderLayout() {
    let report: () => void = () => undefined;
    vi.stubGlobal('ResizeObserver', class {
      constructor(callback: () => void) {
        report = callback;
      }
      observe = () => undefined;
      disconnect = () => undefined;
    });
    const { container, unmount } = render(ListAndPanel, { slots: { list: '<ul></ul>', panel: '<input><button></button>' } });
    const column = container.querySelector<HTMLElement>('.list-and-panel__column:last-child')!;
    let height = 0;
    vi.spyOn(column, 'offsetHeight', 'get').mockImplementation(() => height);
    const scroll = vi.fn();
    screen.getByRole('textbox').scrollIntoView = scroll;
    return { scroll, unmount, follows: () => column.classList.contains('list-and-panel__column--follows'),
      grow: async (to: number) => {
        height = to;
        report();
        await nextTick();
      } };
  }

  it('W10.3: the panel stays in view beside a long list as long as it fits into the window', async () => {
    const { follows, grow, scroll, unmount } = renderLayout();
    await userEvent.type(screen.getByRole('textbox'), 'Milk');
    expect(follows()).toBe(true);
    await grow(window.innerHeight - 88);
    expect(follows()).toBe(true);
    expect(scroll).not.toHaveBeenCalled();
    await grow(window.innerHeight - 87); // its last control could not be reached
    expect(follows()).toBe(false);
    expect(scroll).toHaveBeenCalledTimes(1); // the field the user is in stays in view
    expect(screen.getByRole('textbox')).toHaveFocus();
    expect(screen.getByRole('textbox')).toHaveValue('Milk');
    await grow(300);
    expect(follows()).toBe(true);
    unmount();
    vi.unstubAllGlobals();
  });

  it('W10.3: a window that becomes lower or higher counts, too; the page does not move for a user outside the panel',
    async () => {
      const { follows, grow, scroll } = renderLayout();
      await grow(400);
      const height = window.innerHeight;
      for (const [inner, expected] of [[450, false], [height, true]] as const) {
        window.innerHeight = inner;
        window.dispatchEvent(new Event('resize'));
        await nextTick();
        expect(follows()).toBe(expected);
      }
      expect(scroll).not.toHaveBeenCalled();
      vi.unstubAllGlobals();
    });
});

describe('a part of the page in the address (W10, W00.2)', () => {
  it('W00.2: tidying the address keeps the part it names', async () => {
    const { router } = await renderRecords('/records?second=2&first=1#second');
    await heading('One');
    await vi.waitFor(() => expect(router.currentRoute.value.fullPath).toBe('/records?first=1#second'));
  });
});

describe('content of the panel beside the form (W10.1)', () => {
  const logo = () => screen.getByRole('button', { name: 'New logo' });
  /** It speaks of the record and the form, not of a list that shows the current state. */
  const BESIDE_CONFLICT = /^Someone else has changed this entry in the meantime.*If the form has unsaved input/;

  /** Holds the answer to a new logo, which is `refusal` or the saved record. */
  function holdLogo(refusal?: ApiError): () => void {
    const saveLogo = things.saveLogo;
    let open: () => void = () => undefined;
    const gate = new Promise<void>((resolve) => {
      open = resolve;
    });
    things.saveLogo = async (thing, value) => {
      await gate;
      if (refusal !== undefined) {
        throw refusal;
      }
      return saveLogo(thing, value);
    };
    return () => open();
  }
  const tooLarge = () => new ApiError(413, 'FILE_TOO_LARGE', 'The file is too large.');

  it('W10.1, W00.7: a change saved beside the form keeps its input and is no conflict for it', async () => {
    const { user } = await renderRecords('/records?first=1');
    await heading('One');
    await user.type(nameField(), '!');
    await user.click(logo());
    expect(await screen.findByText('new')).toBeInTheDocument();
    expect(nameField()).toHaveValue('One!');
    await user.click(screen.getByRole('button', { name: 'Save' }));
    await heading('One!');
    expect(things.records[0]).toMatchObject({ name: 'One!', logo: 'new', version: 2 });
  });

  it('W10.1, W00.7: "save" waits for a running change beside the form and then sends its version', async () => {
    let answer: () => void = () => undefined;
    const saveLogo = things.saveLogo;
    things.saveLogo = async (thing, value) => {
      await new Promise<void>((resolve) => {
        answer = resolve;
      });
      return saveLogo(thing, value);
    };
    const { user } = await renderRecords('/records?first=1');
    await heading('One');
    await user.type(nameField(), '!');
    await user.click(logo());
    expect(logo()).toBeDisabled();
    await user.click(screen.getByRole('button', { name: 'Save' }));
    await settle();
    expect(things.records[0]).toMatchObject({ name: 'One', version: 0 });
    answer();
    await heading('One!');
    expect(things.records[0]).toMatchObject({ name: 'One!', logo: 'new', version: 2 });
  });

  it('W10.1, W00.7: a change beside the form of a record someone else changed is refused; the page shows it', async () => {
    const { user } = await renderRecords('/records?first=1');
    await heading('One');
    Object.assign(things.records[0]!, { name: 'Uno', version: 1 });
    await user.click(logo());
    expect(await screen.findByText(BESIDE_CONFLICT)).toBeInTheDocument();
    await heading('Uno');
    await vi.waitFor(() => expect(logo()).toBeEnabled());
    await user.click(logo());
    expect(await screen.findByText('new')).toBeInTheDocument();
  });

  it('W10.1, W00.7: refused beside a form with input: the text fits, the input stays; without it the change works',
    async () => {
      const { user } = await renderRecords('/records?first=1');
      await heading('One');
      await user.type(nameField(), '!');
      Object.assign(things.records[0]!, { name: 'Uno', version: 1 });
      await user.click(logo());
      expect(await screen.findByText(BESIDE_CONFLICT)).toBeInTheDocument();
      expect(screen.queryByText(/The list now shows/)).toBeNull();
      await settle();
      expect(nameField()).toHaveValue('One!');
      await user.click(screen.getByRole('button', { name: 'Cancel' }));
      await heading('Uno'); // what the message advises leads on at once
      await user.click(logo());
      expect(await screen.findByText('new')).toBeInTheDocument();
      expect(screen.queryByText(BESIDE_CONFLICT)).toBeNull();
    });

  it('W10.1, W00.7: "reload" after a refused save takes the refusal beside the form away, too', async () => {
    const { user } = await renderRecords('/records?first=1');
    await heading('One');
    await user.type(nameField(), '!');
    Object.assign(things.records[0]!, { name: 'Uno', version: 1 });
    await user.click(logo());
    await screen.findByText(BESIDE_CONFLICT);
    await vi.waitFor(() => expect(logo()).toBeEnabled());
    await user.click(screen.getByRole('button', { name: 'Save' }));
    await user.click(await screen.findByRole('button', { name: 'Reload' }));
    await heading('Uno');
    await vi.waitFor(() => expect(screen.queryByText(BESIDE_CONFLICT)).toBeNull());
  });

  it.each([['network', ApiError.network()], ['timeout', ApiError.timeout()],
    ['server error', new ApiError(502, 'BAD_GATEWAY', '')]])(
    'W10.1, W00.7: a lost answer (%s) to a change that was saved: the record is read again, the next one works',
    async (_case, failure) => {
      const { user, notices } = await renderRecords('/records?first=1');
      await heading('One');
      const saveLogo = things.saveLogo;
      things.saveLogo = async (thing, value) => {
        await saveLogo(thing, value);
        throw failure;
      };
      await user.click(logo());
      expect(await screen.findByText('new')).toBeInTheDocument();
      await vi.waitFor(() => expect(notices.notices).toHaveLength(1)); // the failure is reported all the same
      things.saveLogo = (thing) => saveLogo(thing, 'newer');
      await vi.waitFor(() => expect(logo()).toBeEnabled());
      await user.click(logo());
      expect(await screen.findByText('newer')).toBeInTheDocument();
      expect(screen.queryByText(BESIDE_CONFLICT)).toBeNull();
    });

  it('W10.1, W00.7: when the record cannot be read after a lost answer either, only the one failure is said', async () => {
    const { user, notices } = await renderRecords('/records?first=1');
    await heading('One');
    things.saveLogo = () => Promise.reject(ApiError.network());
    const load = vi.fn(() => Promise.reject(ApiError.network()));
    things.load = load;
    await user.click(logo());
    await vi.waitFor(() => expect(load).toHaveBeenCalled());
    await settle();
    expect(notices.notices).toHaveLength(1);
    await heading('One');
  });

  it('W10.1, W00.7: one change at a time; the lists read again once it is saved', async () => {
    const open = holdLogo();
    const saveLogo = vi.spyOn(things, 'saveLogo');
    const loadAll = vi.spyOn(things, 'loadAll');
    await renderRecords('/records?first=1');
    await heading('One');
    await settle();
    loadAll.mockClear();
    const button = logo();
    button.click();
    button.click(); // before the page has drawn the button as disabled
    await settle();
    expect(saveLogo).toHaveBeenCalledTimes(1);
    expect(loadAll).not.toHaveBeenCalled();
    open();
    await vi.waitFor(() => expect(loadAll).toHaveBeenCalledTimes(1));
    expect(await screen.findByText('new')).toBeInTheDocument();
  });

  it('W10.1, W00.7: choosing another record waits for the change; the lists read again', async () => {
    const open = holdLogo();
    const { user, router, notices } = await renderRecords('/records?first=1');
    await heading('One');
    await user.click(logo());
    await user.click(screen.getByRole('link', { name: 'first 2' }));
    expect(await screen.findByText(/^Saving\. The page changes/)).toBeInTheDocument();
    expect(router.currentRoute.value.query).toEqual({ first: '1' });
    const loadAll = vi.spyOn(things, 'loadAll');
    open();
    await heading('Two');
    await vi.waitFor(() => expect(loadAll).toHaveBeenCalled());
    await settle();
    expect(screen.queryByText(/was not saved/)).toBeNull();
    expect(notices.notices).toEqual([]);
  });

  it('W10.1, W00.7: a refusal after the user chose another record is said with the name of the record', async () => {
    const open = holdLogo(tooLarge());
    const { user, server } = await renderRecords('/records?first=1');
    await heading('One');
    await user.click(logo());
    await user.click(screen.getByRole('link', { name: 'first 2' }));
    await screen.findByText(/^Saving\. The page changes/);
    open();
    await heading('Two');
    const notice = await screen.findByText('The change to “One” was not saved: The file is too large.');
    expect(screen.getAllByText(/The file is too large/)).toHaveLength(1);
    await switchLanguage(server, user, 'Deutsch'); // the server's text is English (Q-I18N-3)
    await vi.waitFor(() => expect(notice).toHaveTextContent(/^Die Begründung des Servers/));
    await switchLanguage(server, user, 'English');
    await vi.waitFor(() => expect(notice).toHaveTextContent('The file is too large.'));
    await user.click(within(notice.closest<HTMLElement>('.notice-area__item')!).getByRole('button'));
    expect(screen.queryByText(/The file is too large/)).toBeNull();
  });

  it('W10.1, W00.7: leaving the page waits, too, and the refusal is said on the next page; not to the next user',
    async () => {
      const open = holdLogo(new ApiError(409, 'CONCURRENT_MODIFICATION', 'stale'));
      const { user, router } = await renderRecords('/records?first=1');
      await heading('One');
      await user.click(logo());
      const leaving = router.push('/');
      await settle();
      expect(router.currentRoute.value.path).toBe('/records');
      open();
      await leaving;
      expect(router.currentRoute.value.path).toBe('/');
      expect(await screen.findByText(/^The change to “One” was not saved: Someone else has changed this entry/))
        .toBeInTheDocument();
      await useSessionStore().expire();
      await vi.waitFor(() => expect(screen.queryByText(/The change to “One”/)).toBeNull());
    });

  it('W10.1, W00.7: a refusal read in the panel is not said on the sign-in page after the session ended', async () => {
    things.saveLogo = () => Promise.reject(tooLarge());
    const { user, router } = await renderRecords('/records?first=1');
    await heading('One');
    await user.click(logo());
    expect(await screen.findByText('The file is too large.')).toBeInTheDocument();
    await useSessionStore().expire();
    await router.push('/login');
    await settle();
    expect(screen.queryByRole('heading', { level: 2, name: 'One' })).toBeNull();
    expect(screen.queryByText(/The file is too large/)).toBeNull();
  });

  it('W10.1, W00.7: nothing beside the form is sent while the form is being saved', async () => {
    const saveLogo = vi.spyOn(things, 'saveLogo');
    const { user } = await renderRecords('/records?first=1');
    await heading('One');
    await user.type(nameField(), '!');
    const button = logo();
    screen.getByRole('button', { name: 'Save' }).click();
    button.click(); // before the page has drawn the button as disabled
    await heading('One!');
    await settle();
    expect(saveLogo).not.toHaveBeenCalled();
  });

  it('W10.1, W00.7: a refusal the user has read in the panel is not said again when leaving', async () => {
    things.saveLogo = () => Promise.reject(tooLarge());
    const { user } = await renderRecords('/records?first=1');
    await heading('One');
    await user.click(logo());
    expect(await screen.findByText('The file is too large.')).toBeInTheDocument();
    await user.click(screen.getByRole('link', { name: 'first 2' }));
    await heading('Two');
    await settle();
    expect(screen.queryByText(/The file is too large/)).toBeNull();
  });

  it('W10.1, W00.7: a refusal under the question about the input is read by staying, so it is not said again',
    async () => {
      const open = holdLogo(tooLarge());
      const { user } = await renderRecords('/records?first=1');
      await heading('One');
      await user.type(nameField(), '!');
      await user.click(logo());
      await user.click(screen.getByRole('link', { name: 'first 2' }));
      await screen.findByText(/^Saving\. The page changes/);
      open();
      let question = await screen.findByRole('alertdialog', { name: 'Discard changes?' });
      await user.click(within(question).getByRole('button', { name: 'Keep editing' }));
      expect(await screen.findByText('The file is too large.')).toBeInTheDocument();
      await vi.waitFor(() => expect(screen.queryByRole('alertdialog')).toBeNull());
      await user.click(screen.getByRole('link', { name: 'first 2' }));
      question = await screen.findByRole('alertdialog', { name: 'Discard changes?' });
      await user.click(within(question).getByRole('button', { name: 'Discard changes' }));
      await heading('Two');
      await settle();
      expect(screen.queryByText(/The file is too large/)).toBeNull();
    });

  it('W10.1, W00.7: "save" pressed during a change and then leaving: both are done, nothing is asked', async () => {
    const open = holdLogo();
    const { user } = await renderRecords('/records?first=1');
    await heading('One');
    await user.type(nameField(), '!');
    await user.click(logo());
    await user.click(screen.getByRole('button', { name: 'Save' }));
    await user.click(screen.getByRole('link', { name: 'first 2' }));
    open();
    await heading('Two');
    expect(screen.queryByRole('alertdialog')).toBeNull();
    expect(things.records[0]).toMatchObject({ name: 'One!', logo: 'new', version: 2 });
  });

  it('W10.1, W08.1: the order is blocked while a change beside the form runs', async () => {
    const open = holdLogo();
    const { user } = await renderRecords('/records?first=1');
    await heading('One');
    const down = await screen.findByRole('button', { name: 'Move “One” down' });
    await user.click(logo());
    expect(down).toHaveAttribute('aria-disabled', 'true');
    open();
    await vi.waitFor(() => expect(down).not.toHaveAttribute('aria-disabled'));
  });

  it('W10.1: a record deleted by someone else is gone for a change beside the form, too', async () => {
    const { user } = await renderRecords('/records?first=1');
    await heading('One');
    things.saveLogo = () => Promise.reject(new ApiError(404, 'NOT_FOUND', 'gone'));
    await user.click(logo());
    expect(await screen.findByText('Note')).toBeInTheDocument();
  });
});

describe('the panel of a record (W07.1, W08.1)', () => {
  it('W07.1, W00.7: a record that is gone or cannot be loaded says so; "try again" loads it', async () => {
    const load = things.load;
    things.load = () => Promise.reject(new ApiError(503, 'UNAVAILABLE', 'down'));
    const { user } = await renderRecords('/records?first=1');
    expect(await heading('Category')).toBeInTheDocument();
    things.load = load;
    await user.click(await screen.findByRole('button', { name: 'Try again' }));
    await heading('One');
    await user.click(screen.getByRole('link', { name: 'first 999' }));
    expect(await screen.findByRole('alert')).toHaveTextContent('Note');
  });

  it('W07.1: without input the form follows other changes; with input it keeps them and its version', async () => {
    const { user } = await renderRecords('/records?first=1');
    await heading('One');
    Object.assign(things.records[0]!, { name: 'Uno', version: 1 });
    await user.click(screen.getByRole('button', { name: 'Changed' }));
    await heading('Uno');
    expect(nameField()).toHaveValue('Uno');
    await user.type(nameField(), '!');
    Object.assign(things.records[0]!, { name: 'Eins', version: 2, uses: 5 });
    await user.click(screen.getByRole('button', { name: 'Changed' }));
    expect(await screen.findByText('Amount 5')).toBeInTheDocument(); // the count is taken all the same
    expect(nameField()).toHaveValue('Uno!');
    await user.click(screen.getByRole('button', { name: 'Save' }));
    expect(await screen.findByText(/Someone else has changed this entry/)).toBeInTheDocument();
  });

  it('W08.1, W00.7: a change the user made beside the form is no conflict; one of someone else before it is', async () => {
    const { user } = await renderRecords('/records?first=1');
    await heading('One');
    await user.type(nameField(), '!');
    await user.click(await screen.findByRole('button', { name: 'Move “One” down' }));
    await vi.waitFor(() => expect(order()).toEqual(['Two', 'One', 'Three']));
    await settle();
    await user.click(screen.getByRole('button', { name: 'Save' }));
    await heading('One!');
    // someone else changes it; the order list reads that version, the form does not
    await user.type(nameField(), '?');
    things.records.find(({ id }) => id === 1)!.version += 1;
    await user.click(screen.getByRole('button', { name: 'Changed' }));
    await settle();
    await user.click(screen.getByRole('button', { name: 'Move “One!” down' }));
    await vi.waitFor(() => expect(order()).toEqual(['Two', 'Three', 'One!']));
    await settle();
    await user.click(screen.getByRole('button', { name: 'Save' }));
    expect(await screen.findByText(/Someone else has changed this entry/)).toBeInTheDocument();
  });
});

describe('the dialog of a new record (W07.1, W08.1)', () => {
  it('W07.1, W00.7: asks before input is lost; the created record is chosen and the dialog is empty again', async () => {
    const { user, router } = await renderRecords();
    await user.click(screen.getByRole('button', { name: 'New item' }));
    let dialog = within(await screen.findByRole('dialog', { name: 'New item' }));
    await user.type(dialog.getByRole('textbox', { name: 'Name' }), 'Nine');
    await user.click(dialog.getByRole('button', { name: 'Cancel' }));
    const question = await screen.findByRole('alertdialog', { name: 'Discard changes?' });
    await user.click(within(question).getByRole('button', { name: 'Keep editing' }));
    await vi.waitFor(() => expect(screen.queryByRole('alertdialog')).toBeNull());
    await user.click(dialog.getByRole('button', { name: 'Create' }));
    await heading('Nine');
    expect(router.currentRoute.value.query).toEqual({ first: '9' });
    await vi.waitFor(() => expect(screen.queryByRole('dialog')).toBeNull());
    await user.click(screen.getByRole('button', { name: 'New item' }));
    dialog = within(await screen.findByRole('dialog', { name: 'New item' }));
    expect(dialog.getByRole('textbox', { name: 'Name' })).toHaveValue('');
  });

  it('W07.1, W00.7: given up after a lost answer, the records are read again, once: it may have been created', async () => {
    const { user } = await renderRecords();
    const create = things.create;
    things.create = async (values) => {
      await create(values);
      throw ApiError.network();
    };
    const giveUp = async () => {
      await user.click(within(screen.getByRole('dialog', { name: 'New item' })).getByRole('button', { name: 'Cancel' }));
      await user.click(await screen.findByRole('button', { name: 'Discard changes' }));
      await vi.waitFor(() => expect(screen.queryByRole('dialog')).toBeNull());
      await settle();
    };
    await user.click(screen.getByRole('button', { name: 'New item' }));
    const dialog = within(await screen.findByRole('dialog', { name: 'New item' }));
    await user.type(dialog.getByRole('textbox', { name: 'Name' }), 'Nine');
    await user.click(dialog.getByRole('button', { name: 'Create' }));
    await dialog.findByText(/cannot be reached/);
    const loadAll = vi.spyOn(things, 'loadAll');
    await giveUp();
    expect(order()).toContain('Nine');
    const reads = loadAll.mock.calls.length;
    expect(document.body).not.toHaveFocus();
    // the next one given up without a request leads to no reading
    await user.click(screen.getByRole('button', { name: 'New item' }));
    await user.type(within(await screen.findByRole('dialog', { name: 'New item' })).getByRole('textbox', { name: 'Name' }), 'x');
    await giveUp();
    expect(loadAll).toHaveBeenCalledTimes(reads);
  });
});

describe('the order of all records (W08.1, W10.3)', () => {
  it('W08.1, W00.7: a failed load offers "try again", which keeps the focus in the list', async () => {
    const loadAll = things.loadAll;
    things.loadAll = () => Promise.reject(new ApiError(500, 'INTERNAL_ERROR', 'down'));
    const { user } = await renderRecords();
    const retry = (await screen.findAllByRole('button', { name: 'Try again' }))[0]!;
    things.loadAll = loadAll;
    await user.click(retry);
    await screen.findByRole('list', { name: 'Demo items' });
    await settle();
    expect(document.body).not.toHaveFocus();
  });

  it('W08.1: a change on the page while an order is saved is read afterwards', async () => {
    let answer: () => void = () => undefined;
    const reorder = things.reorder;
    things.reorder = async (records) => {
      const saved = await reorder(records);
      await new Promise<void>((resolve) => {
        answer = resolve;
      });
      return saved;
    };
    const { user } = await renderRecords();
    await user.click(await screen.findByRole('button', { name: 'Move “One” down' }));
    expect(order()).toEqual(['Two', 'One', 'Three']); // at once
    await settle();
    things.records[2]!.name = 'Drei';
    await user.click(screen.getByRole('button', { name: 'Changed' }));
    await settle();
    expect(order()).toEqual(['Two', 'One', 'Three']);
    answer(); // with the state before the change
    await vi.waitFor(() => expect(order()).toEqual(['Two', 'One', 'Drei']));
  });

  const places = () => within(screen.getByRole('list', { name: 'Order of the store' })).getAllByRole('listitem')
    .map((row) => row.textContent.trim());
  const openStore = async (user: ReturnType<typeof userEvent.setup>) => {
    await user.click(screen.getByRole('button', { name: 'Other store' }));
    await onPage(() => screen.queryByRole('list', { name: 'Order of the store' }));
  };

  it('W10.3: rows with a link and facts; versions of the places never reach the panel of the record', async () => {
    const { user } = await renderRecords('/records?first=1');
    await heading('One');
    await openStore(user);
    await user.type(nameField(), '!');
    await user.click(screen.getByRole('button', { name: 'Move “One” down' }));
    await vi.waitFor(() => expect(places()).toEqual(['Two0', 'One0']));
    await settle();
    await user.click(screen.getByRole('button', { name: 'Save' })); // with the version of the record, not of its place
    await heading('One!');
    await user.click(within(screen.getByRole('list', { name: 'Order of the store' })).getByRole('link', { name: 'Two' }));
    await heading('Two');
  });

  it('W10.3: another store gets a list of its own; a late answer of the first one never reaches it', async () => {
    const loadPlaces = things.loadPlaces;
    let answer: () => void = () => undefined;
    things.loadPlaces = async (store) => {
      if (store === 'A') {
        await new Promise<void>((resolve) => {
          answer = resolve;
        });
      }
      return loadPlaces(store);
    };
    const { user } = await renderRecords();
    await user.click(screen.getByRole('button', { name: 'Other store' }));
    await user.click(screen.getByRole('button', { name: 'Other store' }));
    await vi.waitFor(() => expect(places()).toEqual(['Two0', 'One0']));
    answer();
    await settle();
    expect(places()).toEqual(['Two0', 'One0']);
  });

  it('W10.3, W00.7: another change of the places blocks their order, shares its message and is read afterwards', async () => {
    const resetPlaces = things.resetPlaces;
    let answer: () => void = () => undefined;
    things.resetPlaces = async (store) => {
      await new Promise<void>((resolve) => {
        answer = resolve;
      });
      await resetPlaces(store);
    };
    const { user } = await renderRecords();
    await openStore(user);
    const reset = screen.getByRole('button', { name: 'Back to the default order' });
    await user.click(reset);
    expect(screen.getByRole('button', { name: 'Move “One” down' })).toHaveAttribute('aria-disabled', 'true');
    answer();
    await vi.waitFor(() => expect(places()).toEqual(['One', 'Two', 'Three']));
    await settle();
    expect(reset).toHaveFocus();
    things.resetPlaces = () => Promise.reject(new ApiError(409, 'CONCURRENT_MODIFICATION', 'stale'));
    await user.click(reset);
    expect(await screen.findByText(/Someone else has changed these entries/)).toBeInTheDocument();
    await settle();
    await user.click(screen.getByRole('button', { name: 'Move “One” down' }));
    await vi.waitFor(() => expect(places()).toEqual(['Two0', 'One0', 'Three0']));
    expect(screen.queryByText(/Someone else has changed these entries/)).toBeNull();
  });

  it('W10.3: places take no record: what hands versions to the panel does not type-check for them', () => {
    type Saved = ReturnType<typeof useRecordSection<Thing>>['orderSaved'];
    expectTypeOf<readonly Place[]>().not.toExtend<Parameters<Saved>[0]>();
    expectTypeOf<readonly Thing[]>().toExtend<Parameters<Saved>[0]>();
  });

  it('W07.1, W00.7: a second section in one component is refused: its create dialog would read the wrong list', () => {
    const chosen = { showCreated: vi.fn(), takeOwnChanges: vi.fn() } as unknown as
      Parameters<typeof useRecordSection<Thing>>[0]['chosen'];
    const section = () => useRecordSection<Thing>({ chosen, reload: () => Promise.resolve() });
    withSetup(section);
    withSetup(section); // each in a component of its own
    expect(() => withSetup(() => [section(), section()])).toThrow('useRecordSection: one per component');
  });

  it('W08.1: without records the list says so', async () => {
    things.records = [];
    await renderRecords();
    expect(await screen.findByText('There are no entries yet.')).toBeInTheDocument();
  });
});

describe('the choices of a form (W07.2, W08.4)', () => {
  it('W08.4, Q-UX-1: "try again" keeps the focus while it fails and leads to the field once it works', async () => {
    const loadAll = things.loadAll;
    things.loadAll = () => Promise.reject(new ApiError(500, 'INTERNAL_ERROR', 'down'));
    const { user } = await renderRecords();
    expect(await screen.findByText('Categories')).toBeInTheDocument();
    const retry = screen.getAllByRole('button', { name: 'Try again' }).at(-1)!;
    await user.click(retry);
    await settle();
    expect(retry).toHaveFocus();
    things.loadAll = loadAll;
    await user.click(retry);
    await vi.waitFor(() => expect(document.getElementById('next')).toHaveFocus());
    expect(screen.queryByText('Categories')).toBeNull();
  });

  it('W09.1: "refresh" reads again, once more after a read that runs however often it is asked for', async () => {
    const answers: ((records: string[]) => void)[] = [];
    const loadAll = vi.fn(() => new Promise<string[]>((resolve) => answers.push(resolve)));
    const scope = effectScope();
    const list = scope.run(() => useReferenceList(loadAll))!;
    const asked = Promise.all([list.refresh(), list.refresh()]);
    await settle();
    expect(loadAll).toHaveBeenCalledTimes(1);
    answers[0]!(['before the change']);
    await vi.waitFor(() => expect(loadAll).toHaveBeenCalledTimes(2));
    expect(list.loading.value).toBe(true);
    answers[1]!(['after it']);
    await asked;
    expect(list.records.value).toEqual(['after it']);
    const later = list.refresh();
    await vi.waitFor(() => expect(loadAll).toHaveBeenCalledTimes(3));
    answers[2]!([]);
    await later;
    expect(list.records.value).toEqual([]);
    scope.stop();
  });
});
