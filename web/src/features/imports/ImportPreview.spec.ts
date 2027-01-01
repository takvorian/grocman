import { screen, waitFor, within } from '@testing-library/vue';
import { describe, expect, it } from 'vitest';
import { onPage, pageBecomes, routeIs } from '@/test/events';
import {
  abbreviation, answerGlass, button, openImports, overview, readPreview, record, shown, startImport, step,
} from '@/test/imports/importPages';
import { grocyHousehold, PREVIEW_PATH, RUN_PATH } from '@/test/imports/importServer';
import { problemResponse } from '@/test/fakeServer';
import { switchLanguage } from '@/test/languageSwitch';
import { holdAnswers, replace, rowsOf, sent } from '@/test/pageActions';

const decimals = (name: string): HTMLElement => within(record(name)).getByRole('textbox', { name: /How many decimal places/ });
const kind = (name: string): HTMLElement => within(record(name)).getByRole('combobox', { name: /What kind of unit/ });

describe('import, step 2: the preview (W26.3)', () => {
  it('W26.3: is read on demand only, with scope and behaviour, and says in its heads what the numbers mean', async () => {
    const { server, user } = await openImports();
    await onPage(() => screen.queryByRole('button', { name: 'Read preview' }));
    expect(server.requestsTo('POST', PREVIEW_PATH)).toEqual([]);
    await readPreview(user);
    expect(await sent(server.requestsTo('POST', PREVIEW_PATH)[0])).toEqual({ scope: ['MASTER_DATA', 'STOCK', 'PICTURES'], behaviour: 'UPDATE' });
    const table = screen.getByRole('table', { name: 'Basic master data: what an import would do' });
    expect(within(table).getAllByRole('columnheader').map((head) => head.textContent.trim())).toEqual(
      ['Kind of record', 'Read in Grocy', 'To be created', 'To be changed', 'Same already', 'Left out', 'Not saved']);
    expect(rowsOf(table)).toEqual([
      ['Units', '6', '2', '0', '4', '0', '0'], ['Unit conversions', '2', '1', '0', '0', '1', '0'],
      ['Locations', '3', '2', '1', '0', '0', '0']]);
    expect(overview()).toEqual(['1. Connection Done', '2. Preview Done', '3. Import You are here *', '4. Log Not yet']);
  });

  it('W26.3: more than 500 hints stay readable: closed groups, equal texts once, and how many are left out', async () => {
    const hints = Array.from({ length: 620 }, (_none, index) => ({ level: 'WARNING' as const, code: 'DESCRIPTION_SHORTENED',
      entity: 'UNIT' as const, externalId: String(index), recordName: `Unit ${index}`, arguments: [index < 300 ? '500' : String(index)] }));
    const { user } = await openImports('/settings/import', { state: { hints: [{ level: 'WARNING', code: 'SOURCE_ADDRESS_CHANGED',
      arguments: ['https://a.example.org', 'https://b.example.org'] }, ...hints] } });
    await readPreview(user);
    const group = screen.getByText('Warning – Units (499)').closest('details');
    expect(group).not.toHaveAttribute('open');
    expect(within(group as HTMLElement).getAllByRole('listitem', { hidden: true })).toHaveLength(200); // 1 + 199 texts of their own
    expect(screen.getByText('121 more hints are not shown here. The log names all of them after the import.')).toBeInTheDocument();
    expect(screen.getByText(/The records known so far came from https:\/\/b\.example\.org/)).toBeVisible();
  });

  it('W26.3: a short group of warnings is open, notes are closed; a hint about a question stands at it while the proposal counts', async () => {
    const { user } = await openImports();
    await readPreview(user);
    expect(screen.getByText('Warning – Unit conversions (1)').closest('details')).toHaveAttribute('open');
    expect(screen.getByText('Note – Units (1)').closest('details')).not.toHaveAttribute('open');
    const conversion = within(record('Can → Piece')).getByRole('combobox', { name: /Is 1 Can really the same amount as 1 Piece/ });
    expect(conversion).toHaveAccessibleDescription(/Proposal\. Left out: a conversion with factor 1/);
    await user.selectOptions(conversion, 'TAKE');
    expect(conversion).not.toHaveAccessibleDescription(/Left out/);
  });

  it('W26.3: the questions of a record stand together, in the form the server names, with the proposal marked until changed', async () => {
    const { user } = await openImports();
    await readPreview(user);
    expect(kind('Glass')).toHaveDisplayValue('Package');
    expect(kind('Glass')).toHaveAccessibleDescription('Proposal.');
    expect(kind('Can')).toHaveAccessibleDescription('Your answer from an earlier import.');
    expect(within(record('Glass')).getByLabelText(/How many decimal places/)).toHaveAccessibleDescription(/From 0 to 4\./);
    expect(abbreviation('Glass')).toBeRequired();
    expect(step('2. Preview')).toHaveTextContent('Answers still needed: 1');
    await user.selectOptions(kind('Can'), 'WEIGHT');
    expect(kind('Can')).toHaveAccessibleDescription('Answer from an earlier import: Count.');
    const cellar = within(record('Cellar')).getByRole('combobox');
    expect(cellar).not.toBeRequired();
    await replace(user, abbreviation('Glass'), 'a'.repeat(21));
    await user.tab();
    await waitFor(() => expect(abbreviation('Glass')).toHaveAccessibleDescription(/20/));
  });

  it('W26.3: a missing answer is named before the start, takes the focus, and nothing is sent', async () => {
    const { server, user } = await openImports();
    await readPreview(user);
    expect(step('3. Import')).toHaveTextContent(
      'Answers still needed: 1. The next one: Glass – What is the abbreviation of this unit?');
    await user.click(button('Start import'));
    await waitFor(() => expect(abbreviation('Glass')).toHaveFocus());
    expect(abbreviation('Glass')).toBeInvalid();
    expect(screen.getByText('Please correct the marked fields.')).toBeInTheDocument();
    expect(screen.queryByRole('alertdialog')).not.toBeInTheDocument();
    expect(server.requestsTo('POST', RUN_PATH)).toEqual([]);
  });

  it('W26.3: a change of the behaviour makes it outdated, also when it is changed back; the answers are kept when it is read again',
    async () => {
      const { user } = await openImports();
      await readPreview(user);
      await answerGlass(user);
      await user.selectOptions(kind('Can'), 'WEIGHT');
      await user.click(screen.getByRole('radio', { name: 'Leave as they are' }));
      await user.click(screen.getByRole('radio', { name: 'Update' }));
      expect(await shown(/^This preview is out of date/)).toBeInTheDocument();
      expect(screen.queryByRole('button', { name: 'Start import' })).not.toBeInTheDocument();
      expect(step('3. Import')).toHaveTextContent('The preview is out of date. Read it again (step 2) to start the import.');
      await user.click(button('Read preview again'));
      await onPage(() => screen.queryByRole('button', { name: 'Start import' }));
      expect([abbreviation('Glass'), kind('Can')].map((field) => (field as HTMLInputElement).value)).toEqual(['gl', 'WEIGHT']);
      expect(screen.queryByText(/^This preview is out of date/)).not.toBeInTheDocument();
    });

  it('W26.3: a saved connection makes it outdated; an answer to a choice that is gone is not kept', async () => {
    const { imports, user } = await openImports();
    await readPreview(user);
    await user.selectOptions(kind('Can'), 'WEIGHT');
    imports.questions = grocyHousehold().questions.map((asked) => (asked.externalId === '3' && asked.code === 'UNIT_KIND'
      ? { ...asked, choices: ['VOLUME', 'COUNT'] } : asked));
    await user.click(button('Change'));
    await user.type(screen.getByLabelText('New value for API key of Grocy'), 'next');
    await user.click(button('Save'));
    await shown(/^This preview is out of date/);
    await user.click(button('Read preview again'));
    await onPage(() => screen.queryByRole('button', { name: 'Start import' }));
    expect(kind('Can')).toHaveDisplayValue('Count');
    expect(await shown(/^Answers of yours that no longer fitted and were removed: 1\./)).toBeInTheDocument();
  });

  it.each([
    ['another record under the same number', { recordName: 'Bottle' }, undefined],
    ['the same name in another Grocy', {}, 'https://other.example.org'],
  ])('W26.3: an answer belongs to the question as it was asked: %s does not get it, and the page says so', async (_name, change, address) => {
    const { server, imports, user } = await openImports();
    await readPreview(user);
    await answerGlass(user);
    await user.selectOptions(kind('Glass'), 'VOLUME');
    await user.selectOptions(kind('Can'), 'WEIGHT');
    imports.questions = grocyHousehold().questions.map((asked) => (asked.externalId === '2' ? { ...asked, ...change } : asked));
    if (address !== undefined) {
      server.settings = server.settings.map((setting) => (setting.secret ? setting : { ...setting, value: address }));
    }
    await user.click(button('Read preview again'));
    const removed = address === undefined ? 2 : 3; // another Grocy: the answer about "Can" goes as well
    const note = await shown(new RegExp(`^Answers of yours that no longer fitted and were removed: ${removed}\\.`));
    expect(note.closest('[role="status"]')).toBeInTheDocument();
    const name = 'recordName' in change ? 'Bottle' : 'Glass';
    expect(abbreviation(name)).toHaveValue('');
    expect(kind(name)).toHaveDisplayValue('Package');
    expect(kind('Can')).toHaveDisplayValue(address === undefined ? 'Weight' : 'Count');
    expect(step('2. Preview')).toHaveTextContent('Answers still needed: 1');
    await user.click(button('Start import'));
    await waitFor(() => expect(abbreviation(name)).toHaveFocus());
    expect(server.requestsTo('POST', RUN_PATH)).toEqual([]);
    await user.click(button('Read preview again'));
    await waitFor(() => expect(screen.queryByText(/^Answers of yours that no longer fitted/)).not.toBeInTheDocument()); // once
    expect(abbreviation(name)).toHaveValue('');
  });

  /** The preview is read again when the household is this one. */
  async function readAgain(page: Awaited<ReturnType<typeof openImports>>, change: (asked: Asked) => Asked) {
    page.imports.questions = page.imports.questions.map(change);
    const before = page.server.requestsTo('POST', PREVIEW_PATH).length;
    await page.user.click(button('Read preview again'));
    await waitFor(() => expect(page.server.requestsTo('POST', PREVIEW_PATH)).toHaveLength(before + 1));
    await waitFor(() => expect(button('Read preview again')).not.toHaveAttribute('aria-busy', 'true'));
  }
  type Asked = ReturnType<typeof grocyHousehold>['questions'][number];
  const named = (externalId: string, recordName: string) => (asked: Asked): Asked =>
    (asked.externalId === externalId ? { ...asked, recordName } : asked);
  const removedNote = () => screen.queryByText(/^Answers of yours that no longer fitted/);

  it('W26.3: an answer stays when the record is only written another way, as the server compares names', async () => {
    const page = await openImports();
    await readPreview(page.user);
    await answerGlass(page.user);
    await readAgain(page, named('2', '  GLÀSS '));
    expect(within(screen.getByRole('group', { name: 'GLÀSS' })).getByRole('textbox', { name: /What is the abbreviation/ })).toHaveValue('gl');
    expect(removedNote()).not.toBeInTheDocument();
  });

  it('W26.3: a field the user has emptied stays empty for the same question, also when it was empty at first and a proposal comes', async () => {
    const page = await openImports();
    await readPreview(page.user);
    await page.user.clear(abbreviation('Can')); // proposed: "Can"
    await answerGlass(page.user);
    await page.user.clear(abbreviation('Glass')); // no proposal
    await readAgain(page, (asked) => (asked.externalId === '2' && asked.code === 'UNIT_ABBREVIATION' ? { ...asked, proposal: 'gls' } : asked));
    expect(abbreviation('Can')).toHaveValue('');
    expect(abbreviation('Glass')).toHaveValue('');
    expect(step('2. Preview')).toHaveTextContent('Answers still needed: 2');
    expect(removedNote()).not.toBeInTheDocument();
    await readAgain(page, (asked) => asked);
    expect(abbreviation('Glass')).toHaveValue(''); // still
  });

  it('W26.3: a choice that is taken back stays without an answer when a proposal comes', async () => {
    const jar: Asked = { entity: 'UNIT', externalId: '7', recordName: 'Jar', code: 'UNIT_KIND', form: 'CHOICE', choices: ['WEIGHT', 'COUNT'],
      enumName: 'UnitKind', required: false, answeredBefore: false };
    const page = await openImports('/settings/import', { state: { questions: [jar] } });
    await readPreview(page.user);
    await page.user.selectOptions(kind('Jar'), 'COUNT');
    await page.user.selectOptions(kind('Jar'), 'No answer');
    await readAgain(page, (asked) => ({ ...asked, proposal: 'WEIGHT' }));
    expect(kind('Jar')).toHaveDisplayValue('No answer');
    expect(kind('Jar')).toHaveAccessibleDescription('Without an answer this applies: Weight.');
    expect(removedNote()).not.toBeInTheDocument();
  });

  it('W26.3: a field nobody touched, or that holds the proposal again, takes the new proposal', async () => {
    const page = await openImports();
    await readPreview(page.user);
    await page.user.type(abbreviation('Can'), 's');
    await page.user.type(abbreviation('Can'), '{Backspace}');
    await readAgain(page, (asked) => (asked.code === 'UNIT_ABBREVIATION' ? { ...asked, proposal: 'new' } : asked));
    expect(abbreviation('Can')).toHaveValue('new');
    expect(abbreviation('Glass')).toHaveValue('new');
  });

  it('W26.3: a field back at its proposal is as if nobody had touched it: empty later, for want of a proposal, it takes the next', async () => {
    const page = await openImports();
    await readPreview(page.user);
    await page.user.type(abbreviation('Can'), 's{Backspace}');
    const isCan = (asked: Asked) => asked.externalId === '3' && asked.code === 'UNIT_ABBREVIATION';
    await readAgain(page, (asked) => {
      const { proposal, ...unanswered } = asked;
      return isCan(asked) && proposal !== undefined ? unanswered : asked;
    });
    expect(abbreviation('Can')).toHaveValue('');
    await readAgain(page, (asked) => (isCan(asked) ? { ...asked, proposal: 'new' } : asked));
    expect(abbreviation('Can')).toHaveValue('new');
  });

  it('W26.3: an emptied field ends with its question, and is no answer that was removed', async () => {
    const page = await openImports();
    await readPreview(page.user);
    await page.user.clear(abbreviation('Can'));
    await readAgain(page, named('3', 'Bottle'));
    expect(abbreviation('Bottle')).toHaveValue('Can'); // the proposal for the other record
    expect(removedNote()).not.toBeInTheDocument();
  });

  it('W26.3: settings changed while it is read make it outdated at once', async () => {
    const hold = holdAnswers('POST', PREVIEW_PATH);
    const { user } = await openImports('/settings/import', { hold });
    await user.click(await onPage(() => screen.queryByRole('button', { name: 'Read preview' })));
    await shown('Grocy is being read …');
    await user.click(screen.getByRole('radio', { name: 'Leave as they are' }));
    hold.open();
    await shown(/^This preview is out of date/);
    expect(screen.queryByRole('button', { name: 'Start import' })).not.toBeInTheDocument();
  });

  it('W26.3: a refusal is said beside the preview shown before, which stays; a lost answer has a text of its own', async () => {
    const { server, imports, user } = await openImports();
    await readPreview(user);
    imports.connection = { status: 'TIMEOUT', newerThanTested: false };
    await user.click(button('Read preview again'));
    await shown('Grocy could not be read. Checking the connection tells more.');
    expect(record('Glass')).toBeInTheDocument();
    server.on('POST', PREVIEW_PATH, () => problemResponse(503, 'UNAVAILABLE', ''));
    await user.click(button('Read preview again'));
    await shown('The preview could not be read. Please try again.');
  });

  it('W26.3: answers are unsaved input: leaving asks, a preview without any does not', async () => {
    const { router, user } = await openImports();
    await readPreview(user);
    await answerGlass(user);
    await user.click(screen.getByRole('link', { name: 'All import logs' }));
    const question = await onPage(() => screen.queryByRole('alertdialog', { name: 'Discard changes?' }));
    await user.click(within(question).getByRole('button', { name: 'Keep editing' }));
    expect(abbreviation('Glass')).toHaveValue('gl');
    await user.clear(abbreviation('Glass'));
    await user.click(screen.getByRole('link', { name: 'All import logs' }));
    await routeIs(router, ({ name }) => expect(name).toBe('settingsSystemImports'));
  });

  it('Q-I18N-3: after a language switch the preview stays, says that its texts are in the other language, and keeps the answers', async () => {
    const { server, user } = await openImports();
    await readPreview(user);
    await answerGlass(user);
    await switchLanguage(server, user, 'Deutsch');
    await shown(/^Rückfragen und Hinweise stehen noch in der Sprache/);
    expect(server.requestsTo('POST', PREVIEW_PATH)).toHaveLength(1);
    // Only what the server wrote is marked; the page's own hints and errors beside it are in the present language
    const label = (field: HTMLElement) => (field as HTMLInputElement).labels?.[0];
    expect([abbreviation('Glass'), kind('Glass'), decimals('Glass')].map((field) => label(field)?.getAttribute('lang')))
      .toEqual(['en', 'en', 'en']);
    expect(abbreviation('Glass').closest('[lang]')).toHaveAttribute('lang', 'de');
    expect(within(kind('Glass')).getByRole('option', { name: 'Package' })).toHaveAttribute('lang', 'en');
    const conversion = within(record('Can → Piece')).getByRole('combobox');
    const hint = document.getElementById(conversion.getAttribute('aria-describedby') ?? '') as HTMLElement;
    expect(within(hint).getByText(/^Left out: a conversion/)).toHaveAttribute('lang', 'en');
    expect(within(hint).getByText(/^Vorschlag\./).closest('[lang]')).toHaveAttribute('lang', 'de');
    await user.clear(abbreviation('Glass'));
    await user.tab();
    const error = await onPage(() => within(record('Glass')).queryByRole('alert'));
    expect(error.closest('[lang]')).toHaveAttribute('lang', 'de');
    await answerGlass(user);
    await user.click(button('Vorschau neu einlesen'));
    const field = await onPage(() => within(record('Glass')).queryByRole('textbox', { name: /Abkürzung/ }));
    expect(field).toHaveValue('gl');
    expect(screen.queryByText(/nicht mehr passten/)).not.toBeInTheDocument();
    expect(screen.queryByText(/^Rückfragen und Hinweise stehen noch/)).not.toBeInTheDocument();
  });

  it('W26.3: a proposal that is not among the choices is none: a required question must be answered, for an optional one nothing is sent',
    async () => {
      const choice = { entity: 'UNIT' as const, code: 'UNIT_KIND', form: 'CHOICE' as const, choices: ['WEIGHT', 'COUNT'], enumName: 'UnitKind',
        proposal: 'PACKAGE' };
      const { server, user } = await openImports('/settings/import', { state: { questions: [
        { ...choice, externalId: '7', recordName: 'Jar', required: true, answeredBefore: false },
        { ...choice, externalId: '8', recordName: 'Net', required: false, answeredBefore: true }] } });
      await readPreview(user);
      expect(kind('Jar')).toHaveDisplayValue('Please choose');
      expect(kind('Jar')).not.toHaveAccessibleDescription();
      expect(kind('Net')).toHaveDisplayValue('No answer');
      expect(kind('Net')).not.toHaveAccessibleDescription();
      expect(step('2. Preview')).toHaveTextContent('Answers still needed: 1');
      await user.click(button('Start import'));
      await waitFor(() => expect(kind('Jar')).toHaveFocus());
      expect(server.requestsTo('POST', RUN_PATH)).toEqual([]);
      await user.selectOptions(kind('Jar'), 'COUNT');
      await startImport(user);
      await onPage(() => screen.queryByText(/^An import has been running since/));
      expect(await sent(server.requestsTo('POST', RUN_PATH)[0])).toMatchObject({ answers: [{ key: 'UNIT:7:UNIT_KIND', answer: 'COUNT' }] });
    });

  it.each([
    ['GROCY_NOT_CONFIGURED', 'NO_KEY', /^Save the address and the API key of Grocy first\.$/],
    ['GROCY_VERSION_NOT_SUPPORTED', 'VERSION_NOT_SUPPORTED', /4\.0\.0/],
  ] as const)('W26.3: a preview refused with %s says the reason of the server and takes the focus', async (_code, status, text) => {
    const { imports, server, user } = await openImports();
    if (status === 'NO_KEY') { // taken away by another administrator since the page was opened
      await onPage(() => screen.queryByRole('button', { name: 'Read preview' }));
      server.settings = server.settings.map((setting) => (setting.secret ? { ...setting, stored: false } : setting));
    } else {
      imports.connection = { status, newerThanTested: false };
    }
    await user.click(await onPage(() => screen.queryByRole('button', { name: 'Read preview' })));
    const refusal = await shown(text);
    await waitFor(() => expect(document.activeElement).toContainElement(refusal));
    expect(screen.queryByText(/^Read from/)).not.toBeInTheDocument();
  });

  it('W26.3: an optional answer that is emptied means the proposal, and is not sent', async () => {
    const state = { questions: [{ entity: 'UNIT' as const, externalId: '7', recordName: 'Jar', code: 'UNIT_ABBREVIATION', form: 'TEXT' as const,
      maxLength: 20, proposal: 'Jar', required: false, answeredBefore: true }] };
    const { server, user } = await openImports('/settings/import', { state });
    await readPreview(user);
    await user.clear(abbreviation('Jar'));
    await pageBecomes(() => expect(abbreviation('Jar')).toHaveAccessibleDescription('Without an answer this applies: Jar.'));
    await startImport(user);
    await onPage(() => screen.queryByText(/^An import has been running since/));
    expect(await sent(server.requestsTo('POST', RUN_PATH)[0])).toMatchObject({ answers: [] });
  });
});
