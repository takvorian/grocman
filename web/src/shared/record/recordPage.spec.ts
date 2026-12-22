import { screen, within } from '@testing-library/vue';
import userEvent from '@testing-library/user-event';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { ApiError } from '@/api';
import { renderApp, settle } from '@/test/app';
import { DEMO_TEXTS } from '@/test/demo/demoServer';
import { testUser } from '@/test/fakeServer';
import { recordDemoFeature, resetThings, things } from '@/test/record/recordDemo';

async function renderRecords(path = '/records') {
  const app = await renderApp(path, { user: testUser(), features: [recordDemoFeature],
    before: (server) => {
      server.extraTexts = DEMO_TEXTS;
    } });
  await screen.findByRole('link', { name: 'first 1' });
  return { ...app, user: userEvent.setup({ delay: null }) };
}

const heading = (name: string) => screen.findByRole('heading', { level: 2, name });
const nameField = () => screen.getByRole('textbox', { name: 'Name' });
const order = () => within(screen.getByRole('list', { name: 'Demo items' })).getAllByRole('button', { name: /^Move “[^”]*”$/ })
  .map((handle) => handle.getAttribute('aria-label')?.slice('Move “'.length, -1));

beforeEach(resetThings);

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
});
