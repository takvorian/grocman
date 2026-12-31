import { createServer, type IncomingMessage, type Server, type ServerResponse } from 'node:http';
import { pathToFileURL } from 'node:url';
import { hasPictures, householdAt, tablesOf } from './household.ts';
import { readIndex, readTables, recordedFile, RECORDINGS, type GrocyRow, type Recording, type Tables }
  from './recordings.ts';

/**
 * Stand-in for a Grocy (Q-QA-5, FM-IMP-2), started by deploy/docker-compose.e2e.yml. It answers reading requests with
 * the recorded answers of a real one: which file belongs to which request says `index.tsv` beside them. Filter, order,
 * limit and offset of a table are really applied. Households that change: household.ts. Whatever it was not made for is
 * 501, so that a new kind of request of the application is noticed and not answered with a guess. The log names every
 * request with its status, never the key. Needs Node 24 and no package; server.test.ts compares it with the
 * recordings.
 */

/** Made up for these tests and valid nowhere else, so it may stand in a public repository. */
export const GROCY_KEY = 'e2eMadeUpKeyOfTheStandInForGrocy0123456789';
export const PORT = 8080;
/** Of the stand-in itself: no path of Grocy. */
const HEALTH = '/health';

const KEY_HEADER = 'grocy-api-key';
const JSON_TYPE = 'application/json';
const OK = 200;
const NO_CONTENT = 204;
const BAD_REQUEST = 400;
const UNAUTHORIZED = 401;
const NOT_FOUND = 404;
const NOT_IMPLEMENTED = 501;

interface Answer {
  status: number;
  type?: string;
  body?: string | Buffer;
}

const NOT_MADE_FOR_THIS: Answer = { status: NOT_IMPLEMENTED, type: 'text/plain',
  body: 'The stand-in for Grocy was not made for this request.' };
/** What cannot be read as an address: a mistake of who asks, and no reason to stop. */
const MALFORMED: Answer = { status: BAD_REQUEST, type: 'text/plain', body: 'This is no readable address.' };
/** Grocy itself answers an unknown path of its API like this. */
const UNKNOWN_PATH: Answer = { status: OK, type: 'text/html; charset=UTF-8' };

const PARAMETERS = new Set(['query[]', 'order', 'limit', 'offset']);
const NUMBER = /^\d+$/;
const BEHIND = /^id>(\d+)$/;
const ORDER = /^id(?::(asc|desc))?$/;

/** The rows a request asks for; `undefined` for a form of it that nobody has recorded. */
function select(rows: readonly GrocyRow[], parameters: URLSearchParams): GrocyRow[] | undefined {
  const order = parameters.get('order');
  const direction = ORDER.exec(order ?? 'id');
  const limits = [parameters.get('offset') ?? '0', parameters.get('limit') ?? String(rows.length)];
  const filters = parameters.getAll('query[]').map((filter) => BEHIND.exec(filter)?.[1]);
  if ([...parameters.keys()].some((name) => !PARAMETERS.has(name)) || direction === null
    || !limits.every((limit) => NUMBER.test(limit)) || filters.includes(undefined)) {
    return undefined;
  }
  const [offset = 0, limit = 0] = limits.map(Number);
  const found = rows.filter(({ id }) => filters.every((last) => id > Number(last)));
  const sign = direction[1] === 'desc' ? -1 : 1;
  // Without an order Grocy promises none.
  const ordered = order === null ? found : found.toSorted((one, other) => sign * (one.id - other.id));
  return ordered.slice(offset, offset + limit);
}

class StandIn {
  private readonly folder: string;
  private readonly index: readonly Recording[];
  private readonly recorded: Tables;

  constructor(folder: string) {
    this.folder = folder;
    this.index = readIndex(folder);
    this.recorded = readTables(folder);
  }

  answer(method: string, url: URL, key: string | undefined): Answer {
    const start = url.pathname.indexOf('/api/');
    const household = start < 0 ? undefined : householdAt(url.pathname.slice(0, start));
    if (household === undefined) {
      return { status: NOT_FOUND };
    }
    if (key !== GROCY_KEY) {
      return this.recordedAs(UNAUTHORIZED, '/api/system/info');
    }
    if (method !== 'GET') {
      return NOT_MADE_FOR_THIS; // the import only reads (FM-IMP-2)
    }
    const path = readable(() => decodeURIComponent(url.pathname.slice(start)));
    if (path === undefined) {
      return MALFORMED;
    }
    const [, , area, name = '', id] = path.split('/');
    if (area === 'objects') {
      const tables = household === 'recorded' ? this.recorded
        : tablesOf(this.recorded, household.mark, household.state);
      return this.ofTable(tables.get(name), id, url.searchParams);
    }
    const isLost = area === 'files' && household !== 'recorded' && !hasPictures(household.state);
    if (!isLost && this.index.some(({ request, status }) => request === path && status === OK)) {
      return this.recordedAs(OK, path);
    }
    return area === 'files' ? this.recordedAs(NOT_FOUND, '/api/files/') : UNKNOWN_PATH;
  }

  private ofTable(rows: readonly GrocyRow[] | undefined, id: string | undefined, parameters: URLSearchParams): Answer {
    if (rows === undefined) {
      return this.recordedAs(BAD_REQUEST, '/api/objects/');
    }
    if (id === undefined) {
      const selected = select(rows, parameters);
      return selected === undefined ? NOT_MADE_FOR_THIS : json(selected);
    }
    const row = rows.find((candidate) => String(candidate.id) === id);
    return row === undefined ? this.recordedAs(NOT_FOUND, '/api/objects/') : json(row);
  }

  /** The recorded answer with this status to a request that begins so. */
  private recordedAs(status: number, start: string): Answer {
    const found = this.index.find((recording) => recording.status === status && recording.request.startsWith(start));
    if (found === undefined) {
      throw new Error(`No recording of ${start} with status ${status}`);
    }
    return { status, type: found.contentType, body: recordedFile(this.folder, found.file) };
  }
}

/** What an address says; `undefined` when it breaks the rules for addresses. */
function readable<T>(read: () => T): T | undefined {
  try {
    return read();
  } catch (error) {
    if (error instanceof URIError || error instanceof TypeError) {
      return undefined;
    }
    throw error;
  }
}

function json(body: unknown): Answer {
  return { status: OK, type: JSON_TYPE, body: JSON.stringify(body) };
}

/** Not listening yet. */
export function grocyServer(folder: string, log: (line: string) => void): Server {
  const standIn = new StandIn(folder);
  return createServer((request: IncomingMessage, response: ServerResponse) => {
    const { method = '', url = '', headers } = request;
    if (url === HEALTH) {
      response.writeHead(NO_CONTENT).end();
      return;
    }
    const key = headers[KEY_HEADER];
    const address = readable(() => new URL(url, 'http://grocy'));
    const { status, type, body } = address === undefined ? MALFORMED : standIn.answer(method, address, key?.toString());
    log(`${method} ${url} ${status}`);
    response.writeHead(status, type === undefined ? {} : { 'Content-Type': type }).end(body);
  });
}

if (process.argv[1] !== undefined && import.meta.url === pathToFileURL(process.argv[1]).href) {
  const server = grocyServer(process.argv[2] ?? RECORDINGS, console.log);
  server.listen(PORT);
  process.on('SIGTERM', () => {
    server.close();
    server.closeAllConnections();
  });
}
