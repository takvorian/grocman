import type {
  LabelFormatCreateRequest, LabelFormatResponse, LabelItemRequest, LabelPreviewResponse, LabelPrintRequest,
  PrintListEntryResponse, SettingResponse,
} from '@/api';
import { plainDecimal } from '@/shared/format';
import { comparisonKey } from '@/shared/list';
import { jsonResponse, noContent, type FakeServer } from '@/test/fakeServer';
import {
  invalid, missing, page, problem, refusedVersion, replaceProperties, versionOf, type Violation,
} from '@/test/masterData/masterDataServer';
import { installNamedRecords, refusedName } from '@/test/masterData/recordsServer';
import { barcodeKey } from '@/test/products/barcodesServer';
import {
  installProductsServer, PRODUCTS_PATH, household as products, type ProductsState, type StoredProduct,
} from '@/test/products/productsServer';
import { installSettingsServer, type SettingsServer } from '@/test/settings/settingsServer';

/**
 * Test support only: the labels API of the backend (label formats, print list, printing, scan resolution, D42) as a
 * stand-in for `FakeServer`, with the products it is about. Codes, statuses and the order of the checks are those of the
 * backend; how a text is wrapped is simplified (a fixed width per character).
 */
export const FORMATS_PATH = '/api/v1/label-formats';
export const PRINT_LIST_PATH = '/api/v1/labels/print-list';
export const ENTRIES_PATH = `${PRINT_LIST_PATH}/entries`;
export const PRINT_PATH = '/api/v1/labels';
export const SCAN_PATH = '/api/v1/scan';

export interface StoredEntry {
  id: number;
  version: number;
  productId: number;
  copies: number;
}

export interface LabelsState {
  products: ProductsState;
  formats: LabelFormatResponse[];
  entries: StoredEntry[];
  nextId: number;
}

const MAX_COPIES = 500;
const MAX_PRODUCTS = 500;
const MAX_LABELS = 2000;
const MAX_TEXT = 100;
const MILLIMETRES_PER_POINT = 25.4 / 72;
const LINE_HEIGHT = 1.2;
const BASELINE = 0.95;
/** The quiet zone of a code, as a share of its size. */
const QUIET_ZONE = 4 / 21;
const RIGHT_TO_LEFT = /[\u0590-\u08ff]/;

const FORMAT = { pageWidth: 210, pageHeight: 297, gapHorizontal: 0, gapVertical: 0, textLines: 2, showBorder: false,
  active: true, layout: 'TEXT_BELOW', version: 0, system: true } as const satisfies Partial<LabelFormatResponse>;

/** Two shipped formats (24 and 65 labels), one of the user (4 labels) and an inactive one. */
export function labelFormats(): LabelFormatResponse[] {
  return [
    { ...FORMAT, id: 1, name: 'A4 · 24 labels', marginTop: 0.5, marginLeft: 0, columns: 3, rows: 8, labelWidth: 70,
      labelHeight: 37, qrSize: 20, fontSize: 7 },
    { ...FORMAT, id: 2, name: 'A4 · 65 labels', marginTop: 10.7, marginLeft: 4.75, columns: 5, rows: 13,
      gapHorizontal: 2.5, labelWidth: 38.1, labelHeight: 21.2, qrSize: 14, textLines: 3, fontSize: 7,
      layout: 'TEXT_BESIDE' },
    { ...FORMAT, id: 3, name: 'Four big ones', system: false, pageWidth: 100, pageHeight: 100, marginTop: 0,
      marginLeft: 0, columns: 2, rows: 2, labelWidth: 50, labelHeight: 50, qrSize: 30, fontSize: 8 },
    { ...FORMAT, id: 4, name: 'Old sheets', system: false, active: false, marginTop: 0, marginLeft: 0, columns: 1,
      rows: 1, labelWidth: 100, labelHeight: 50, qrSize: 30, fontSize: 8 },
  ];
}

/** The household of the products, nothing on the print list. */
export function household(entries: Partial<Record<number, number>> = {}): LabelsState {
  return { products: products(), formats: labelFormats(), nextId: 100,
    entries: Object.entries(entries).map(([productId, copies = 1], index) =>
      ({ id: 11 + index, version: 0, productId: Number(productId), copies })) };
}

/** `labels.defaultFormatId` as the backend declares it: 0 = none. */
export function defaultFormatSetting(value?: number): SettingResponse {
  const setting = { key: 'labels.defaultFormatId', type: 'INTEGER', secret: false, changeable: true, defaultValue: 0 } as const;
  return value === undefined ? { ...setting, stored: false, value: 0 } : { ...setting, stored: true, value, version: 0 };
}

const range = (field: string, value: number, min: number, max: number): Violation[] =>
  (value < min ? [{ field, code: 'DECIMAL_MIN', args: ['true', String(min)] }]
    : value > max ? [{ field, code: 'DECIMAL_MAX', args: ['true', String(max)] }] : []);

function formatViolations(body: LabelFormatCreateRequest): Violation[] {
  const required = missing(body, 'name', 'pageWidth', 'pageHeight', 'marginTop', 'marginLeft', 'columns', 'rows',
    'gapHorizontal', 'gapVertical', 'labelWidth', 'labelHeight', 'qrSize', 'textLines', 'fontSize', 'layout',
    'showBorder', 'active');
  return required.length > 0 ? required : [
    ...range('pageWidth', body.pageWidth, 20, 600), ...range('pageHeight', body.pageHeight, 20, 600),
    ...range('qrSize', body.qrSize, 12, 600), ...range('fontSize', body.fontSize, 4, 72),
  ];
}

const upTo2 = (value: number): string => plainDecimal(Math.ceil(value * 100 - 1e-6) / 100);

/** `LabelFormatRules` (FM-QR-5, FM-QR-6): whether everything fits, all violations at once. */
function sizeViolations(body: LabelFormatCreateRequest): Violation[] {
  const { pageWidth, pageHeight, columns, rows, gapHorizontal, gapVertical, labelWidth, labelHeight, qrSize, fontSize,
    textLines, layout } = body;
  const wide = body.marginLeft + columns * labelWidth + (columns - 1) * gapHorizontal;
  const high = body.marginTop + rows * labelHeight + (rows - 1) * gapVertical;
  const code = qrSize * (1 + 2 * QUIET_ZONE);
  const text = textLines * fontSize * MILLIMETRES_PER_POINT * LINE_HEIGHT;
  const [needsWide, needsHigh] = layout === 'TEXT_BELOW' ? [code, code + text] : [code, Math.max(code, text)];
  const fits = (field: string, limit: string, needed: number, available: number): Violation[] =>
    (needed > available + 1e-6 ? [{ field, code: limit, args: [upTo2(needed), plainDecimal(available)] }] : []);
  return [
    ...(gapHorizontal > pageWidth ? [{ field: 'gapHorizontal', code: 'MAX', args: [plainDecimal(pageWidth)] }] : []),
    ...(gapVertical > pageHeight ? [{ field: 'gapVertical', code: 'MAX', args: [plainDecimal(pageHeight)] }] : []),
    ...fits('columns', 'LABELS_TOO_WIDE', wide, pageWidth), ...fits('rows', 'LABELS_TOO_HIGH', high, pageHeight),
    ...fits('labelWidth', 'LABEL_TOO_NARROW', needsWide, labelWidth),
    ...fits('labelHeight', 'LABEL_TOO_LOW', needsHigh, labelHeight),
  ];
}

/** `LabelLayout`: the lines of a text, cut to the lines of the format. */
function linesOf(text: string, format: LabelFormatResponse, codeSize: number, codeY: number):
  LabelPreviewResponse['sheets'][number]['labels'][number]['lines'] {
  const character = format.fontSize * MILLIMETRES_PER_POINT / 2;
  const height = format.fontSize * MILLIMETRES_PER_POINT * LINE_HEIGHT;
  const isBelow = format.layout === 'TEXT_BELOW';
  const left = isBelow ? 1 : codeSize + 3;
  const longest = Math.floor((format.labelWidth - left - 1) / character);
  const lines: string[] = [];
  for (const word of text.split(' ')) {
    const last = lines.at(-1);
    if (last !== undefined && `${last} ${word}`.length <= longest) {
      lines[lines.length - 1] = `${last} ${word}`;
    } else {
      lines.push(word);
    }
  }
  const cut = lines.slice(0, format.textLines);
  if (lines.length > cut.length) {
    cut[cut.length - 1] = `${cut.at(-1)}…`;
  }
  return cut.map((line, index) => {
    const width = line.length * character;
    return { text: line, width, x: isBelow ? (format.labelWidth - width) / 2 : left,
      baseline: (isBelow ? codeY + codeSize : 2) + (index + BASELINE) * height, rightToLeft: RIGHT_TO_LEFT.test(line) };
  });
}

function preview(format: LabelFormatResponse, start: number, labels: { productId: number; text: string }[]):
  LabelPreviewResponse {
  const { labelWidth, qrSize, columns, rows, layout } = format;
  const places = columns * rows;
  const codeY = qrSize * QUIET_ZONE;
  const sheets: LabelPreviewResponse['sheets'] = [];
  labels.forEach(({ productId, text }, index) => {
    const place = start - 1 + index;
    const number = Math.floor(place / places) + 1;
    sheets[number - 1] ??= { number, skipped: number === 1 ? start - 1 : 0, free: 0, labels: [] };
    sheets[number - 1]?.labels.push({ position: place % places + 1, productId,
      lines: linesOf(text, format, qrSize, codeY) });
  });
  return { codeX: layout === 'TEXT_BELOW' ? (labelWidth - qrSize) / 2 : codeY, codeY, codeSize: qrSize,
    totalLabels: labels.length,
    sheets: sheets.map((sheet) => ({ ...sheet, free: places - sheet.skipped - sheet.labels.length })) };
}

function textViolations(field: string, text: string | undefined): Violation[] {
  if (text === undefined) {
    return [];
  }
  return /[\r\n]/.test(text) ? [{ field, code: 'TEXT_NOT_SINGLE_LINE' }]
    : text.trim().length > MAX_TEXT ? [{ field, code: 'TEXT_TOO_LONG', args: [String(MAX_TEXT)] }] : [];
}

const pdf = (): Response => new Response(new Blob(['%PDF-1.7'], { type: 'application/pdf' }),
  { headers: { 'Content-Type': 'application/pdf' } });

/** Installs the labels API, the products and the settings on the fake server. */
export function installLabelsServer(server: FakeServer, state: LabelsState, defaultFormat?: number): SettingsServer {
  installProductsServer(server, state.products);
  const settings = installSettingsServer(server, [...server.settings, defaultFormatSetting(defaultFormat)]);
  const productOf = (id: number): StoredProduct | undefined => state.products.products.find((entry) => entry.id === id);
  const nextId = () => {
    state.nextId += 1;
    return state.nextId - 1;
  };

  installFormats(server, state, nextId);
  installPrintList(server, state, productOf, nextId);
  installPrinting(server, state, productOf);
  installLabelTexts(server, productOf);

  server.on('GET', SCAN_PATH, (request) => {
    const code = new URL(request.url).searchParams.get('code') ?? '';
    const id = /^grocman:p:(\d+)$/.exec(code)?.[1];
    if (id === undefined && code.startsWith('grocman:')) {
      return jsonResponse({}); // a label of something else
    }
    if (id === undefined && !/^[^\s/\\;%]{1,64}$/.test(code)) {
      return invalid({ field: 'code', code: 'BARCODE_INVALID' });
    }
    const productId = id === undefined
      ? state.products.barcodes.find(({ barcode }) => barcodeKey(barcode) === barcodeKey(code))?.productId : Number(id);
    const found = productId === undefined ? undefined : productOf(productId);
    return found === undefined ? problem(404, id === undefined ? 'BARCODE_NOT_FOUND' : 'LABEL_NOT_FOUND')
      : jsonResponse({ product: { id: found.id, name: found.name, active: found.active } });
  });
  return settings;
}

function installFormats(server: FakeServer, state: LabelsState, nextId: () => number): void {
  server.on('GET', FORMATS_PATH, (request) => {
    const params = new URL(request.url).searchParams;
    const active = params.get('active');
    return page(state.formats.filter((format) => active === null || String(format.active) === active), params,
      { name: ({ name }) => comparisonKey(name), active: (format) => format.active }, (format) => format);
  });
  installNamedRecords<LabelFormatResponse, LabelFormatCreateRequest>(server, {
    path: FORMATS_PATH, records: () => state.formats, inUseCode: '', violations: formatViolations,
    refused(body) {
      const found = sizeViolations(body);
      return refusedName(body.name) ?? (found.length === 0 ? undefined : invalid(...found));
    },
    store: (body) => ({ ...body, name: body.name.trim() }), uses: () => 0, response: (format) => format, nextId,
    created: (id, body) => ({ ...body, id, version: 0, system: false, name: body.name.trim() }),
  });
  server.on('GET', new RegExp(`^${FORMATS_PATH}/(\\d+)/test-page$`), (_request, match) =>
    (state.formats.some(({ id }) => id === Number(match[1])) ? pdf() : problem(404, 'NOT_FOUND')));
}

type FindProduct = (id: number) => StoredProduct | undefined;

function installPrintList(server: FakeServer, state: LabelsState, productOf: FindProduct, nextId: () => number): void {
  const response = ({ id, version, copies, productId }: StoredEntry): PrintListEntryResponse => {
    const { version: productVersion, name, labelText, active } = productOf(productId) as StoredProduct;
    return { id, version, copies, product: { id: productId, version: productVersion, name, active,
      ...(labelText === undefined ? {} : { labelText }) } };
  };
  /** The entries go with their product. */
  const entries = () => {
    state.entries = state.entries.filter(({ productId }) => productOf(productId) !== undefined);
    return state.entries;
  };
  const list = () => jsonResponse({ entries: entries().map(response),
    totalLabels: entries().reduce((sum, { copies }) => sum + copies, 0) });

  function additionViolations(items: LabelItemRequest[]): Violation[] {
    const found = items.flatMap(({ productId, copies }, index): Violation[] => {
      const listed = entries().find((entry) => entry.productId === productId)?.copies ?? 0;
      return productOf(productId) === undefined ? [{ field: `items[${index}].productId`, code: 'UNKNOWN_ID' }]
        : listed + copies > MAX_COPIES ? [{ field: `items[${index}].copies`, code: 'MAX', args: [String(MAX_COPIES)] }] : [];
    });
    const added = items.filter(({ productId }) => !entries().some((entry) => entry.productId === productId)).length;
    return [...found, ...(entries().length + added > MAX_PRODUCTS
      ? [{ field: 'items', code: 'PRINT_LIST_FULL', args: [String(MAX_PRODUCTS)] }] : [])];
  }

  server.on('GET', PRINT_LIST_PATH, list);
  server.on('DELETE', PRINT_LIST_PATH, () => {
    state.entries = [];
    return noContent();
  });
  server.on('POST', ENTRIES_PATH, async (request) => {
    const { items } = await request.json() as { items: LabelItemRequest[] };
    const violations = additionViolations(items);
    if (violations.length > 0) {
      return invalid(...violations);
    }
    for (const { productId, copies } of items) {
      const listed = entries().find((entry) => entry.productId === productId);
      if (listed === undefined) {
        state.entries.push({ id: nextId(), version: 0, productId, copies });
      } else {
        replaceProperties(listed, { copies: listed.copies + copies });
      }
    }
    return list();
  });
  const ENTRY = new RegExp(`^${ENTRIES_PATH}/(\\d+)$`);
  const find = (match: RegExpExecArray) => entries().find(({ id }) => id === Number(match[1]));
  server.on('PUT', ENTRY, async (request, match) => {
    const { copies, version } = await request.json() as { copies: number; version?: number };
    if (copies > MAX_COPIES) {
      return invalid({ field: 'copies', code: 'MAX', args: [String(MAX_COPIES)] });
    }
    const entry = find(match);
    const refusal = refusedVersion(version, entry);
    if (entry === undefined || refusal !== undefined) {
      return refusal ?? problem(404, 'NOT_FOUND');
    }
    replaceProperties(entry, { copies });
    return jsonResponse(response(entry));
  });
  server.on('DELETE', ENTRY, (request, match) => {
    const entry = find(match);
    const refusal = refusedVersion(versionOf(request), entry);
    if (refusal === undefined) {
      state.entries = state.entries.filter((other) => other !== entry);
    }
    return refusal ?? noContent();
  });
}

function installPrinting(server: FakeServer, state: LabelsState, productOf: FindProduct): void {
  server.on('POST', PRINT_PATH, async (request) => {
    const isPreview = new URL(request.url).searchParams.get('preview') === 'true';
    const { formatId, items, startPosition = 1 } = await request.json() as LabelPrintRequest;
    const unsaved = items.flatMap(({ labelText }, index) => (labelText === undefined ? []
      : [{ field: `items[${index}].labelText`, code: 'LABEL_TEXT_UNSAVED' }]));
    if (!isPreview && unsaved.length > 0) {
      return invalid(...unsaved);
    }
    const format = state.formats.find(({ id }) => id === formatId);
    if (format?.active !== true) {
      return invalid({ field: 'formatId', code: format === undefined ? 'UNKNOWN_ID' : 'REFERENCE_INACTIVE' });
    }
    const places = format.columns * format.rows;
    const labels = items.reduce((sum, { copies }) => sum + copies, 0);
    const violations: Violation[] = [
      ...items.flatMap(({ productId }, index) => (productOf(productId) === undefined
        ? [{ field: `items[${index}].productId`, code: 'UNKNOWN_ID' }] : [])),
      ...items.flatMap(({ labelText }, index) => textViolations(`items[${index}].labelText`, labelText)),
      ...(startPosition > places ? [{ field: 'startPosition', code: 'MAX', args: [String(places)] }] : []),
      ...(labels > MAX_LABELS ? [{ field: 'items', code: 'TOO_MANY_LABELS', args: [String(MAX_LABELS)] }] : []),
    ];
    if (violations.length > 0) {
      return invalid(...violations);
    }
    return isPreview ? jsonResponse(preview(format, startPosition, items.flatMap(({ productId, copies, labelText }) => {
      const { name, labelText: saved } = productOf(productId) as StoredProduct;
      return Array.from({ length: copies }, () => ({ productId, text: (labelText ?? saved ?? '').trim() || name }));
    }))) : pdf();
  });
}

/** `PATCH /products` as far as the page of the labels uses it: the label text of single products. */
function installLabelTexts(server: FakeServer, productOf: FindProduct): void {
  server.on('PATCH', PRODUCTS_PATH, async (request) => {
    const { products: [change] } = await request.json() as
      { products: { id: number; version?: number; labelText: string | null }[] };
    const { id, version, labelText } = change as { id: number; version?: number; labelText: string | null };
    const found = productOf(id);
    if (found === undefined) {
      return invalid({ field: 'products[0].id', code: 'UNKNOWN_ID' });
    }
    if (version !== found.version) {
      return problem(409, 'CONCURRENT_MODIFICATION');
    }
    const violations = textViolations('products[0].labelText', labelText ?? undefined);
    if (violations.length > 0) {
      return invalid(...violations);
    }
    replaceProperties(found, { labelText: labelText?.trim() });
    const answer = await server.handlerFor('GET', `${PRODUCTS_PATH}/${id}`)(request);
    return jsonResponse({ products: [await answer.json()] });
  });
}
