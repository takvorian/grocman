import type {
  GrocyConnectionResponse, ImportCountsResponse, ImportHintResponse, ImportMessageResponse, ImportPreviewRequest,
  ImportPreviewResponse, ImportQuestionResponse, ImportRunRequest, ImportRunResponse, SettingResponse,
} from '@/api';
import { jsonResponse, problemResponse, type FakeServer } from '@/test/fakeServer';
import { invalid, page } from '@/test/masterData/masterDataServer';
import { answerText, installSettingsServer, type SettingsServer, type ValueCheck } from '@/test/settings/settingsServer';

/**
 * Test support only: the import from Grocy as the backend answers it (ImportController, ImportPreviewService, ImportRunner,
 * ImportRunService): the check, the preview with its questions, a run that goes on over several readings, the log. The texts
 * are in the language of the request, and answers that a completed stage has used are remembered. Simpler on purpose: a run
 * has one stage unless a step of the test gives it more, and what it does (counts, log) are the steps of the test, but for a
 * missing answer; whether an answer fits (its form, an abbreviation that is taken) is not checked, and a remembered answer
 * is used as long as the question has the same key and, for a choice, still offers it.
 */
export const CONNECTION_PATH = '/api/v1/imports/grocy/connection';
export const PREVIEW_PATH = '/api/v1/imports/grocy/preview';
export const RUN_PATH = '/api/v1/imports/grocy/run';
export const RUNS_PATH = '/api/v1/imports/runs';
export const runPath = (id: number): string => `${RUNS_PATH}/${id}`;
export const messagesPath = (id: number): string => `${RUNS_PATH}/${id}/messages`;
const GROCY_ADDRESS = 'https://grocy.example.org';
const VERSION = '4.5.0';
const OLDEST = '4.0.0';

type Entity = ImportCountsResponse['entity'];
/** What a message or a hint says: its text comes from the shipped ones. */
export interface Said extends Pick<ImportHintResponse, 'level' | 'code' | 'entity' | 'externalId' | 'recordName' | 'questionKey'> {
  arguments?: string[];
  /** Arguments that are texts of their own, by key: they are in the language of the request. */
  labels?: readonly string[];
}
interface Asked extends Omit<ImportQuestionResponse, 'key' | 'text' | 'choices'> {
  arguments?: string[];
  choices?: readonly string[];
  /** `common.enum.<name>.<choice>` */
  enumName?: string;
}
type Run = ImportRunResponse;

export interface ImportState {
  connection: GrocyConnectionResponse;
  counts: ImportCountsResponse[];
  hints: Said[];
  questions: Asked[];
  /** In the order in which they were started. */
  runs: Run[];
  messages: Map<number, (Said & { id: number })[]>;
  /** The states a run takes, one with each reading of it; without one it stays as it is. A test adds them. */
  steps: ((run: Run) => Run)[];
  /** What the run writes when it ends. */
  log: Said[];
  /** The answers of earlier imports, by question. */
  remembered: Map<string, string>;
}

export const counts = (entity: Entity, read: number, more: Partial<ImportCountsResponse> = {}): ImportCountsResponse =>
  ({ entity, read, created: 0, updated: 0, unchanged: 0, skipped: 0, failed: 0, ...more });

const UNIT_KINDS = ['WEIGHT', 'VOLUME', 'COUNT', 'PACKAGE'] as const;
const ABBREVIATION_LENGTH = 20;
const DECIMALS = { minimum: 0, maximum: 4 };

const kindOf = (externalId: string, recordName: string, more: Partial<Asked> = {}): Asked => ({ entity: 'UNIT', externalId, recordName,
  code: 'UNIT_KIND', form: 'CHOICE', choices: UNIT_KINDS, enumName: 'UnitKind', proposal: 'PACKAGE', required: true,
  answeredBefore: false, ...more });
const abbreviationOf = (externalId: string, recordName: string, more: Partial<Asked> = {}): Asked => ({ entity: 'UNIT', externalId,
  recordName, code: 'UNIT_ABBREVIATION', form: 'TEXT', maxLength: ABBREVIATION_LENGTH, required: true, answeredBefore: false, ...more });
const decimalsOf = (externalId: string, recordName: string): Asked => ({ entity: 'UNIT', externalId, recordName, code: 'UNIT_DECIMALS',
  form: 'WHOLE_NUMBER', ...DECIMALS, proposal: '1', required: true, answeredBefore: false });

/**
 * A Grocy with six units, two of them unknown to GrocMan: "Glass", whose abbreviation another unit has (no proposal), and
 * "Can", whose kind an earlier import was told.
 */
export function grocyHousehold(): ImportState {
  return {
    connection: { status: 'OK', version: VERSION, releaseDate: '2025-03-28', timeZone: 'Europe/Berlin', newerThanTested: false },
    counts: [counts('UNIT', 6, { created: 2, unchanged: 4 }), counts('UNIT_CONVERSION', 2, { created: 1, skipped: 1 }),
      counts('LOCATION', 3, { created: 2, updated: 1 })],
    hints: [
      { level: 'WARNING', code: 'CONVERSION_FACTOR_NOT_USABLE', entity: 'UNIT_CONVERSION', externalId: '8', recordName: 'Can → Glass' },
      { level: 'INFO', code: 'RECOGNISED_COUNT', entity: 'UNIT', arguments: ['4'] },
      { level: 'INFO', code: 'CONVERSION_NOT_CONFIRMED', entity: 'UNIT_CONVERSION', externalId: '9', recordName: 'Can → Piece',
        questionKey: 'UNIT_CONVERSION:9:CONVERSION_OF_ONE' },
    ],
    questions: [
      kindOf('2', 'Glass'), abbreviationOf('2', 'Glass'), decimalsOf('2', 'Glass'),
      kindOf('3', 'Can', { proposal: 'COUNT', required: false, answeredBefore: true }),
      abbreviationOf('3', 'Can', { proposal: 'Can' }),
      { entity: 'UNIT_CONVERSION', externalId: '9', recordName: 'Can → Piece', code: 'CONVERSION_OF_ONE', form: 'CHOICE',
        choices: ['LEAVE_OUT', 'TAKE'], enumName: 'OneToOne', proposal: 'LEAVE_OUT', required: true, answeredBefore: false,
        arguments: ['Can', 'Piece'] },
      { entity: 'LOCATION', externalId: '5', recordName: 'Cellar', code: 'LOCATION_TYPE', form: 'CHOICE',
        choices: ['NORMAL', 'COOLING'], enumName: 'LocationType', proposal: 'NORMAL', required: false, answeredBefore: false },
    ],
    runs: [], messages: new Map(), steps: [], log: [], remembered: new Map(),
  };
}

export const run = (id: number, more: Partial<Run> = {}): Run => ({ id, source: 'GROCY', status: 'COMPLETED', scope: ['MASTER_DATA'],
  behaviour: 'UPDATE', sourceAddress: GROCY_ADDRESS, sourceVersion: VERSION, startedAt: `2026-12-${String(id).padStart(2, '0')}T10:00:00Z`,
  finishedAt: `2026-12-${String(id).padStart(2, '0')}T10:01:00Z`, startedBy: { id: 2, name: 'Kim' }, warnings: 0, errors: 0,
  stages: [{ stage: 'BASIC_MASTER_DATA', status: 'COMPLETED', counts: [counts('UNIT', 6, { created: 2, unchanged: 4 })] }], ...more });

/** A run whose only stage is under way; `created` of 11 records are done. */
export const underWay = (id: number, created: number, more: Partial<Run> = {}): Run => {
  const started = run(id, { ...more, status: 'RUNNING',
    stages: [{ stage: 'BASIC_MASTER_DATA', status: 'RUNNING', counts: [counts('UNIT', 11, { created })] }] });
  delete started.finishedAt;
  return started;
};

export const progressTo = (created: number) => (current: Run): Run => ({ ...underWay(current.id, created), startedAt: current.startedAt,
  ...(current.startedBy === undefined ? {} : { startedBy: current.startedBy }), behaviour: current.behaviour });
export const endAs = (status: Exclude<Run['status'], 'RUNNING'>, more: Partial<Run> = {}) => (current: Run): Run => ({ ...current,
  status, finishedAt: new Date().toISOString(), stages: current.stages.map((stage) => ({ ...stage,
    status: status === 'FAILED' ? 'FAILED' : status === 'INTERRUPTED' ? 'INTERRUPTED' : 'COMPLETED',
    counts: [status === 'FAILED' ? counts('UNIT', 11, { failed: 11 }) : counts('UNIT', 11, { created: 11 })] })), ...more });

const filled = (text: string, args: readonly string[] = []): string =>
  args.reduce((all, arg, index) => all.replaceAll(`{${index}}`, () => arg), text);

const keyOf = ({ entity, externalId, code }: Asked): string => `${entity}:${externalId}:${code}`;

function noticeOf(request: Request, { arguments: own = [], labels = [], ...said }: Said): ImportHintResponse {
  const args = [...own, ...labels.map((key) => answerText(request, key))];
  return { ...said, arguments: args, text: filled(answerText(request, `server.import.message.${said.code}`), args) };
}

function questionOf(request: Request, asked: Asked): ImportQuestionResponse {
  const { arguments: args, choices = [], enumName, ...rest } = asked;
  return { ...rest, key: keyOf(asked), text: filled(answerText(request, `server.import.question.${asked.code}`), args),
    choices: choices.map((choice) => ({ choice, label: answerText(request, `common.enum.${enumName}.${choice}`) })) };
}

/** `@NotEmpty scope`, and a question answered twice. */
function refusedBody({ scope, answers = [] }: Partial<ImportRunRequest>): Response | undefined {
  if (scope === undefined || scope.length === 0) {
    return invalid({ field: 'scope', code: 'NOT_EMPTY' });
  }
  const twice = answers.flatMap(({ key }, index) =>
    (answers.findIndex((other) => other.key === key) < index ? [{ field: `answers[${index}].key`, code: 'DUPLICATE' }] : []));
  return twice.length === 0 ? undefined : invalid(...twice);
}

const refusal = (request: Request, status: number, code: string, ...args: string[]): Response =>
  problemResponse(status, code, filled(answerText(request, `server.error.${code}`), args));

export function grocySettings(values: { address?: string; hasKey?: boolean } = {}): SettingResponse[] {
  const { address, hasKey = false } = values;
  return [
    { key: 'import.grocyAddress', type: 'TEXT', value: address ?? '', defaultValue: '', secret: false, stored: address !== undefined,
      changeable: true, ...(address === undefined ? {} : { version: 0 }) },
    { key: 'import.grocyApiKey', type: 'TEXT', secret: true, stored: hasKey, changeable: true,
      destinationKeys: ['import.grocyAddress'], ...(hasKey ? { version: 0 } : {}) },
  ];
}
export const CONNECTED = { address: GROCY_ADDRESS, hasKey: true };

const checkAddress: ValueCheck = (key, value) => (key === 'import.grocyAddress' && !String(value).startsWith('http')
  ? { code: 'WEB_ADDRESS_INVALID', message: 'Enter a complete address.' } : undefined);

export type ImportServer = ImportState & { settings: SettingsServer };

export function installImportServer(server: FakeServer, state: ImportState = grocyHousehold(),
  settings: SettingResponse[] = grocySettings(CONNECTED)): ImportServer {
  const settingsServer = installSettingsServer(server, settings, { check: checkAddress });
  const saved = (key: string) => server.settings.find((setting) => setting.key === key);

  /** By the run: the answers to questions of now, remembered once its stage is completed. */
  const used = new Map<number, [string, string][]>();

  /** `ImportAnswers.ask`: an answer from earlier counts as the proposal until another one is given. */
  function withRemembered(asked: Asked): Asked {
    const answer = state.remembered.get(keyOf(asked));
    return answer === undefined || (asked.form === 'CHOICE' && asked.choices?.includes(answer) !== true) ? asked
      : { ...asked, proposal: answer, required: false, answeredBefore: true };
  }
  const questions = (): Asked[] => state.questions.map(withRemembered);

  /** What keeps Grocy from being read, in the order of `GrocyAccess`. */
  function connection(): GrocyConnectionResponse {
    if (!saved('import.grocyAddress')?.value) {
      return { status: 'NO_ADDRESS', newerThanTested: false };
    }
    return saved('import.grocyApiKey')?.stored === true ? state.connection : { status: 'NO_KEY', newerThanTested: false };
  }

  function unreadable(request: Request): Response | undefined {
    const { status } = connection();
    if (status === 'NO_ADDRESS' || status === 'NO_KEY') {
      return refusal(request, 422, 'GROCY_NOT_CONFIGURED');
    }
    return status === 'OK' ? undefined
      : status === 'VERSION_NOT_SUPPORTED' ? refusal(request, 422, 'GROCY_VERSION_NOT_SUPPORTED', OLDEST)
        : refusal(request, 422, 'GROCY_NOT_READABLE');
  }

  function preview(request: Request): ImportPreviewResponse {
    const MAX_HINTS = 500;
    const hints = state.hints.map((hint) => noticeOf(request, hint));
    return { sourceVersion: VERSION, sourceAddress: String(saved('import.grocyAddress')?.value),
      stages: [{ stage: 'BASIC_MASTER_DATA', counts: state.counts }], hints: hints.slice(0, MAX_HINTS),
      omittedHints: Math.max(0, hints.length - MAX_HINTS), questions: questions().map((asked) => questionOf(request, asked)) };
  }

  /** The stage saves nothing without an answer to every required question (`ImportAnswers`). */
  function start(body: ImportRunRequest): Run {
    const id = Math.max(0, ...state.runs.map((other) => other.id)) + 1;
    const asked = new Set(state.questions.map(keyOf));
    used.set(id, (body.answers ?? []).filter(({ key }) => asked.has(key)).map(({ key, answer }) => [key, answer.trim()]));
    const missing = questions().filter((question) => question.required
      && !body.answers?.some(({ key }) => key === keyOf(question)));
    const started: Run = { ...underWay(id, 0, { startedBy: { id: 1, name: 'Alex Example' }, behaviour: body.behaviour }),
      startedAt: new Date().toISOString() };
    if (missing.length > 0) {
      state.log = missing.map((question) => ({ level: 'ERROR', code: 'ANSWER_MISSING', entity: question.entity,
        externalId: question.externalId, recordName: question.recordName, questionKey: keyOf(question),
        labels: [`server.import.questionLabel.${question.code}`] }));
      state.steps = [endAs('FAILED', { errors: missing.length })];
    }
    state.runs.push(started);
    return started;
  }

  /** The run as it is now; one that is under way takes its next step. */
  function read(id: number): Run | undefined {
    const index = state.runs.findIndex((other) => other.id === id);
    const current = state.runs[index];
    if (current?.status !== 'RUNNING') {
      return current;
    }
    const next = state.steps.shift()?.(current) ?? current;
    state.runs[index] = next;
    if (next.stages.some(({ status }) => status === 'COMPLETED')) {
      used.get(id)?.forEach(([key, answer]) => state.remembered.set(key, answer));
    }
    if (next.status !== 'RUNNING') {
      state.messages.set(id, state.log.map((said, place) => ({ ...said, id: id * 1000 + place })));
    }
    return next;
  }

  server.on('POST', CONNECTION_PATH, () => jsonResponse(connection()));
  server.on('POST', PREVIEW_PATH, async (request) => refusedBody(await request.json() as ImportPreviewRequest)
    ?? unreadable(request) ?? jsonResponse(preview(request)));
  server.on('POST', RUN_PATH, async (request) => {
    const body = await request.json() as ImportRunRequest;
    const refused = refusedBody(body);
    if (refused !== undefined) {
      return refused;
    }
    return state.runs.some(({ status }) => status === 'RUNNING') ? refusal(request, 409, 'IMPORT_RUNNING')
      : unreadable(request) ?? jsonResponse(start(body), { status: 202 });
  });
  server.on('GET', RUNS_PATH, (request) => {
    const params = new URL(request.url).searchParams;
    return page(state.runs, params.has('sort') ? params : new URLSearchParams([...params, ['sort', 'startedAt,desc']]),
      { startedAt: ({ startedAt }) => startedAt }, (found) => {
        const summary: Partial<Run> = { ...found };
        delete summary.stages;
        return summary;
      });
  });
  server.on('GET', /^\/api\/v1\/imports\/runs\/(\d+)$/, (request, match) => {
    const found = read(Number(match[1]));
    return found === undefined ? refusal(request, 404, 'NOT_FOUND') : jsonResponse(found);
  });
  server.on('GET', /^\/api\/v1\/imports\/runs\/(\d+)\/messages$/, (request, match) => {
    const id = Number(match[1]);
    if (!state.runs.some((other) => other.id === id)) {
      return refusal(request, 404, 'NOT_FOUND');
    }
    const params = new URL(request.url).searchParams;
    const [level, entity] = [params.get('level'), params.get('entity')];
    const found = (state.messages.get(id) ?? []).filter((said) => (level === null || said.level === level)
      && (entity === null || said.entity === entity));
    return page(found, params, {}, ({ id: number, ...said }) => ({ id: number, ...noticeOf(request, said) }) satisfies ImportMessageResponse);
  });
  return Object.assign(state, { settings: settingsServer });
}
