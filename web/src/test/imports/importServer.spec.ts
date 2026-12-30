import { describe, expect, it } from 'vitest';
import type { ImportPreviewResponse, ImportRunResponse, PageResponseImportMessageResponse } from '@/api';
import { FakeServer, TEST_ORIGIN, withPermissions } from '@/test/fakeServer';
import {
  CONNECTION_PATH, CONNECTED, endAs, grocyHousehold, grocySettings, installImportServer, messagesPath, PREVIEW_PATH, progressTo, run,
  RUN_PATH, runPath, RUNS_PATH, underWay,
} from './importServer';

/** The stand-in answers like the backend: ImportController, ImportPreviewService, ImportRunner and GrocyImportIT. */
function start(settings = grocySettings(CONNECTED)) {
  const server = new FakeServer();
  server.user = withPermissions('SETTINGS_ADMIN');
  const state = installImportServer(server, grocyHousehold(), settings);
  const send = async (method: string, path: string, body?: object, language = 'en') => {
    const url = new URL(path, TEST_ORIGIN);
    return server.handlerFor(method, url.pathname)(new Request(url, { method, headers: { 'Accept-Language': language },
      ...(body === undefined ? {} : { body: JSON.stringify(body) }) }));
  };
  const codeOf = async (response: Response) => {
    const { code, errors } = await response.json() as { code: string; errors?: { field: string; code: string }[] };
    return [response.status, errors?.map((error) => `${error.field}: ${error.code}`).join() ?? code];
  };
  return { state, send, codeOf };
}
const BODY = { scope: ['MASTER_DATA'], behaviour: 'UPDATE' };
const answersTo = (keys: readonly string[]) => keys.map((key) => ({ key, answer: 'x' }));

describe('the import of the test server (FM-IMP)', () => {
  it('W26.2: address, then key, then Grocy itself', async () => {
    const statusWith = async (values: Parameters<typeof grocySettings>[0]) =>
      (await (await start(grocySettings(values)).send('POST', CONNECTION_PATH)).json() as { status: string }).status;
    expect([await statusWith({}), await statusWith({ address: 'https://grocy.example.org' }), await statusWith(CONNECTED)])
      .toEqual(['NO_ADDRESS', 'NO_KEY', 'OK']);
  });

  it('W26.3: the form of the request comes first, then what keeps Grocy from being read', async () => {
    const { state, send, codeOf } = start();
    expect(await codeOf(await send('POST', PREVIEW_PATH, { ...BODY, scope: [] }))).toEqual([400, 'scope: NOT_EMPTY']);
    state.connection = { status: 'VERSION_NOT_SUPPORTED', newerThanTested: false };
    expect(await codeOf(await send('POST', PREVIEW_PATH, BODY))).toEqual([422, 'GROCY_VERSION_NOT_SUPPORTED']);
    state.connection = { status: 'TIMEOUT', newerThanTested: false };
    expect(await codeOf(await send('POST', RUN_PATH, BODY))).toEqual([422, 'GROCY_NOT_READABLE']);
    expect(await codeOf(await start(grocySettings()).send('POST', RUN_PATH, BODY))).toEqual([422, 'GROCY_NOT_CONFIGURED']);
  });

  it('W26.3: at most 500 hints, and how many more there are; questions in the language of the request', async () => {
    const { state, send } = start();
    state.hints = Array.from({ length: 503 }, () => ({ level: 'INFO', code: 'PLURAL_NOT_USABLE', entity: 'UNIT' }));
    const answer = await (await send('POST', PREVIEW_PATH, BODY, 'de')).json() as ImportPreviewResponse;
    expect([answer.hints.length, answer.omittedHints]).toEqual([500, 3]);
    expect(answer.questions[0]).toMatchObject({ key: 'UNIT:2:UNIT_KIND', text: 'Was für eine Einheit ist das?', proposal: 'PACKAGE' });
  });

  it('W26.4: one run at a time, which 409 says before anything about Grocy; it goes on with every reading', async () => {
    const { state, send, codeOf } = start();
    expect(await codeOf(await send('POST', RUN_PATH, { ...BODY, answers: answersTo(['a', 'a']) })))
      .toEqual([400, 'answers[1].key: DUPLICATE']);
    const required = ['UNIT:2:UNIT_KIND', 'UNIT:2:UNIT_ABBREVIATION', 'UNIT:2:UNIT_DECIMALS', 'UNIT:3:UNIT_ABBREVIATION',
      'UNIT_CONVERSION:9:CONVERSION_OF_ONE'];
    state.steps = [progressTo(5), endAs('COMPLETED')];
    const started = await send('POST', RUN_PATH, { ...BODY, answers: answersTo(required) });
    expect([started.status, ((await started.json()) as ImportRunResponse).status]).toEqual([202, 'RUNNING']);
    state.connection = { status: 'TIMEOUT', newerThanTested: false };
    expect(await codeOf(await send('POST', RUN_PATH, BODY))).toEqual([409, 'IMPORT_RUNNING']);
    const read = async () => (await (await send('GET', runPath(1))).json()) as ImportRunResponse;
    expect([(await read()).stages[0]?.counts[0]?.created, (await read()).status, (await read()).status])
      .toEqual([5, 'COMPLETED', 'COMPLETED']);
  });

  it('W26.4: a required question without an answer fails the stage and is named in the log', async () => {
    const { send } = start();
    await send('POST', RUN_PATH, BODY);
    expect(await (await send('GET', runPath(1))).json()).toMatchObject({ status: 'FAILED', errors: 5 });
    const page = await (await send('GET', `${messagesPath(1)}?entity=UNIT&level=ERROR&size=2`)).json() as PageResponseImportMessageResponse;
    expect([page.totalElements, page.content.map(({ questionKey }) => questionKey)])
      .toEqual([4, ['UNIT:2:UNIT_KIND', 'UNIT:2:UNIT_ABBREVIATION']]);
    expect(page.content.map(({ arguments: args, text }) => [args, text])[1]).toEqual(
      [['Abbreviation'], 'A question is not answered: Abbreviation. Make a new preview and answer it.']);
  });

  it('W26.3: an answer that a completed stage used is the proposal of the next preview; one of a failed import is not', async () => {
    const { state, send } = start();
    const answers = [{ key: 'UNIT:2:UNIT_KIND', answer: 'COUNT' }, { key: 'UNIT:2:UNIT_ABBREVIATION', answer: ' gl ' },
      ...answersTo(['UNIT:2:UNIT_DECIMALS', 'UNIT:3:UNIT_ABBREVIATION', 'UNIT_CONVERSION:9:CONVERSION_OF_ONE', 'UNIT:99:UNIT_KIND'])];
    const asked = async () => (await (await send('POST', PREVIEW_PATH, BODY)).json() as ImportPreviewResponse).questions
      .filter(({ externalId }) => externalId === '2' || externalId === '9')
      .map(({ proposal, required, answeredBefore }) => [proposal, required, answeredBefore]);
    const before = await asked();
    for (const status of ['FAILED', 'COMPLETED'] as const) {
      state.steps = [endAs(status)];
      const { id } = await (await send('POST', RUN_PATH, { ...BODY, answers })).json() as ImportRunResponse;
      await send('GET', runPath(id));
      expect(await asked()).toEqual(status === 'FAILED' ? before
        : [['COUNT', false, true], ['gl', false, true], ['x', false, true], ['LEAVE_OUT', true, false]]);
    }
    expect(state.remembered.has('UNIT:99:UNIT_KIND')).toBe(false);
  });

  it('FM-IMP-5: the runs without their stages, the newest first; an unknown one is 404', async () => {
    const { state, send, codeOf } = start();
    state.runs = [run(1), run(3, { status: 'FAILED' }), underWay(5, 0)];
    const { content } = await (await send('GET', RUNS_PATH)).json() as { content: ImportRunResponse[] };
    expect(content.map(({ id, stages }) => [id, stages])).toEqual([[5, undefined], [3, undefined], [1, undefined]]);
    expect(await codeOf(await send('GET', runPath(9)))).toEqual([404, 'NOT_FOUND']);
    expect(await codeOf(await send('GET', messagesPath(9)))).toEqual([404, 'NOT_FOUND']);
    expect(await codeOf(await send('GET', `${RUNS_PATH}?sort=status,asc`))).toEqual([400, 'sort: NOT_SORTABLE']);
  });
});
