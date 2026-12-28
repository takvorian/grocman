import type { ImportRowResponse, NutritionRequest, NutritionResponse } from '@/api';
import { plainDecimal } from '@/shared/format';
import { comparisonKey } from '@/shared/list';
import { neutraliseFormula, quoteField } from '@/shared/list/csv';
import { jsonResponse, problemResponse, type FakeServer } from '@/test/fakeServer';
import {
  invalid, NAME_LENGTH, problem, problemWith, replaceProperties, serverText, type Violation,
} from '@/test/masterData/masterDataServer';
import type { ProductsState, StoredProduct } from './productsServer';
import { refusedStockUnit, type StockUnits } from './stockUnits';

/**
 * Test support only: the CSV file of products as the backend writes and reads it (W06.5: `ProductExportService`,
 * `ProductImportService` with `ProductCsv`, `ProductImportMatcher`, `ProductCellReader` and `ProductImportChanges`),
 * with its codes, statuses and order of checks. The messages are the English ones.
 */
type Body = Omit<StoredProduct, 'id' | 'version' | 'pictureFileId' | 'stockEntries'>;

export interface ProductFileOptions {
  /** What a new product has without a cell for it. */
  defaults: Partial<Body>;
  /** Bean validation of the values. */
  violations: (body: Body) => Violation[];
  violationsAfterName: (body: Body, current: StoredProduct | undefined, products: StoredProduct[]) => Violation[];
  store: (body: Body) => Body;
  warningsOf: (nutrition: NutritionRequest) => NonNullable<NutritionResponse['warnings']>;
  nextId: () => number;
  stockUnits: StockUnits;
  changed: (id: number) => void;
}

type CellType = 'id' | 'name' | 'text' | 'boolean' | 'integer' | 'decimal' | 'kind' | 'dueType' | 'chillMode' | 'tags'
  | 'unit' | 'product' | 'group' | 'containerType' | 'location' | 'store';

/** `ProductColumn`: header, field of the API, what a cell holds. */
export const FILE_COLUMNS: readonly (readonly [header: string, field: string, type: CellType])[] = [
  ['id', 'id', 'id'], ['name', 'name', 'name'], ['description', 'description', 'text'], ['kind', 'kind', 'kind'],
  ['labelText', 'labelText', 'text'], ['active', 'active', 'boolean'], ['productGroup', 'productGroupId', 'group'],
  ['parentProduct', 'parentProductId', 'product'], ['stockUnit', 'stockUnitId', 'unit'],
  ['purchaseUnit', 'purchaseUnitId', 'unit'], ['consumeUnit', 'consumeUnitId', 'unit'],
  ['defaultContainerType', 'defaultContainerTypeId', 'containerType'], ['defaultLocation', 'defaultLocationId', 'location'],
  ['consumeLocation', 'consumeLocationId', 'location'], ['defaultStore', 'defaultStoreId', 'store'],
  ['stockTracked', 'stockTracked', 'boolean'], ['checkStockInRecipes', 'checkStockInRecipes', 'boolean'],
  ['freezable', 'freezable', 'boolean'], ['openedCountsAsMissing', 'openedCountsAsMissing', 'boolean'],
  ['moveOnOpen', 'moveOnOpen', 'boolean'], ['quickConsumeAmount', 'quickConsumeAmount', 'decimal'],
  ['minStockAmount', 'minStockAmount', 'decimal'], ['tareWeight', 'tareWeight', 'decimal'], ['dueType', 'dueType', 'dueType'],
  ['neverExpires', 'neverExpires', 'boolean'], ['defaultDueDays', 'defaultDueDays', 'integer'],
  ['dueDaysAfterOpen', 'dueDaysAfterOpen', 'integer'], ['dueDaysAfterFreezing', 'dueDaysAfterFreezing', 'integer'],
  ['dueDaysAfterThawing', 'dueDaysAfterThawing', 'integer'], ['chillMode', 'chillMode', 'chillMode'],
  ['chillDays', 'chillDays', 'integer'], ['keys', 'keyIds', 'tags'], ['nutritionRefAmount', 'nutrition.refAmount', 'decimal'],
  ['nutritionRefUnit', 'nutrition.refUnitId', 'unit'],
  ...['energyKcal', 'fat', 'saturatedFat', 'carbohydrates', 'sugar', 'fibre', 'protein', 'salt']
    .map((name) => [name, `nutrition.${name}`, 'decimal'] as const),
];
type Column = (typeof FILE_COLUMNS)[number];
const ENUMS: Partial<Record<CellType, readonly string[]>> = { kind: ['FOOD', 'DISH'], dueType: ['BEST_BEFORE', 'USE_BY'],
  chillMode: ['NONE', 'DAYS_BEFORE_DUE', 'DAYS_AFTER_PURCHASE'] };
const TRUTH: Partial<Record<string, boolean>> = { true: true, false: false, 1: true, 0: false, wahr: true, falsch: false };
const MAX_LENGTH: Partial<Record<string, number>> = { description: 2000, labelText: 100 };
const MAX_ROWS = 2000;
const MAX_BYTES = 10 * 1024 * 1024;
const NUTRITION = 'nutrition.';
const CONFLICTS = ['CONCURRENT_MODIFICATION', 'NAME_NOT_UNIQUE'];
const NEUTRALISED = /^'(?='*(?:[\t\r]|\s*[=+\-@]))/;

/** 400 on the file as a whole. */
class FileRefused extends Error {
  readonly args: readonly string[];
  constructor(readonly code: string, ...args: string[]) {
    super(code);
    this.args = args;
  }
}

interface Line {
  number: number;
  cells: string[];
}

function linesOf(text: string, separator: string): Line[] {
  const lines: Line[] = [];
  let position = 0;
  const atEnd = () => position >= text.length || [separator, '\r', '\n'].includes(text[position] as string);
  const cell = (): string => {
    const start = position;
    if (text[position] !== '"') {
      while (!atEnd()) {
        position += 1;
      }
      return text.slice(start, position);
    }
    const quoted = /"((?:[^"]|"")*)"/y;
    quoted.lastIndex = position;
    const found = quoted.exec(text);
    position = quoted.lastIndex;
    if (found === null || !atEnd()) {
      throw new FileRefused('CSV_UNREADABLE');
    }
    return (found[1] as string).replaceAll('""', '"');
  };
  for (let number = 1; position < text.length; number += 1) {
    const cells = [cell()];
    while (text[position] === separator) {
      position += 1;
      cells.push(cell());
    }
    position += text.startsWith('\r\n', position) ? 2 : 1;
    if (cells.some((entry) => entry.trim() !== '')) {
      lines.push({ number, cells });
    }
  }
  return lines;
}

function withoutTrailingBlanks(cells: readonly string[]): string[] {
  return cells.slice(0, cells.findLastIndex((entry) => entry.trim() !== '') + 1);
}

interface FileRow {
  number: number;
  cells: Map<Column, string>;
  /** By header. */
  errors: Map<string, Violation>;
  productId?: number;
  creates: boolean;
  name?: string;
}

function readFile(text: string): { rows: FileRow[]; mark: string; columns: Column[] } {
  const content = text.replace(/^\ufeff/, '');
  const header = content.split(/\r?\n/).find((line) => line.trim() !== '') ?? '';
  const [separator, mark] = header.includes(';') ? [';', ','] as const : [',', '.'] as const;
  const [first, ...lines] = linesOf(content, separator);
  if (first === undefined) {
    throw new FileRefused('FILE_EMPTY');
  }
  if (lines.length > MAX_ROWS) {
    throw new FileRefused('CSV_TOO_MANY_ROWS', String(MAX_ROWS));
  }
  const columns: Column[] = [];
  withoutTrailingBlanks(first.cells).forEach((name, index) => {
    const column = FILE_COLUMNS.find(([known]) => known.toLowerCase() === name.trim().toLowerCase());
    if (column === undefined || columns.includes(column)) {
      throw new FileRefused(column === undefined ? 'CSV_COLUMN_UNKNOWN' : 'CSV_COLUMN_TWICE', String(index + 1));
    }
    columns.push(column);
  });
  if (!columns.some(([name]) => name === 'id' || name === 'name')) {
    throw new FileRefused('CSV_COLUMN_MISSING', 'id', 'name');
  }
  return { mark, columns, rows: lines.map(({ number, cells: all }) => {
    const cells = withoutTrailingBlanks(all);
    if (cells.length > columns.length) {
      throw new FileRefused('CSV_SURPLUS_CELL', String(number));
    }
    return { number, creates: false, errors: new Map(),
      cells: new Map(columns.map((column, index) => [column, (cells[index] ?? '').replace(NEUTRALISED, '')])) };
  }) };
}

const field = (body: object, path: string): unknown => {
  const [name, inner] = path.split('.') as [string, string?];
  const value = (body as Record<string, unknown>)[name];
  return inner === undefined ? value : (value as Record<string, unknown> | undefined)?.[inner];
};

function withField(body: Body, path: string, value: unknown): Body {
  if (!path.startsWith(NUTRITION)) {
    return { ...body, [path]: value };
  }
  const nutrition = Object.fromEntries(Object.entries({ ...body.nutrition, [path.slice(NUTRITION.length)]: value })
    .filter(([, entry]) => entry !== undefined));
  return { ...body, nutrition: Object.keys(nutrition).length === 0 ? undefined : nutrition };
}

/** In the order of `ProductColumn`, whatever order the file has. */
function byColumn(errors: FileRow['errors']): Violation[] {
  return FILE_COLUMNS.flatMap(([header]) => errors.get(header) ?? []);
}

interface NamedRecord {
  id: number;
  name: string;
  abbreviation?: string;
}

export function installProductFile(server: FakeServer, path: string, state: ProductsState, options: ProductFileOptions): void {
  const recordsOf = (type: CellType, products: readonly NamedRecord[]): readonly NamedRecord[] => {
    switch (type) {
      case 'unit': return state.locations.units.units;
      case 'group': return state.stores.groups;
      case 'containerType': return state.locations.containerTypes;
      case 'location': return state.locations.locations;
      case 'store': return state.stores.stores;
      case 'tags': return state.keys.keys;
      default: return products;
    }
  };

  /** `ProductNames.text`: `undefined` for none. */
  function textOf([, , type]: Column, value: unknown, products: readonly NamedRecord[]): string | undefined {
    if (value === undefined || value === null || value === '' || (Array.isArray(value) && value.length === 0)) {
      return undefined;
    }
    const records = recordsOf(type, products);
    const nameOf = (id: unknown): string => {
      const name = records.find((record) => record.id === id)?.name ?? '';
      return records.filter((record) => comparisonKey(record.name) === comparisonKey(name)).length > 1 ? `#${String(id)}` : name;
    };
    switch (type) {
      case 'tags':
        return (value as number[]).map(nameOf).map((name) => name.replace(/[|\\]/g, '\\$&')).join('|');
      case 'decimal': case 'integer':
        return plainDecimal(value as number);
      case 'unit': case 'group': case 'containerType': case 'location': case 'store': case 'product':
        return nameOf(value);
      default:
        return `${value as string | boolean}`;
    }
  }

  server.on('GET', `${path}/export`, async (request) => {
    const query = new URL(request.url);
    query.pathname = path;
    query.searchParams.set('page', '0');
    query.searchParams.set('size', String(MAX_ROWS));
    const answer = await server.handlerFor('GET', path)(new Request(query, request));
    if (!answer.ok) {
      return answer;
    }
    const { content, totalElements } = await answer.json() as { content: { id: number }[]; totalElements: number };
    if (totalElements > MAX_ROWS) {
      return problemWith(422, 'EXPORT_TOO_LARGE', String(MAX_ROWS));
    }
    const german = request.headers.get('Accept-Language')?.startsWith('de') === true;
    const [separator, mark] = german ? [';', ','] as const : [',', '.'] as const;
    const line = (cells: readonly string[]) => `${cells.map((text) => quoteField(text, separator)).join(separator)}\r\n`;
    const rows = content.map(({ id }) => state.products.find((product) => product.id === id) as StoredProduct);
    return new Response(`\ufeff${line(FILE_COLUMNS.map(([name]) => name))}${rows.map((product) => line(FILE_COLUMNS.map((column) => {
      const text = textOf(column, field(product, column[1]), state.products) ?? '';
      return column[2] === 'decimal' ? text.replace('.', mark) : neutraliseFormula(text);
    }))).join('')}`, { headers: { 'Content-Type': 'text/csv;charset=UTF-8',
      'Content-Disposition': 'attachment; filename="products.csv"' } });
  });

  /** One wrong value per column: a further one would only be a consequence. */
  function refuse(row: FileRow, header: string, code: string, ...args: string[]): void {
    if (!row.errors.has(header)) {
      row.errors.set(header, { field: header, code, args });
    }
  }

  /** `ProductCellReader`: the value, or `null` when the cell is wrong. */
  function read(row: FileRow, [header, , type]: Column, mark: string, products: readonly NamedRecord[]): { value: unknown } | null {
    const text = [...row.cells].find(([[name]]) => name === header)?.[1].trim() ?? '';
    const wrong = (code: string, ...args: string[]): null => {
      if (text !== '' || !row.creates) {
        refuse(row, header, code, ...args);
      }
      return null;
    };
    const record = (name: string): number | string => {
      const records = recordsOf(type, products);
      const found = records.filter(({ id, name: known, abbreviation }) => `#${id}` === name || comparisonKey(known) === comparisonKey(name)
        || (abbreviation !== undefined && comparisonKey(abbreviation) === comparisonKey(name)));
      return found.length === 1 ? (found[0] as NamedRecord).id : found.length === 0 ? 'NAME_UNKNOWN' : 'NAME_AMBIGUOUS';
    };
    if (text === '') {
      const isRequired = ['boolean', 'kind', 'dueType', 'chillMode'].includes(type) || header === 'stockUnit';
      return isRequired ? wrong('NOT_NULL') : { value: type === 'tags' ? [] : undefined };
    }
    const max = MAX_LENGTH[header];
    if (max !== undefined && text.length > max) {
      return wrong('TEXT_TOO_LONG', String(max));
    }
    switch (type) {
      case 'text': case 'name':
        return { value: text };
      case 'boolean': {
        const truth = TRUTH[text.toLowerCase()];
        return truth === undefined ? wrong('VALUE_NOT_ALLOWED') : { value: truth };
      }
      case 'kind': case 'dueType': case 'chillMode': {
        const value = ENUMS[type]?.find((entry) => entry === text.toUpperCase());
        return value === undefined ? wrong('VALUE_NOT_ALLOWED') : { value };
      }
      case 'id': case 'integer':
        return /^-?\d{1,9}$/.test(text) ? { value: Number(text) } : wrong('INVALID');
      case 'decimal':
        return new RegExp(`^-?\\d+(?:\\${mark}\\d+)?$`).test(text) ? { value: Number(text.replace(mark, '.')) }
          : wrong('CSV_NUMBER_FORMAT', mark);
      case 'tags': {
        const ids = (text.match(/(?:\\.|[^|\\])+/g) ?? []).map((name) => record(name.replace(/\\(.)/g, '$1').trim()));
        const unknown = ids.find((id) => typeof id === 'string');
        return unknown === undefined ? { value: (ids as number[]).sort((left, right) => left - right) } : wrong(unknown);
      }
      default: {
        const id = record(text);
        return typeof id === 'string' ? wrong(id) : { value: id };
      }
    }
  }

  /** `ProductImportMatcher`: rows with an id first; a name that such a row takes from its product is free. */
  function match(rows: readonly FileRow[]): void {
    const cellOf = (row: FileRow, header: string) => [...row.cells].find(([[name]]) => name === header)?.[1].trim() ?? '';
    const taken = new Map<number, FileRow>();
    const claim = (row: FileRow, id: number, header: string): void => {
      if (taken.has(id)) {
        refuse(row, header, 'DUPLICATE');
      } else {
        taken.set(id, row);
        row.productId = id;
      }
    };
    rows.forEach((row) => {
      const name = cellOf(row, 'name');
      if (name.length > NAME_LENGTH) {
        refuse(row, 'name', 'NAME_TOO_LONG');
      } else if (name !== '') {
        row.name = name;
      }
    });
    const storedAs = (name: string) => state.products.find((product) => comparisonKey(product.name) === comparisonKey(name));
    rows.filter((row) => cellOf(row, 'id') !== '').forEach((row) => {
      const id = cellOf(row, 'id');
      if (!/^\d{1,18}$/.test(id)) {
        refuse(row, 'id', 'INVALID');
      } else if (state.products.some((product) => product.id === Number(id))) {
        claim(row, Number(id), 'id');
      } else {
        refuse(row, 'id', 'UNKNOWN_ID');
      }
    });
    rows.filter((row) => cellOf(row, 'id') === '').forEach((row) => {
      if (row.name === undefined) {
        refuse(row, 'name', 'REQUIRED');
        return;
      }
      const found = storedAs(row.name);
      const newName = found === undefined ? undefined : taken.get(found.id)?.name;
      const isRenamed = found !== undefined && newName !== undefined && cellOf(taken.get(found.id) as FileRow, 'id') !== ''
        && storedAs(newName)?.id !== found.id;
      if (found === undefined || isRenamed) {
        row.creates = true;
      } else {
        claim(row, found.id, 'name');
      }
    });
  }

  function importFile(text: string): { answers: ImportRowResponse[]; found: Violation[]; save: () => void } {
    const { rows, mark, columns } = readFile(text);
    match(rows);
    const provisional = (index: number) => -1 - index;
    const newNames = new Map(rows.flatMap((row, index) => (row.name === undefined || (row.productId === undefined && !row.creates) ? []
      : [[row.productId ?? provisional(index), row.name] as const])));
    const after: NamedRecord[] = [...state.products.map(({ id, name }) => ({ id, name: newNames.get(id) ?? name })),
      ...[...newNames].filter(([id]) => id < 0).map(([id, name]) => ({ id, name }))];
    const bodies = rows.map((row, index): StoredProduct | undefined => {
      const current = state.products.find(({ id }) => id === row.productId);
      let body = { ...(current ?? { ...options.defaults, keyIds: [], id: provisional(index), version: 0, stockEntries: 0 }) } as StoredProduct;
      columns.filter(([name]) => name !== 'id').forEach((column) => {
        const cell = read(row, column, mark, after);
        if (cell !== null) {
          body = withField(body, column[1], cell.value) as StoredProduct;
        }
      });
      if (current === undefined && !row.creates) {
        return undefined;
      }
      const converted = options.stockUnits.converted(current, body, (name) => columns.some(([, known]) => known === name));
      converted.violations.forEach(({ field: name, code, args = [] }) => refuse(row, name, code, ...args));
      return converted.after;
    });
    const products = [...state.products.map((product) => bodies.find((body) => body?.id === product.id) ?? product),
      ...bodies.filter((body) => body !== undefined && body.id < 0) as StoredProduct[]];
    const headerOf = (name: string) => FILE_COLUMNS.find(([, known]) => known === name.replace(/\[\d+]$/, ''))?.[0] ?? name;
    const answers = rows.map((row, index): ImportRowResponse => {
      const [body, current] = [bodies[index], state.products.find(({ id }) => id === row.productId)];
      const known = { row: row.number, name: body?.name ?? row.name ?? '', ...(row.productId === undefined ? {} : { productId: row.productId }) };
      if (body !== undefined) {
        const isTaken = products.some(({ id, name }) => id !== body.id && comparisonKey(name ?? '') === comparisonKey(body.name ?? ''));
        [...options.violations(body), ...(isTaken ? [{ field: 'name', code: 'NAME_NOT_UNIQUE' }] : []),
          ...options.stockUnits.violations(current, body), ...options.violationsAfterName(body, current, products)]
          .forEach((violation) => refuse(row, headerOf(violation.field), violation.code, ...violation.args ?? []));
      }
      const errors = byColumn(row.errors).map(({ field: header, code, args = [] }) => ({ field: header, code,
        message: serverText(`server.validation.${code}`, ...args) }));
      if (body === undefined) {
        return { ...known, changes: [], errors, warnings: [] };
      }
      const stored = options.store(body);
      const changes = FILE_COLUMNS.slice(1).flatMap((column) => {
        const [before, now] = [current === undefined ? undefined : field(current, column[1]), field(stored, column[1])];
        const [oldValue, newValue] = [textOf(column, before, state.products), textOf(column, now, after)];
        return (column[2] === 'product' ? before === now : oldValue === newValue) ? []
          : [{ column: column[0], ...(oldValue === undefined ? {} : { oldValue }), ...(newValue === undefined ? {} : { newValue }) }];
      });
      return { ...known, action: current === undefined ? 'CREATED' : changes.length === 0 ? 'UNCHANGED' : 'CHANGED', changes, errors,
        warnings: body.nutrition === undefined ? [] : options.warningsOf(body.nutrition) };
    });
    return { answers,
      found: rows.flatMap((row, index) => byColumn(row.errors).map((violation) => ({ ...violation, field: `rows[${index}].${violation.field}` }))),
      save: () => {
        const ids = new Map(bodies.filter((body) => body !== undefined && body.id < 0).map((body) => [body?.id, options.nextId()]));
        bodies.forEach((body, index) => {
          if (body === undefined || answers[index]?.action === 'UNCHANGED') {
            return;
          }
          const { id, version, stockEntries, ...values } = options.store(body) as StoredProduct;
          const own = { ...values, parentProductId: ids.get(values.parentProductId) ?? values.parentProductId };
          const newId = ids.get(id);
          if (newId === undefined) {
            const current = state.products.find((product) => product.id === id) as StoredProduct;
            options.stockUnits.restate(current, own.stockUnitId);
            replaceProperties(current, own);
            options.changed(id);
          } else {
            state.products.push({ ...own, id: newId, version, stockEntries });
            (answers[index] as ImportRowResponse).productId = newId;
          }
        });
      } };
  }

  server.on('POST', `${path}/import`, async (request) => {
    const dryRun = new URL(request.url).searchParams.get('dryRun') === 'true';
    const file = (await request.formData()).get('file') as File;
    if (file.size > MAX_BYTES) {
      return problem(413, 'PAYLOAD_TOO_LARGE');
    }
    try {
      const { answers, found, save } = importFile(await file.text());
      if (!dryRun && found.length > 0) {
        return refusedStockUnit(found) ?? refusal(found);
      }
      if (!dryRun) {
        save();
      }
      const count = (action: string) => answers.filter((row) => row.errors.length === 0 && row.action === action).length;
      return jsonResponse({ dryRun, created: count('CREATED'), changed: count('CHANGED'), unchanged: count('UNCHANGED'),
        refused: answers.filter(({ errors }) => errors.length > 0).length, rows: answers });
    } catch (error) {
      if (error instanceof FileRefused) {
        return invalid({ field: 'file', code: error.code, args: [...error.args] });
      }
      throw error;
    }
  });
}

/** 409 when only the state of the products stands against the file, else 400. */
function refusal(violations: readonly Violation[]): Response {
  if (violations.some(({ code }) => !CONFLICTS.includes(code))) {
    return invalid(...violations);
  }
  const code = violations.some((violation) => violation.code === 'CONCURRENT_MODIFICATION')
    ? 'CONCURRENT_MODIFICATION' : 'NAME_NOT_UNIQUE';
  return problemResponse(409, code, serverText(`server.error.${code}`), { errors: violations.map((violation) => ({
    field: violation.field, code: violation.code, message: serverText(`server.validation.${violation.code}`) })) });
}
