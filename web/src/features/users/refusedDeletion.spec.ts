import { screen, within } from '@testing-library/vue';
import userEvent from '@testing-library/user-event';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { renderApp, settle } from '@/test/app';
import { onPage, pageBecomes, routeIs, titleShown } from '@/test/events';
import { problemResponse, testUser } from '@/test/fakeServer';
import { expectBusyWithFocus, expectReady, sent } from '@/test/pageActions';
import { reportRejectionsToWindow } from '@/test/rejections';
import { defaultState, installUsersServer, type UsersState } from '@/test/usersServer';

/** W00.7, W24.1, W24.3: a deletion that did not happen, or whose answer was lost, never costs input or the page. */
const ADMIN = testUser({ id: 90, username: 'operator', permissions: ['USER_ADMIN'] });
const UNREACHABLE = 'The server cannot be reached.';

interface EditPage {
  path: string;
  api: string;
  field: string;
  shown: string;
  save: string;
  /** Someone else changes the name of the record. */
  changeElsewhere: (state: UsersState, name: string) => void;
}

const USER_PAGE: EditPage = { path: '/settings/users/2', api: '/api/v1/users/2', field: 'Display name',
  shown: 'family Example', save: 'PATCH',
  changeElsewhere: (state, displayName) => {
    state.users = state.users.map((entry) => (entry.id === 2 ? { ...entry, displayName, version: 7 } : entry));
  } };
const ROLE_PAGE: EditPage = { path: '/settings/users/roles/3', api: '/api/v1/roles/3', field: 'Name',
  shown: 'Guests', save: 'PATCH',
  changeElsewhere: (state, name) => {
    state.roles = state.roles.map((entry) => (entry.id === 3 ? { ...entry, name, version: 7 } : entry));
  } };

type Answer = (request: Request) => Response | Promise<Response>;

/** Opens the page; `answer` answers the deletion, `original` is what the server would do. */
async function open(page: EditPage, answer: (request: Request, original: Answer) => Response | Promise<Response>) {
  reportRejectionsToWindow();
  vi.spyOn(console, 'error').mockImplementation(() => undefined);
  let state: UsersState = defaultState();
  let away = false;
  const app = await renderApp(page.path, {
    user: ADMIN,
    before: (server) => {
      state = installUsersServer(server);
      const remove = server.handlerFor('DELETE', page.api);
      const read = server.handlerFor('GET', page.api);
      server.on('DELETE', page.api, (request) => answer(request, remove));
      server.on('GET', page.api, (request) => (away ? Promise.reject(new TypeError('offline')) : read(request)));
    },
  });
  const field = await onPage(() => screen.queryByRole('textbox', { name: page.field }));
  await pageBecomes(() => expect(field).toHaveValue(page.shown));
  const user = userEvent.setup();
  return {
    ...app, state, field, user,
    reads: () => app.server.requestsTo('GET', page.api).length,
    goAway: () => {
      away = true;
    },
    async confirmDeletion() {
      await user.click(screen.getByRole('button', { name: 'Delete' }));
      await user.click(within(await onPage(() => screen.queryByRole('alertdialog'))).getByRole('button', { name: 'Delete' }));
    },
  };
}

const lost: Answer = () => Promise.reject(new TypeError('connection reset'));

async function expectPageWithFocus(page: EditPage, value: string): Promise<void> {
  await settle();
  expect(screen.queryByRole('heading', { name: 'Could not be loaded' })).toBeNull();
  expect(screen.getByRole('textbox', { name: page.field })).toHaveValue(value);
  expect(document.body).not.toHaveFocus();
}

afterEach(() => {
  vi.restoreAllMocks();
});

describe.each([['W24.1: a user', USER_PAGE], ['W24.3: a role', ROLE_PAGE]])(
  'a deletion that did not happen on the edit page (W00.7, %s)', (name, page) => {
    it(`W00.7, ${name}: a lost answer keeps the input and its version, so saving meets the conflict`, async () => {
      const app = await open(page, lost);
      await app.user.type(app.field, ' typed');
      page.changeElsewhere(app.state, 'Changed elsewhere');
      const before = app.reads();
      await app.confirmDeletion();
      expect(await screen.findByText(UNREACHABLE)).toBeInTheDocument();
      await vi.waitFor(() => expect(app.reads()).toBe(before + 1));
      await expectPageWithFocus(page, `${page.shown} typed`);
      expect(app.notices.notices).toHaveLength(1);
      await app.user.click(screen.getByRole('button', { name: 'Save' }));
      expect(await screen.findByRole('button', { name: 'Reload' })).toBeInTheDocument();
      expect(await sent(app.server.requestsTo(page.save, page.api)[0])).toMatchObject({ version: 0 });
      expect(app.field).toHaveValue(`${page.shown} typed`);
    });

    it(`Q-UX-1, ${name}: while the deletion runs its button is busy and has the focus`, async () => {
      let refuse: () => void = () => undefined;
      const app = await open(page, () => new Promise((resolve) => {
        refuse = () => resolve(problemResponse(409, 'IN_USE', 'It cannot be deleted.'));
      }));
      await app.confirmDeletion();
      await vi.waitFor(() => expect(app.server.requestsTo('DELETE', page.api)).toHaveLength(1));
      await settle();
      expectBusyWithFocus(screen.getByRole('button', { name: 'Delete' }));
      refuse();
      await screen.findByText('It cannot be deleted.');
      await vi.waitFor(() => expectReady(screen.getByRole('button', { name: 'Delete' })));
    });

    it.each([[409, 'IN_USE'], [422, 'NOT_DELETABLE']])(
      `W00.7, ${name}: a refusal (%i) says why, reads again and keeps the input`, async (status, code) => {
        const app = await open(page, () => problemResponse(status, code, 'It cannot be deleted.'));
        await app.user.type(app.field, ' typed');
        page.changeElsewhere(app.state, 'Changed elsewhere');
        const before = app.reads();
        await app.confirmDeletion();
        expect(await screen.findByText('It cannot be deleted.')).toBeInTheDocument();
        await vi.waitFor(() => expect(app.reads()).toBe(before + 1));
        await expectPageWithFocus(page, `${page.shown} typed`);
      });

    it(`W00.7, ${name}: without input a lost answer shows the state of the server`, async () => {
      const app = await open(page, lost);
      page.changeElsewhere(app.state, 'Changed elsewhere');
      await app.confirmDeletion();
      expect(await screen.findByText(UNREACHABLE)).toBeInTheDocument();
      await vi.waitFor(() => expect(app.field).toHaveValue('Changed elsewhere'));
      await expectPageWithFocus(page, 'Changed elsewhere');
      expect(app.notices.notices).toHaveLength(1);
    });

    it.each([['input', ' typed'], ['no input', '']])(
      `W00.7, ${name}: with %s the page stays while the server stays away`, async (_case, typed) => {
        const app = await open(page, lost);
        if (typed !== '') {
          await app.user.type(app.field, typed);
        }
        app.goAway();
        const before = app.reads();
        await app.confirmDeletion();
        expect(await screen.findByText(UNREACHABLE)).toBeInTheDocument();
        await vi.waitFor(() => expect(app.reads()).toBe(before + 1));
        await expectPageWithFocus(page, `${page.shown}${typed}`);
        expect(app.reads()).toBe(before + 1);
        expect(app.notices.notices).toHaveLength(1);
      });

    it(`W00.7, ${name}: deleted although the answer was lost, it is "not found", and leaving asks nothing`, async () => {
      const app = await open(page, async (request, original) => {
        await original(request);
        throw new TypeError('connection reset');
      });
      await app.user.type(app.field, ' typed');
      await app.confirmDeletion();
      expect(await titleShown('Not found')).toBeInTheDocument();
      await settle();
      expect(document.body).not.toHaveFocus();
      const list = app.router.resolve(page.path.replace(/\/\d+$/, '')).name;
      await app.user.click(screen.getByRole('link', { name: 'Back to the list' }));
      await routeIs(app.router, (route) => expect(route.name).toBe(list));
      expect(screen.queryByRole('dialog')).toBeNull();
    });
  });
