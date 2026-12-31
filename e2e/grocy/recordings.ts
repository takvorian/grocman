import { readFileSync } from 'node:fs';
import { join } from 'node:path';
import { fileURLToPath } from 'node:url';

/** The answers of a real Grocy that the backend's tests use as well; nothing here changes or copies them. */
export const RECORDINGS = fileURLToPath(new URL('../../backend/src/test/resources/importing/grocy', import.meta.url));

/** A row of a table as Grocy sends it. */
export interface GrocyRow {
  readonly id: number;
  readonly [column: string]: unknown;
}

/** The rows of every recorded table, by the name of the table in the API. */
export type Tables = ReadonlyMap<string, readonly GrocyRow[]>;

/** A line of `index.tsv`: which request was answered how. */
export interface Recording {
  /** Path with query, as it was sent. */
  readonly request: string;
  readonly status: number;
  readonly contentType: string;
  readonly file: string;
}

const TABLE = /^\/api\/objects\/(\w+)$/;
const OK = 200;

export function recordedFile(folder: string, file: string): Buffer {
  return readFileSync(join(folder, file));
}

export function readIndex(folder: string): Recording[] {
  const [, ...lines] = recordedFile(folder, 'index.tsv').toString().trim().split('\n');
  return lines.map((line) => {
    const [request = '', status, contentType = '', file = ''] = line.trim().split('\t');
    return { request: request.replace(/^GET /, ''), status: Number(status), contentType, file };
  });
}

export function readTables(folder: string): Tables {
  const tables = new Map<string, readonly GrocyRow[]>();
  for (const { request, status, file } of readIndex(folder)) {
    const table = TABLE.exec(request)?.[1];
    if (table !== undefined && status === OK) {
      tables.set(table, JSON.parse(recordedFile(folder, file).toString()) as GrocyRow[]);
    }
  }
  return tables;
}
