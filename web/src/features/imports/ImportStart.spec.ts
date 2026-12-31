import { fireEvent, screen, waitFor, within } from '@testing-library/vue';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { ref, shallowRef } from 'vue';
import type { ImportRunResponse } from '@/api';
import { setUpApp, withSetup } from '@/test/app';
import { onPage, removed } from '@/test/events';
import { problemResponse, type FakeServer } from '@/test/fakeServer';
import {
  abbreviation, answerGlass, button, nextReading, openImports, readPreview, shown, startImport, step, useProgressClock,
} from '@/test/imports/importPages';
import {
  counts, endAs, PREVIEW_PATH, progressTo, run, RUN_PATH, RUNS_PATH, underWay, type ImportServer,
} from '@/test/imports/importServer';
import { holdAnswers } from '@/test/pageActions';
import { useImportStart, type ImportStartOptions } from './importStart';

const ALEX = { id: 1, name: 'Alex Example' }; // the user of these tests
const now = (): string => new Date().toISOString();
const running = (): Promise<HTMLElement> => shown(/^An import has been running since/);
const starts = (server: FakeServer): number => server.requestsTo('POST', RUN_PATH).length;
const takesNoPress = (control: HTMLElement): void => expect(control).toHaveAttribute('aria-disabled', 'true');
const start = (): HTMLElement => button('Start import');

/** The start gets no answer; `reached` is what it has led to all the same. */
function loseStart(server: FakeServer, reached: () => void = () => undefined): void {
  server.on('POST', RUN_PATH, () => {
    reached();
    return problemResponse(504, 'GATEWAY_TIMEOUT', '');
  });
}

/** The runs cannot be read until the returned function is called. */
function breakRuns(server: FakeServer): () => void {
  const answer = server.handlerFor('GET', RUNS_PATH);
  server.on('GET', RUNS_PATH, () => problemResponse(503, 'UNAVAILABLE', ''));
  return () => server.on('GET', RUNS_PATH, answer);
}

async function openAnswered(options: Parameters<typeof openImports>[1] = {}) {
  const page = await openImports('/settings/import', options);
  await readPreview(page.user);
  await answerGlass(page.user);
  return page;
}
const question = (): Promise<HTMLElement> => onPage(() => screen.queryByRole('alertdialog', { name: 'Start the import?' }));
const confirmed = (dialog: HTMLElement): HTMLElement => within(dialog).getByRole('button', { name: 'Start import' });
const addRun = (imports: ImportServer, added: ImportRunResponse) => (): void => {
  imports.runs.push(added);
};

beforeEach(useProgressClock);
afterEach(() => {
  vi.useRealTimers();
});

describe('import, step 3: what is started is what the page showed (W26.3, W26.4)', () => {
  it('W26.3: nothing starts while the connection is being saved; the preview is out of date once it is', async () => {
    const { server, user } = await openAnswered();
    const hold = holdAnswers('PUT', '/api/v1/settings');
    hold.before(server);
    await user.click(button('Change'));
    await user.type(screen.getByLabelText('New value for API key of Grocy'), 'next');
    await user.click(button('Save'));
    takesNoPress(start());
    await user.click(start());
    expect(screen.queryByRole('alertdialog')).not.toBeInTheDocument();
    hold.open();
    await shown(/^This preview is out of date/);
    expect(starts(server)).toBe(0);
  });

  it('W26.3: nothing starts while a preview is read', async () => {
    const { server, user } = await openAnswered();
    const hold = holdAnswers('POST', PREVIEW_PATH);
    hold.before(server);
    await user.click(button('Read preview again'));
    takesNoPress(start());
    await user.click(start());
    expect(screen.queryByRole('alertdialog')).not.toBeInTheDocument();
    hold.open();
    await waitFor(() => expect(start()).not.toHaveAttribute('aria-disabled'));
    expect(starts(server)).toBe(0);
  });

  it('W26.4: the start refuses by itself, not only its button: while the connection is saved, a preview is read, or it is out of date', async () => {
    const { server } = setUpApp();
    const state = { busy: ref(false), isCurrent: ref(true), isSaving: ref(false) };
    const preview = { shown: shallowRef({ answer: { stages: [] }, request: { scope: [], behaviour: 'UPDATE' } }), ...state };
    const starting = withSetup(() => useImportStart({ preview, followed: {}, lastRun: shallowRef(), focusOnRun: () => Promise.resolve(),
      isSaving: () => state.isSaving.value } as unknown as ImportStartOptions));
    const submit = vi.spyOn(starting.answers.form, 'submit').mockResolvedValue(undefined);
    state.busy.value = true;
    await starting.start();
    state.busy.value = false;
    state.isSaving.value = true;
    await starting.start();
    state.isSaving.value = false;
    state.isCurrent.value = false;
    await starting.start();
    expect(submit).not.toHaveBeenCalled();
    state.isCurrent.value = true;
    await starting.start();
    expect(submit).toHaveBeenCalledOnce();
    expect(starts(server)).toBe(0);
  });

  it('W26.3: a preview that goes out of date while the question is open: nothing is sent, and the page says so with the focus on it', async () => {
    const hold = holdAnswers('GET', RUNS_PATH);
    const { server, imports, user } = await openAnswered({ hold, state: { runs: [underWay(5, 3)], steps: [progressTo(4), endAs('COMPLETED')] } });
    await user.click(start());
    const dialog = await question();
    hold.open(); // the import of somebody else, read only now, ends while the question is open
    await running();
    await nextReading();
    await waitFor(() => expect(imports.runs[0]?.status).toBe('COMPLETED'));
    await onPage(() => screen.queryByText(/^This preview is out of date/));
    await user.click(confirmed(dialog));
    const note = await shown(/^Nothing was started: the preview has gone out of date/);
    expect(note.closest('[role="status"]')).toBeInTheDocument();
    await waitFor(() => expect(document.activeElement).toContainElement(note));
    expect(document.activeElement).not.toBe(document.body);
    expect(starts(server)).toBe(0);
    expect(abbreviation('Glass')).toHaveValue('gl');
  });

  it('W26.4: a double press asks once and sends one start; no preview is read while it runs', async () => {
    const { server, user } = await openAnswered();
    const hold = holdAnswers('POST', RUN_PATH);
    hold.before(server);
    await user.dblClick(start());
    const dialog = await question();
    expect(screen.getAllByRole('alertdialog')).toHaveLength(1);
    const yes = confirmed(dialog);
    void fireEvent.click(yes);
    void fireEvent.click(yes);
    await removed(dialog);
    await waitFor(() => expect(starts(server)).toBe(1));
    await user.click(start());
    takesNoPress(button('Read preview again'));
    await user.click(button('Read preview again'));
    expect(server.requestsTo('POST', PREVIEW_PATH)).toHaveLength(1);
    hold.open();
    await running();
    expect(screen.queryByRole('alertdialog')).not.toBeInTheDocument();
    expect(starts(server)).toBe(1);
  });

  it('W26.4: the import read another address than the preview was about: said at the run, under way and ended', async () => {
    const { server, imports, user } = await openAnswered();
    const answer = server.handlerFor('POST', RUN_PATH);
    server.on('POST', RUN_PATH, async (request) => { // another administrator has saved another address
      const response = await answer(request);
      imports.runs = imports.runs.map((started) => ({ ...started, sourceAddress: 'https://other.example.org' }));
      return new Response(JSON.stringify(imports.runs[0]), response);
    });
    await startImport(user);
    const text = /^This import reads https:\/\/other\.example\.org, but the preview was read from https:\/\/grocy\.example\.org/;
    expect(step('3. Import')).toContainElement(await shown(text));
    imports.steps.push(endAs('COMPLETED'));
    await nextReading();
    await shown(/^The import has ended\./);
    expect(step('4. Log')).toContainElement(await shown(text));
  });
});

describe('import, step 3: a start without an answer (W26.4)', () => {
  it('W26.4: while the page looks for the import no other one starts', async () => {
    const { server, user } = await openAnswered();
    const hold = holdAnswers('GET', RUNS_PATH);
    hold.before(server);
    loseStart(server);
    await startImport(user);
    await shown(/The page is looking whether the import has started/);
    takesNoPress(start());
    await user.click(start());
    expect(screen.queryByRole('alertdialog')).not.toBeInTheDocument();
    hold.open();
    await shown(/it knows of no new import/);
    expect(starts(server)).toBe(1);
  });

  it('W26.4: of several lost starts the earliest counts: its import may be the user\'s, also when the last start came much later', async () => {
    const { server, imports, user } = await openAnswered();
    loseStart(server);
    await startImport(user);
    await shown(/it knows of no new import/);
    const TEN_MINUTES = 10 * 60 * 1000;
    const startedAt = now();
    const realNow = Date.now.bind(Date);
    vi.spyOn(Date, 'now').mockImplementation(() => realNow() + TEN_MINUTES);
    loseStart(server, () => addRun(imports, underWay(1, 1, { startedBy: ALEX, startedAt }))());
    await startImport(user);
    await shown(/may be yours: it was started under your name, at about the time you pressed the button or later\.$/);
    vi.mocked(Date.now).mockRestore();
  });

  it('W26.4: a 409 after a lost start that is about somebody else\'s import never says that the user\'s was not started; when that import'
    + ' has ended it stays said that nobody knows, until a new preview', async () => {
    const { server, imports, user } = await openAnswered();
    const refuse = server.handlerFor('POST', RUN_PATH);
    loseStart(server);
    await startImport(user);
    await shown(/it knows of no new import/);
    server.on('POST', RUN_PATH, refuse);
    imports.runs.push(underWay(3, 1, { startedAt: now() }));
    await startImport(user);
    await shown(/^An import that cannot be recognised as yours is under way/);
    expect(screen.queryByText(/^Your import was not started/)).not.toBeInTheDocument();
    await running();
    imports.steps.push(endAs('COMPLETED'));
    await nextReading();
    const still = /^The import shown here has ended; it could not be recognised as yours\. Whether yours has run/;
    await shown(still);
    await user.click(button('Read preview again'));
    await waitFor(() => expect(screen.queryByText(still)).not.toBeInTheDocument());
  });

  it.each([
    [true, /^An import is already under way, so this start was refused\. It may be the one you started before/, /may be yours/],
    [false, /^Your import was not started: another one was already under way\. It could not be read\./, /^Your import was not started: .* shown here\.$/],
  ])('W26.4: a 409 while the runs cannot be read, after a lost start: %s: said once, with "Look again"', async (isAfterLost, text, found) => {
    const { server, imports, notices, user } = await openAnswered();
    const refuse = server.handlerFor('POST', RUN_PATH);
    if (isAfterLost) {
      loseStart(server);
      await startImport(user);
      await shown(/it knows of no new import/);
      server.on('POST', RUN_PATH, refuse);
    }
    imports.runs.push(underWay(3, 1, { startedAt: now(), ...(isAfterLost ? { startedBy: ALEX } : {}) }));
    const mend = breakRuns(server);
    await startImport(user);
    const message = await shown(text);
    await waitFor(() => expect(document.activeElement).toContainElement(message));
    expect(within(step('3. Import')).getAllByRole('alert')).toHaveLength(1);
    expect(notices.notices).toEqual([]);
    expect(screen.queryByRole('button', { name: 'Start import' })).not.toBeInTheDocument();
    mend();
    await user.click(button('Look again'));
    await shown(found);
    await running();
  });

  it('W26.4: a 409 whose import has gone by the time the page looks: said once, without "already running" beside the start', async () => {
    const { server, user } = await openAnswered({ state: { runs: [run(4)] } });
    server.on('POST', RUN_PATH, () => problemResponse(409, 'IMPORT_RUNNING', 'An import is already running.'));
    await startImport(user);
    await shown('Your import was not started: another one was already under way. It has ended since.');
    expect(start()).toBeInTheDocument();
    expect(screen.queryByText('An import is already running.')).not.toBeInTheDocument();
  });

  it('W26.4: that the runs could not be read at opening is not said any more once a look has read them', async () => {
    let mend: (() => void) | undefined;
    const { server, user } = await openAnswered({ state: { runs: [run(4)] }, before: (fake) => {
      mend = breakRuns(fake);
    } });
    const unread = 'Whether an import is running could not be read.';
    expect(screen.getByText(unread)).toBeInTheDocument();
    mend?.();
    loseStart(server);
    await startImport(user);
    await shown(/cannot be recognised as yours, so it is not known/);
    expect(screen.queryByText(unread)).not.toBeInTheDocument();
  });

  it('W26.4: a message about an answer that is not in the field any more names the one it is about, and is no error of the input', async () => {
    const { server, imports, user } = await openAnswered();
    const refuse = server.handlerFor('POST', RUN_PATH);
    loseStart(server);
    await startImport(user);
    await shown(/it knows of no new import/);
    server.on('POST', RUN_PATH, refuse);
    imports.runs.push(underWay(3, 1, { startedBy: ALEX, startedAt: now() })); // the first start, with "gl"
    await user.type(abbreviation('Glass'), 'XX');
    await startImport(user);
    await running();
    imports.log = [{ level: 'ERROR', code: 'ANSWER_ABBREVIATION_TAKEN', entity: 'UNIT', externalId: '2', recordName: 'Glass',
      questionKey: 'UNIT:2:UNIT_ABBREVIATION', arguments: ['gl'] }];
    imports.steps.push(endAs('FAILED', { errors: 1 }));
    await nextReading();
    await waitFor(() => expect(abbreviation('Glass'))
      .toHaveAccessibleDescription('The import was started with "gl": Another unit already has the abbreviation "gl".'));
    expect(abbreviation('Glass')).toHaveValue('glXX');
    expect(abbreviation('Glass')).not.toBeInvalid();
    await user.type(abbreviation('Glass'), 's');
    await waitFor(() => expect(abbreviation('Glass')).not.toHaveAccessibleDescription(/Another unit/));
  });

  it('W26.4: what an import says about a record stands at its question also when the name is only written another way by now', async () => {
    const { imports, user } = await openAnswered();
    await startImport(user);
    await running();
    imports.log = [{ level: 'ERROR', code: 'ANSWER_ABBREVIATION_TAKEN', entity: 'UNIT', externalId: '2', recordName: 'GLASS',
      questionKey: 'UNIT:2:UNIT_ABBREVIATION', arguments: ['gl'] }];
    imports.steps.push(endAs('FAILED', { errors: 1 }));
    await nextReading();
    await waitFor(() => expect(abbreviation('Glass')).toHaveAccessibleDescription(/Another unit already has the abbreviation "gl"\./));
  });

  it.each([
    ['another record has the number now', { recordName: 'Glass' }, 'https://grocy.example.org'],
    ['the import read another Grocy', { recordName: 'Bottle' }, 'https://other.example.org'],
  ])('W26.4: what an import says about a record is not said of another one: %s', async (_name, said, sourceAddress) => {
    const { server, imports, user } = await openAnswered();
    const refuse = server.handlerFor('POST', RUN_PATH);
    loseStart(server);
    await startImport(user);
    await shown(/it knows of no new import/);
    server.on('POST', RUN_PATH, refuse);
    imports.questions = imports.questions.map((asked) => (asked.externalId === '2' ? { ...asked, recordName: 'Bottle' } : asked));
    await user.click(button('Read preview again'));
    await user.type(await onPage(() => screen.queryByRole('group', { name: 'Bottle' })).then(() => abbreviation('Bottle')), 'gl');
    imports.runs.push(underWay(3, 1, { startedBy: ALEX, startedAt: now(), sourceAddress }));
    await startImport(user);
    await running();
    imports.log = [{ level: 'ERROR', code: 'ANSWER_ABBREVIATION_TAKEN', entity: 'UNIT', externalId: '2', ...said,
      questionKey: 'UNIT:2:UNIT_ABBREVIATION', arguments: ['gl'] }];
    imports.steps.push(endAs('FAILED', { errors: 1, sourceAddress }));
    await nextReading();
    await waitFor(() => expect(within(step('4. Log')).getByText('Another unit already has the abbreviation "gl".')).toBeInTheDocument());
    expect(abbreviation('Bottle')).toHaveValue('gl');
    expect(abbreviation('Bottle')).not.toHaveAccessibleDescription(/Another unit/);
  });

  it('W26.4: after two lost starts with different answers a message claims none of them', async () => {
    const { server, imports, user } = await openAnswered();
    loseStart(server);
    await startImport(user);
    await shown(/it knows of no new import/);
    await user.type(abbreviation('Glass'), 'XX');
    loseStart(server, () => addRun(imports, underWay(3, 1, { startedBy: ALEX, startedAt: now() }))());
    await startImport(user);
    await running();
    imports.log = [{ level: 'ERROR', code: 'ANSWER_ABBREVIATION_TAKEN', entity: 'UNIT', externalId: '2', recordName: 'Glass',
      questionKey: 'UNIT:2:UNIT_ABBREVIATION', arguments: ['gl'] }];
    imports.steps.push(endAs('FAILED', { errors: 1 }));
    await nextReading();
    await waitFor(() => expect(abbreviation('Glass')).toHaveAccessibleDescription(
      /^The import said this about the answer it was started with, which may be another one than now: Another unit/));
    expect(abbreviation('Glass')).not.toBeInvalid();
  });

  it('W26.4: the server knows no new import: it can be started again, and the 409 of the next start may be about the own one', async () => {
    // the import before was the user's, too, a moment ago
    const { server, imports, user } = await openAnswered({ state: { runs: [run(2, { startedBy: ALEX, startedAt: now() })] } });
    const refuse = server.handlerFor('POST', RUN_PATH);
    loseStart(server);
    await startImport(user);
    await shown('The server did not answer the start, and it knows of no new import. You can start it again.');
    server.on('POST', RUN_PATH, refuse);
    imports.runs.push(underWay(3, 1, { startedBy: ALEX, startedAt: now() })); // the first start has arrived after all
    await startImport(user);
    await shown(/^The server did not answer your start\. The import shown here may be yours/);
    await running();
    expect(screen.queryByText(/^Your import was not started/)).not.toBeInTheDocument();
  });

  it('W26.4: a new run in the user\'s name may be theirs; what it says about the answers stands at the questions', async () => {
    const { server, imports, user } = await openAnswered({ state: { runs: [run(2)] } });
    loseStart(server, () => addRun(imports, underWay(3, 1, { startedBy: ALEX, startedAt: now() }))());
    await startImport(user);
    const note = /^The server did not answer your start\. The import shown here may be yours/;
    expect(step('3. Import')).toContainElement(await shown(note));
    await running();
    imports.log = [{ level: 'ERROR', code: 'ANSWER_ABBREVIATION_TAKEN', entity: 'UNIT', externalId: '2', recordName: 'Glass',
      questionKey: 'UNIT:2:UNIT_ABBREVIATION', arguments: ['gl'] }];
    imports.steps.push(endAs('FAILED', { errors: 1 }));
    await nextReading();
    await waitFor(() => expect(abbreviation('Glass')).toHaveAccessibleDescription(/Another unit already has the abbreviation "gl"\./));
    expect(step('4. Log')).toContainElement(await shown(note)); // it goes along with the run it is about
    await user.click(button('Read preview again'));
    await waitFor(() => expect(screen.queryByText(note)).not.toBeInTheDocument());
  });

  it('W26.4: when the runs cannot be read either nobody knows: the page offers to look again, not a second start', async () => {
    const { server, imports, user } = await openAnswered();
    const mend = breakRuns(server);
    loseStart(server, () => addRun(imports, underWay(1, 0, { startedBy: ALEX, startedAt: now() }))());
    await startImport(user);
    const text = /could not read whether an import has started\. Nobody knows yet/;
    const message = await shown(text);
    await waitFor(() => expect(document.activeElement).toContainElement(message));
    expect(screen.queryByRole('button', { name: 'Start import' })).not.toBeInTheDocument();
    await user.click(button('Look again'));
    await waitFor(() => expect(server.requestsTo('GET', RUNS_PATH).length).toBeGreaterThanOrEqual(3));
    await waitFor(() => expect(document.activeElement).toContainElement(screen.getByText(text)));
    mend();
    await user.click(button('Look again'));
    await shown(/^The server did not answer your start\. The import shown here may be yours/);
    await running();
    await waitFor(() => expect(screen.getByRole('heading', { name: '3. Import' })).toHaveFocus());
    expect(starts(server)).toBe(1);
  });

  it.each([
    ['an old one of the user, with the runs unread at opening', true, run(4, { startedBy: ALEX, startedAt: '2026-01-05T10:00:00Z' })],
    ['one that somebody else has started since', false, run(4, { startedAt: '2099-01-05T10:00:00Z' })],
  ])('W26.4: the newest import is %s: not known, never "yours"', async (_name, isUnread, newest) => {
    let mend: (() => void) | undefined;
    const { server, imports, user } = await openAnswered({ state: { runs: isUnread ? [newest] : [run(2)] },
      ...(isUnread ? { before: (fake: FakeServer) => {
        mend = breakRuns(fake);
      } } : {}) });
    mend?.();
    loseStart(server, () => {
      if (!isUnread) {
        imports.runs.push(newest);
      }
    });
    await startImport(user);
    await shown(/The newest import it knows cannot be recognised as yours, so it is not known whether yours has run/);
    expect(screen.queryByText(/may be yours/)).not.toBeInTheDocument();
    expect(screen.queryByText(/^The import has ended/)).not.toBeInTheDocument(); // its result is not shown as that of the start
    expect(screen.getByRole('link', { name: /^Last import: / })).toHaveAttribute('href', '/settings/system/imports/4');
  });

  it('W26.4: an import that has ended and cannot be recognised as the user\'s may have saved something: the preview is out of date', async () => {
    const { server, imports, user } = await openAnswered({ state: { runs: [run(2)] } });
    loseStart(server, addRun(imports, run(4, { startedAt: now() })));
    await startImport(user);
    await shown(/The newest import it knows cannot be recognised as yours/);
    await shown(/^This preview is out of date/);
    expect(screen.queryByRole('button', { name: 'Start import' })).not.toBeInTheDocument();
  });

  it('W26.4: an import of somebody else is under way: it is shown, without a word that it might be the user\'s', async () => {
    const { server, imports, user } = await openAnswered();
    loseStart(server, () => addRun(imports, underWay(3, 1, { startedAt: now() }))());
    await startImport(user);
    const note = /^An import that cannot be recognised as yours is under way/;
    await shown(note);
    expect(await running()).toHaveTextContent(/started by Kim/);
    imports.steps.push(endAs('COMPLETED', { stages: [{ stage: 'BASIC_MASTER_DATA', status: 'COMPLETED', counts: [counts('UNIT', 1)] }] }));
    await nextReading();
    await waitFor(() => expect(screen.queryByText(note)).not.toBeInTheDocument());
  });
});

describe('import, step 3: one message at a time (W26.3, Q-UX-3)', () => {
  const NOT_READABLE = 'Grocy could not be read. Checking the connection tells more.';
  const unreachable = { status: 'UNREACHABLE', newerThanTested: false } as const;
  const notReadable = () => screen.queryAllByText(NOT_READABLE);

  it('Q-UX-3, W26.4: a refused start, then a refused preview: only the preview says it', async () => {
    const { imports, user } = await openAnswered();
    imports.connection = unreachable;
    await startImport(user);
    expect(step('3. Import')).toContainElement(await shown(NOT_READABLE));
    await user.click(button('Read preview again'));
    await waitFor(() => expect(step('2. Preview')).toHaveTextContent(NOT_READABLE));
    expect(notReadable()).toHaveLength(1);
    expect(start()).toBeInTheDocument();
  });

  it('Q-UX-3, W26.4: a refused preview, then a refused start: only the start says it, each time', async () => {
    const { imports, user } = await openAnswered();
    imports.connection = unreachable;
    await user.click(button('Read preview again'));
    expect(step('2. Preview')).toContainElement(await shown(NOT_READABLE));
    for (let time = 0; time < 2; time += 1) {
      await startImport(user);
      await waitFor(() => expect(step('3. Import')).toHaveTextContent(NOT_READABLE));
      expect(notReadable()).toHaveLength(1);
    }
  });

  it('Q-UX-3, W26.4: a refused preview, then an import that fails: what was said of the preview is not said again after it', async () => {
    const { imports, user } = await openAnswered();
    imports.connection = unreachable;
    await user.click(button('Read preview again'));
    await shown(NOT_READABLE);
    imports.connection = { status: 'OK', newerThanTested: false };
    await startImport(user);
    await running();
    imports.steps.push(endAs('FAILED', { errors: 1 }));
    await nextReading();
    await shown(/^The import failed\./);
    expect(start()).toBeInTheDocument();
    expect(notReadable()).toHaveLength(0);
  });

  it('Q-UX-3, W26.4: a refused start, then an import found late that fails: its result alone is said', async () => {
    const hold = holdAnswers('GET', RUNS_PATH);
    const { imports, user } = await openAnswered({ hold, state: { runs: [] } });
    imports.connection = unreachable;
    await startImport(user);
    await shown(NOT_READABLE);
    imports.runs.push(underWay(5, 3));
    hold.open();
    await running();
    imports.steps.push(endAs('FAILED', { errors: 1 }));
    await nextReading();
    await shown(/^The import failed\./);
    expect(start()).toBeInTheDocument();
    expect(notReadable()).toHaveLength(0);
  });

  it('Q-UX-3, W26.4: while the page looks for a lost start it does not say beside it that the imports could not be read', async () => {
    let mend: (() => void) | undefined;
    const { server, user } = await openAnswered({ before: (fake) => {
      mend = breakRuns(fake);
    } });
    const unread = 'Whether an import is running could not be read.';
    await shown(unread);
    mend?.();
    const hold = holdAnswers('GET', RUNS_PATH);
    hold.before(server);
    loseStart(server);
    await startImport(user);
    await shown(/The page is looking whether the import has started/);
    expect(screen.queryByText(unread)).not.toBeInTheDocument();
    hold.open();
    await shown(/it knows of no new import/);
  });

  /** The first reading of the runs is still under way when the look for the lost start fails. */
  async function loseBeforeOpening() {
    const hold = holdAnswers('GET', RUNS_PATH);
    const page = await openAnswered({ hold });
    const mend = breakRuns(page.server);
    loseStart(page.server, addRun(page.imports, underWay(1, 1, { startedBy: ALEX, startedAt: now() })));
    return { ...page, hold, mend };
  }
  const UNREAD = /could not read whether an import has started\. Nobody knows yet/;

  it('Q-UX-3, W26.4: the import of a lost start read late is recognised, and "nobody knows" goes', async () => {
    const { user, hold, mend } = await loseBeforeOpening();
    await startImport(user);
    await shown(UNREAD);
    mend();
    hold.open();
    await shown(/^The server did not answer your start\. The import shown here may be yours/);
    await running();
    expect(screen.queryByText(UNREAD)).not.toBeInTheDocument();
  });

  it('Q-UX-3, W26.4: an import shown while a look for a lost start fails: when it ends one message says what is known', async () => {
    const { server, imports, user, hold } = await loseBeforeOpening();
    const look = holdAnswers('GET', RUNS_PATH);
    look.before(server);
    await startImport(user);
    await shown(/The page is looking whether the import has started/);
    hold.open();
    await running();
    look.open();
    await waitFor(() => expect(screen.queryByText(/The page is looking/)).not.toBeInTheDocument());
    imports.steps.push(endAs('FAILED', { errors: 1 }));
    await nextReading();
    await shown(/^The import shown here has ended; it could not be recognised as yours/);
    expect(screen.queryByText(UNREAD)).not.toBeInTheDocument();
  });
});
