import { screen, waitFor, within } from '@testing-library/vue';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { PROGRESS_REFRESH_MS } from '@/shared/composables/regularRefresh';
import { onPage, pageBecomes, removed, routeIs } from '@/test/events';
import { problemResponse } from '@/test/fakeServer';
import {
  abbreviation, answerGlass, button, nextReading, openImports, overview, readPreview, shown, startImport, step,
  useProgressClock,
} from '@/test/imports/importPages';
import { counts, endAs, progressTo, run, RUN_PATH, runPath, RUNS_PATH, underWay } from '@/test/imports/importServer';
import { switchLanguage } from '@/test/languageSwitch';
import { holdAnswers, rowsOf, sent } from '@/test/pageActions';

const running = (): Promise<HTMLElement> => shown(/^An import has been running since/);
const bar = (): HTMLElement => screen.getByRole('progressbar', { name: 'Progress' });
const messages = (): HTMLElement => screen.getByRole('table', { name: 'Messages' });
function show(state: DocumentVisibilityState): void {
  vi.spyOn(document, 'visibilityState', 'get').mockReturnValue(state);
  document.dispatchEvent(new Event('visibilitychange'));
}

beforeEach(useProgressClock);
afterEach(() => {
  vi.useRealTimers();
});

describe('import, steps 3 and 4: the run and its log (W26.4)', () => {
  it('W26.4: the start says what it will do, asks once, sends every answer shown, and nothing when the user says no', async () => {
    const { server, user } = await openImports();
    await readPreview(user);
    await answerGlass(user);
    expect(step('3. Import')).toHaveTextContent('New records: 5, changed: 1, left out: 1, not saved: 0.');
    expect(step('3. Import')).toHaveTextContent('https://grocy.example.org');
    await user.click(button('Start import'));
    const question = await onPage(() => screen.queryByRole('alertdialog', { name: 'Start the import?' }));
    expect(question).toHaveTextContent('creates 5 records and changes 1. Records imported before: Update. This cannot be undone.');
    await user.click(within(question).getByRole('button', { name: 'Not now' }));
    expect(server.requestsTo('POST', RUN_PATH)).toEqual([]);
    await startImport(user);
    await running();
    expect(await sent(server.requestsTo('POST', RUN_PATH)[0])).toEqual({ scope: ['MASTER_DATA', 'STOCK', 'PICTURES'], behaviour: 'UPDATE', answers: [
      { key: 'UNIT:2:UNIT_KIND', answer: 'PACKAGE' }, { key: 'UNIT:2:UNIT_ABBREVIATION', answer: 'gl' },
      { key: 'UNIT:2:UNIT_DECIMALS', answer: '1' }, { key: 'UNIT:3:UNIT_KIND', answer: 'COUNT' },
      { key: 'UNIT:3:UNIT_ABBREVIATION', answer: 'Can' }, { key: 'UNIT_CONVERSION:9:CONVERSION_OF_ONE', answer: 'LEAVE_OUT' },
      { key: 'LOCATION:5:LOCATION_TYPE', answer: 'NORMAL' }] });
    await waitFor(() => expect(screen.getByRole('heading', { name: '3. Import' })).toHaveFocus());
  });

  it('W26.4: the progress is read again until the run ends; then its result, log and link stand in step 4 and the answers are gone',
    async () => {
      const { server, imports, user } = await openImports();
      await readPreview(user);
      await answerGlass(user);
      await startImport(user);
      expect(await running()).toHaveTextContent(/started by Alex Example\. It goes on on the server if you leave this page\./);
      expect(step('2. Preview')).toHaveTextContent('what you have entered is kept');
      imports.steps.push(progressTo(4));
      await nextReading();
      await waitFor(() => expect(bar()).toHaveAttribute('value', '4'));
      expect(bar()).toHaveTextContent('4 of 11');
      imports.log = [{ level: 'INFO', code: 'RECOGNISED', entity: 'UNIT', externalId: '1', recordName: 'Piece', arguments: ['Piece'] }];
      imports.steps.push(progressTo(9), endAs('COMPLETED'));
      await nextReading();
      await nextReading();
      await shown(/^The import has ended\. Warnings: 0, errors: 0\.$/);
      expect(overview()).toEqual(['1. Connection Done', '2. Preview Not yet', '3. Import Not yet', '4. Log You are here *']);
      await waitFor(() => expect(rowsOf(messages())).toEqual([['Note', 'GrocMan already had "Piece"; it stays as it is.', 'Units', 'Piece']]));
      expect(screen.getByRole('link', { name: 'Open this log under "System"' })).toHaveAttribute('href', '/settings/system/imports/1');
      const readings = server.requestsTo('GET', runPath(1)).length;
      await vi.advanceTimersByTimeAsync(3 * PROGRESS_REFRESH_MS);
      expect(server.requestsTo('GET', runPath(1))).toHaveLength(readings);
      imports.remembered.set('UNIT:2:UNIT_ABBREVIATION', 'gls'); // told by another administrator since
      await readPreview(user);
      expect(abbreviation('Glass')).toHaveValue('gls');
      expect(abbreviation('Glass')).toHaveAccessibleDescription('Your answer from an earlier import.');
    });

  it('W26.4: a reading that fails keeps what is shown and says so until one succeeds; a hidden tab reads nothing', async () => {
    const { server, imports } = await openImports('/settings/import', { state: { runs: [underWay(5, 3)] } });
    await running();
    const answer = server.handlerFor('GET', runPath(5));
    server.on('GET', runPath(5), () => problemResponse(503, 'UNAVAILABLE', ''));
    await nextReading();
    await shown(/^The state of the import could not be read again/);
    expect(bar()).toHaveAttribute('value', '3');
    server.on('GET', runPath(5), answer);
    imports.steps.push(progressTo(6));
    await nextReading();
    await waitFor(() => expect(screen.queryByText(/^The state of the import could not be read again/)).not.toBeInTheDocument());
    const readings = server.requestsTo('GET', runPath(5)).length;
    show('hidden');
    await vi.advanceTimersByTimeAsync(5 * PROGRESS_REFRESH_MS);
    expect(server.requestsTo('GET', runPath(5))).toHaveLength(readings);
    imports.steps.push(endAs('INTERRUPTED'));
    show('visible');
    await shown(/^The import was interrupted because GrocMan was stopped\. Nothing of the stage under way was saved, except the product pictures it had already taken over\. Start the import again\./);
  });

  it('W26.4: who opens the page while an import is under way sees it, whoever started it, and gets no preview or start', async () => {
    const { server, imports, user } = await openImports('/settings/import', { state: { runs: [run(2), underWay(5, 3)] } });
    expect(await running()).toHaveTextContent(/started by Kim/);
    expect(overview()[2]).toBe('3. Import You are here *');
    expect(screen.queryByRole('button', { name: 'Read preview' })).not.toBeInTheDocument();
    expect(server.requestsTo('POST', RUN_PATH)).toEqual([]);
    await switchLanguage(server, user, 'Deutsch');
    await shown(/^Seit .* läuft ein Import, gestartet von Kim\. Er läuft auf dem Server weiter/);
    imports.steps.push(endAs('COMPLETED_WITH_WARNINGS', { warnings: 2 }));
    await nextReading();
    await shown(/^Der Import ist beendet\. Sehen Sie sich die Warnungen unten an\. Warnungen: 2, Fehler: 0\.$/);
  });

  it('W26.4: 409: another import was faster; it is shown in place of the own one, and the answers stay for the next preview', async () => {
    const { imports, user } = await openImports();
    await readPreview(user);
    await answerGlass(user);
    imports.runs.push(underWay(5, 3));
    await startImport(user);
    await shown('Your import was not started: another one was already under way. It is shown here.');
    expect(await running()).toHaveTextContent(/started by Kim/);
    imports.steps.push(endAs('COMPLETED'));
    await nextReading();
    await shown(/^This preview is out of date/);
    expect(abbreviation('Glass')).toHaveValue('gl');
    expect(screen.queryByRole('button', { name: 'Start import' })).not.toBeInTheDocument();
    expect(screen.queryByText(/^Your import was not started/)).not.toBeInTheDocument(); // it is over with that import
  });

  it('W26.4: 422 and 400 are said where they belong, and nothing is lost', async () => {
    const { server, imports, user } = await openImports();
    await readPreview(user);
    await answerGlass(user);
    imports.connection = { status: 'UNREACHABLE', newerThanTested: false };
    await startImport(user);
    await waitFor(() => expect(step('3. Import'))
      .toHaveTextContent('Grocy could not be read. Checking the connection tells more.'));
    server.on('POST', RUN_PATH, () => problemResponse(400, 'VALIDATION_FAILED', 'Invalid input.', { errors: [
      { field: 'answers[1].key', code: 'DUPLICATE', message: 'This entry occurs twice.' }] }));
    await startImport(user);
    await waitFor(() => expect(abbreviation('Glass')).toHaveAccessibleDescription(/This entry occurs twice\./));
    await waitFor(() => expect(abbreviation('Glass')).toHaveFocus());
    expect(abbreviation('Glass')).toHaveValue('gl');
  });

  it('W26.4: the server counts the answers that were sent: a refused one is shown at its question when an empty one comes before it',
    async () => {
      const text = { entity: 'UNIT' as const, code: 'UNIT_ABBREVIATION', form: 'TEXT' as const, maxLength: 20, answeredBefore: false };
      const { server, user } = await openImports('/settings/import', { state: { questions: [
        { ...text, externalId: '7', recordName: 'Tin', required: false }, { ...text, externalId: '2', recordName: 'Glass', required: true }] } });
      await readPreview(user);
      await answerGlass(user);
      server.on('POST', RUN_PATH, () => problemResponse(400, 'VALIDATION_FAILED', 'Invalid input.', { errors: [
        { field: 'answers[0].answer', code: 'INVALID', message: 'This is not usable.' }] }));
      await startImport(user);
      await waitFor(() => expect(abbreviation('Glass')).toHaveAccessibleDescription(/This is not usable\./));
      expect(abbreviation('Tin')).not.toHaveAccessibleDescription();
      expect(await sent(server.requestsTo('POST', RUN_PATH)[0])).toMatchObject({ answers: [{ key: 'UNIT:2:UNIT_ABBREVIATION', answer: 'gl' }] });
    });

  it('W26.4: a failed import saves nothing: the answers are back, what the log says about one stands at its question too', async () => {
    const { imports, user } = await openImports();
    await readPreview(user);
    await answerGlass(user);
    await startImport(user);
    await running();
    imports.log = [{ level: 'ERROR', code: 'ANSWER_ABBREVIATION_TAKEN', entity: 'UNIT', externalId: '2', recordName: 'Glass',
      questionKey: 'UNIT:2:UNIT_ABBREVIATION', arguments: ['gl'] }];
    imports.steps.push(endAs('FAILED', { errors: 1 }));
    await nextReading();
    expect(await onPage(() => within(step('4. Log')).queryByRole('alert'))).toHaveTextContent(
      /^The import failed\. Nothing of a failed stage was saved, except the product pictures it had already taken over\. .* Warnings: 0, errors: 1\.$/);
    await waitFor(() => expect(abbreviation('Glass')).toHaveAccessibleDescription(/Another unit already has the abbreviation "gl"\./));
    expect(abbreviation('Glass')).toHaveValue('gl');
    await waitFor(() => expect(rowsOf(messages())).toHaveLength(1));
    await user.type(abbreviation('Glass'), 's');
    await waitFor(() => expect(abbreviation('Glass')).not.toHaveAccessibleDescription(/Another unit/));
    await startImport(user);
    await running();
    expect(imports.runs).toHaveLength(2);
  });

  it('W26.4: after a failed import the answers are unsaved input again: leaving asks, and the next preview keeps them', async () => {
    const { imports, router, user } = await openImports();
    await readPreview(user);
    await answerGlass(user);
    await startImport(user);
    await running();
    imports.steps.push(endAs('FAILED', { errors: 1 }));
    await nextReading();
    await shown(/^The import failed\./);
    await user.click(screen.getByRole('link', { name: 'All import logs' }));
    const question = await onPage(() => screen.queryByRole('alertdialog', { name: 'Discard changes?' }));
    await user.click(within(question).getByRole('button', { name: 'Keep editing' }));
    expect(router.currentRoute.value.name).toBe('settingsImport');
    await removed(question);
    await user.click(button('Read preview again'));
    await waitFor(() => expect(imports.runs[0]?.status).toBe('FAILED'));
    await shown(/^Read from/);
    expect(abbreviation('Glass')).toHaveValue('gl');
    expect(abbreviation('Glass')).not.toHaveAccessibleDescription(/earlier import/);
    // what came back after the failure still belongs to the question as it was asked
    imports.questions = imports.questions.map((asked) => (asked.externalId === '2' ? { ...asked, recordName: 'Bottle' } : asked));
    await user.click(button('Read preview again'));
    await shown(/^Answers of yours that no longer fitted and were removed: 1\./);
    expect(abbreviation('Bottle')).toHaveValue('');
  });

  it('W26.4: an own import that failed after a completed stage makes the preview outdated; one that saved nothing does not', async () => {
    const { imports, user } = await openImports();
    await readPreview(user);
    await answerGlass(user);
    await startImport(user);
    await running();
    imports.steps.push(endAs('FAILED', { errors: 1 }));
    await nextReading();
    await shown(/^The import failed\./);
    expect(screen.queryByText(/^This preview is out of date/)).not.toBeInTheDocument();
    await startImport(user);
    await running();
    imports.steps.push(endAs('FAILED', { errors: 1, stages: [
      { stage: 'BASIC_MASTER_DATA', status: 'COMPLETED', counts: [counts('UNIT', 6, { created: 6 })] },
      { stage: 'PRODUCTS', status: 'FAILED', counts: [counts('STORE', 2, { failed: 2 })] }] }));
    await nextReading();
    await shown(/^This preview is out of date/);
    expect(screen.queryByRole('button', { name: 'Start import' })).not.toBeInTheDocument();
    expect(abbreviation('Glass')).toHaveValue('gl');
  });

  const master = { stage: 'BASIC_MASTER_DATA', counts: [counts('UNIT', 6, { unchanged: 6 })] } as const;
  const pictures = { stage: 'PICTURES', status: 'FAILED' } as const;
  it.each([
    ['failed while it took over pictures, some of which it had saved', 'FAILED', true,
      [{ ...pictures, counts: [counts('PICTURE', 9, { created: 4, failed: 5 })] }]],
    ['failed while it took over pictures, one of which it had replaced', 'FAILED', true,
      [{ ...pictures, counts: [counts('PICTURE', 9, { updated: 1, failed: 8 })] }]],
    ['was interrupted: the counts can be older than what was saved', 'INTERRUPTED', true,
      [{ ...pictures, status: 'INTERRUPTED', counts: [counts('PICTURE', 9)] }]],
    ['failed after a stage that changed nothing, which has kept the answers', 'FAILED', true,
      [{ ...master, status: 'COMPLETED' }, { ...pictures, counts: [counts('PICTURE', 9, { failed: 9 })] }]],
    ['failed before the first picture', 'FAILED', false, [{ ...pictures, counts: [counts('PICTURE', 9, { failed: 9 })] }]],
    ['failed in its first stage, the others did not run', 'FAILED', false,
      [{ stage: 'BASIC_MASTER_DATA', status: 'FAILED', counts: [counts('UNIT', 6, { failed: 6 })] }, { ...pictures, status: 'NOT_RUN', counts: [] }]],
  ] as const)('W26.2, W26.3, FM-IMP-5: the preview is out of date after an import that may have saved something: one that %s', async (_name, status, isOutdated, stages) => {
    const { imports, user } = await openImports();
    await readPreview(user);
    await answerGlass(user);
    await startImport(user);
    await running();
    imports.steps.push(endAs(status, { stages: stages.map((stage) => ({ ...stage, counts: [...stage.counts] })) }));
    await nextReading();
    await shown(status === 'FAILED' ? /^The import failed\./ : /^The import was interrupted/);
    expect(screen.queryAllByText(/^This preview is out of date/)).toHaveLength(isOutdated ? 1 : 0);
    expect(screen.queryAllByRole('button', { name: 'Start import' })).toHaveLength(isOutdated ? 0 : 1);
    expect(abbreviation('Glass')).toHaveValue('gl');
  });

  it('W26.3: an import of somebody else that saved nothing leaves the preview as it is', async () => {
    const { imports, user } = await openImports();
    await readPreview(user);
    await answerGlass(user);
    imports.runs.push(underWay(5, 3));
    await startImport(user);
    await running();
    imports.steps.push(endAs('FAILED', { errors: 1 }));
    await nextReading();
    await shown(/^The import failed\./);
    expect(button('Start import')).toBeInTheDocument();
    expect(screen.queryByText(/^This preview is out of date/)).not.toBeInTheDocument();
  });

  it('Q-UX-1: a focus in the counts of the running import stays on the page when it ends, in its step and on the page of the log', async () => {
    const region = () => onPage(() => screen.queryByRole('region', { name: /what the import did$/ }));
    const state = { runs: [underWay(5, 3)] };
    const page = await openImports('/settings/import', { state });
    (await region()).focus();
    page.imports.steps.push(progressTo(6));
    await nextReading();
    await waitFor(() => expect(bar()).toHaveAttribute('value', '6'));
    expect(await region()).toHaveFocus();
    page.imports.steps.push(endAs('COMPLETED'));
    await nextReading();
    await shown(/^The import has ended\./);
    await waitFor(() => expect(step('3. Import')).toHaveFocus());
    page.imports.runs.push(underWay(6, 3));
    await page.router.push('/settings/system/imports/6');
    await shown(/^An import has been running since/);
    (await region()).focus();
    page.imports.steps.push(endAs('COMPLETED'));
    await nextReading();
    await shown(/^The import has ended\./);
    await waitFor(() => expect(screen.getByRole('heading', { level: 1 })).toHaveFocus());
  });

  it('W26.4: leaving waits for the answer to the start; the run goes on, and coming back shows it', async () => {
    const hold = holdAnswers('POST', RUN_PATH);
    const { router, user } = await openImports('/settings/import', { hold });
    await readPreview(user);
    await answerGlass(user);
    await startImport(user);
    await user.click(screen.getByRole('link', { name: 'All import logs' }));
    expect(router.currentRoute.value.name).toBe('settingsImport');
    hold.open();
    await routeIs(router, ({ name }) => expect(name).toBe('settingsSystemImports'));
    expect(screen.queryByRole('alertdialog')).not.toBeInTheDocument();
    await router.push('/settings/import');
    await running();
  });

  it('W26.4: the log is filtered by importance and kind of record, and read again in another language', async () => {
    const { server, imports, user } = await openImports('/settings/import', { state: { runs: [underWay(5, 3)] } });
    imports.log = [{ level: 'WARNING', code: 'NAME_TAKEN', entity: 'STORE', externalId: '1', recordName: 'Mill', arguments: ['Mill'] },
      { level: 'WARNING', code: 'PLURAL_NOT_USABLE', entity: 'UNIT', externalId: '3', recordName: 'Can' },
      { level: 'INFO', code: 'GONE_IN_SOURCE', entity: 'UNIT', arguments: ['2'] }];
    imports.steps.push(endAs('COMPLETED_WITH_WARNINGS', { warnings: 2 }));
    await running();
    await nextReading();
    await onPage(() => screen.queryByRole('table', { name: 'Messages' }));
    await waitFor(() => expect(rowsOf(messages())).toHaveLength(3));
    await user.selectOptions(screen.getByRole('combobox', { name: 'Importance' }), 'WARNING');
    await waitFor(() => expect(rowsOf(messages())).toHaveLength(2));
    await user.selectOptions(screen.getByRole('combobox', { name: 'Kind of record' }), 'UNIT');
    await waitFor(() => expect(rowsOf(messages()).map((row) => row[3])).toEqual(['Can']));
    await switchLanguage(server, user, 'Deutsch');
    await pageBecomes(() => expect(rowsOf(screen.getByRole('table', { name: 'Meldungen' })).map((row) => row[1]))
      .toEqual(['Die Mehrzahl ist zu lang oder enthält Zeichen, die GrocMan nicht annimmt; sie wird nicht übernommen.']));
  });

  it('W26.4: an import of the past is only linked; if the runs cannot be read the page says so, with a second try', async () => {
    const { server, user } = await openImports('/settings/import', { state: { runs: [run(3, { status: 'FAILED' })] },
      before: (fake) => {
        const answer = fake.handlerFor('GET', RUNS_PATH);
        let isFirst = true;
        fake.on('GET', RUNS_PATH, (request) => {
          const refused = isFirst;
          isFirst = false;
          return refused ? problemResponse(503, 'UNAVAILABLE', '') : answer(request);
        });
      } });
    await shown('Whether an import is running could not be read.');
    await user.click(within(step('3. Import')).getByRole('button', { name: 'Try again' }));
    expect(await onPage(() => screen.queryByRole('link', { name: /^Last import: .*, Failed$/ })))
      .toHaveAttribute('href', '/settings/system/imports/3');
    expect(screen.queryByRole('table', { name: 'Messages' })).not.toBeInTheDocument();
    expect(server.requestsTo('GET', RUNS_PATH)).toHaveLength(2);
  });

  it('Q-UX-1: preview, answer and start with the keyboard only', async () => {
    const { user } = await openImports();
    (await onPage(() => screen.queryByRole('button', { name: 'Read preview' }))).focus();
    await user.keyboard('{Enter}');
    await shown(/^Read from/);
    await waitFor(() => expect(button('Read preview again')).toHaveFocus());
    while (document.activeElement !== abbreviation('Glass')) {
      await user.tab();
    }
    await user.keyboard('gl{Enter}');
    expect(screen.queryByRole('alertdialog')).not.toBeInTheDocument(); // Enter in an answer starts nothing
    while (document.activeElement !== button('Start import')) {
      await user.tab();
    }
    await user.keyboard('{Enter}');
    const question = await onPage(() => screen.queryByRole('alertdialog', { name: 'Start the import?' }));
    await waitFor(() => expect(question).toContainElement(document.activeElement as HTMLElement));
    while (document.activeElement?.textContent.trim() !== 'Start import') {
      await user.tab();
    }
    await user.keyboard('{Enter}');
    await running();
    await waitFor(() => expect(screen.getByRole('heading', { name: '3. Import' })).toHaveFocus());
    expect(screen.queryByRole('group', { name: 'Glass' })).not.toBeInTheDocument();
  });
});
