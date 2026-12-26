import {
  api, call, callForFile, requestTimeout, type ExportProductsData, type ImportRowResponse, type ProductImportResponse,
} from '@/api';
import { enumKey, useText } from '@/shared/i18n';
import { useFormat } from '@/shared/format';
import type { GridColumn } from '@/shared/list/grid';
import { AMOUNT } from './limits';
import type { Product } from './productsApi';

/** W06.5: the calls of the CSV file of products, and how what the server says of its rows is shown. */

export type ExportQuery = Omit<NonNullable<ExportProductsData['query']>, 'page' | 'size'>;
/** What the table shows: the query its rows answer, and how many products that finds. */
export interface ExportedList {
  query: ExportQuery;
  found: number;
}
export type ImportRow = ImportRowResponse;
export type ImportCounts = Pick<ProductImportResponse, 'created' | 'changed' | 'unchanged' | 'refused'>;
type ImportChange = ImportRow['changes'][number];

const CSV_TYPE = 'text/csv';
/** The largest file the server takes (`FileService.MAX_SIZE_BYTES`), in MiB and in bytes. */
export const IMPORT_MAX_MEBIBYTES = 10;
export const IMPORT_MAX_BYTES = IMPORT_MAX_MEBIBYTES * 1024 * 1024;
export const IMPORT_ACCEPT = '.csv,text/csv';
/** 2,000 products are read, checked and written at once. */
const TRANSFER_TIMEOUT_MS = 300_000;

/** The file as the server wrote it, byte by byte: spreadsheets need its byte-order mark. */
export async function exportProducts(query: ExportQuery, signal: AbortSignal): Promise<Blob> {
  const { file } = await callForFile(api.exportProducts({ query, parseAs: 'blob', signal,
    headers: requestTimeout(TRANSFER_TIMEOUT_MS) }), CSV_TYPE);
  return file;
}

/** `dryRun`: only says what the import would do. */
export function importProducts(file: File, dryRun: boolean, signal?: AbortSignal): Promise<ProductImportResponse> {
  return call(api.importProducts({ query: { dryRun }, body: { file }, signal,
    headers: requestTimeout(TRANSFER_TIMEOUT_MS) }));
}

/** The counts of rows, those with errors apart, as the server counts them. */
export function countsOf(rows: readonly ImportRow[]): ImportCounts {
  const accepted = rows.filter(({ errors }) => errors.length === 0);
  const count = (action: ImportRow['action']): number => accepted.filter((row) => row.action === action).length;
  return { created: count('CREATED'), changed: count('CHANGED'), unchanged: count('UNCHANGED'),
    refused: rows.length - accepted.length };
}

const HEADERS: Partial<Record<string, string>> = { keyIds: 'keys', 'nutrition.refAmount': 'nutritionRefAmount',
  'nutrition.refUnitId': 'nutritionRefUnit' };
const TAG_NAME = /(?:\\.|[^|\\])+/gs;
const ESCAPED = /\\(.)/gs;
const PARENT_HEADER = 'parentProduct';

/** The name of a column of the table in the file. */
export function headerOf(key: string): string {
  return HEADERS[key] ?? key.replace(/^nutrition\./, '').replace(/Id$/, '');
}

/** The names of tags as the file separates them: `a|b\|c` are `a` and `b|c`. */
function tagNames(text: string): string[] {
  return (text.match(TAG_NAME) ?? []).map((name) => name.replace(ESCAPED, '$1'));
}

/** Says what an import does with a cell: the columns by their labels, the values as the table shows them. */
export function useImportTexts(columns: () => readonly GridColumn<Product>[]) {
  const { t } = useText();
  const format = useFormat();
  const columnOf = (header: string) => columns().find(({ key }) => headerOf(key) === header);
  const labelOf = (header: string): string => {
    const column = columnOf(header);
    return column === undefined ? t('web.products.bulk.import.number') : t(column.label);
  };

  function valueText(header: string, value: string): string {
    switch (header) {
      case 'kind':
        return t(enumKey('ProductKind', value as Product['kind']));
      case 'dueType':
        return t(enumKey('DueType', value as Product['dueType']));
      case 'chillMode':
        return t(enumKey('ChillMode', value as Product['chillMode']));
    }
    switch (columnOf(header)?.type) {
      case 'boolean':
        return value === 'true' ? t('web.list.yes') : t('web.list.no');
      case 'decimal':
        return format.number(value as `${number}`, AMOUNT.fractionDigits);
      case 'choices':
        return tagNames(value).join(', ');
      default:
        return value;
    }
  }

  return {
    labelOf,
    /** "Tare (g): from “10” to “20”"; `isNew`: there was no value before. */
    changeText({ column, oldValue, newValue }: ImportChange, isNew: boolean): string {
      const [label, before, after] = [labelOf(column), oldValue === undefined ? '' : valueText(column, oldValue),
        newValue === undefined ? '' : valueText(column, newValue)];
      if (column === PARENT_HEADER && oldValue !== undefined && oldValue === newValue) {
        return t('web.products.bulk.import.sameName', [label, after]);
      }
      if (isNew) {
        return t('web.products.bulk.import.value', [label, after]);
      }
      return newValue === undefined ? t('web.products.bulk.import.emptied', [label, before])
        : oldValue === undefined ? t('web.products.bulk.import.filled', [label, after])
          : t('web.products.bulk.import.changedValue', [label, before, after]);
    },
    /** The column as the file and as the table call it. */
    cellText: (header: string, message: string): string =>
      t('web.products.bulk.import.cell', [labelOf(header), header, message]),
  };
}
