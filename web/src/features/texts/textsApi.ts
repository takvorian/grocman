import {
  api, call, callForText, ErrorCode, requestTimeout, type ApiError, type LanguageDetailsResponse,
  type LanguageProgressResponse, type TextImportResponse, type TextKeyResponse, type TextResponse,
} from '@/api';
import { MAX_PAGE_SIZE } from '@/shared/list';

/** W25: the calls of the texts feature, typed by the contract (`/i18n/texts`, `/i18n/languages`). */

/** The fallback language (Q-I18N-5): every key has a text in it; its column is always shown. */
export const FALLBACK = 'en';
/** W25.4: the export formats of the contract. */
export const TRANSFER_FORMATS = ['properties', 'json'] as const;
export type TransferFormat = (typeof TRANSFER_FORMATS)[number];
/** W25.4: largest importable file (contract: 2 MiB, else 413). */
export const IMPORT_MAX_BYTES = 2 * 1024 * 1024;
/** W25.4: an upload or a large export may take longer than an ordinary request. */
export const TRANSFER_TIMEOUT_MS = 120_000;
const JSON_TYPE = 'application/json';
const PROPERTIES_TYPE = 'text/plain;charset=UTF-8';
const FILE_NAME = /filename="?([^";]+)"?/i;

/** All languages, active or not, with versions, by code (a household has a handful). */
export async function maintainedLanguages(): Promise<LanguageDetailsResponse[]> {
  const page = await call(api.maintainedLanguages({ query: { size: MAX_PAGE_SIZE, sort: ['code,asc'] } }));
  return page.content;
}

export async function languageProgress(): Promise<LanguageProgressResponse[]> {
  return (await call(api.languageProgress())).content;
}

/** W25.1: one entry of a key, after a 409: the cell as it is now (`undefined` when the key is gone). */
export async function currentText(key: string, language: string): Promise<TextResponse | undefined> {
  const page = await call(api.listTexts({ query: { search: key, language: [language], size: MAX_PAGE_SIZE } }));
  const row: TextKeyResponse | undefined = page.content.find((candidate) => candidate.key === key);
  return row?.texts.find((entry) => entry.language === language);
}

/** W25.1: a missing text is created without version, an existing one needs the version read. */
export async function saveText(entry: TextResponse, text: string): Promise<TextResponse> {
  const { texts } = await call(api.saveTexts({ body: { texts: [{ key: entry.key, language: entry.language, text,
    ...(entry.version === undefined ? {} : { version: entry.version }) }] } }));
  return texts[0] ?? entry;
}

/** The field of an entry's version in a save, `texts[0].version`. */
const VERSION_FIELD = /^texts\[\d+\]\.version$/;
/** The field error code of a missing value (server `ErrorCodes.FIELD_REQUIRED`). */
const REQUIRED_CODE = 'REQUIRED';

/**
 * W25.1, API-C-6: a save refused because someone else changed the text meanwhile. Besides 409, the server answers a
 * text that was missing when read but exists now (someone filled it) with 400 and `REQUIRED` on the entry's
 * `version` (no version was sent): the same situation, shown the same way.
 */
export function isTextConflict(error: ApiError): boolean {
  return error.code === ErrorCode.CONCURRENT_MODIFICATION || error.fieldErrors.some((fieldError) =>
    VERSION_FIELD.test(fieldError.field) && fieldError.code === REQUIRED_CODE);
}

/** W25.2: back to the shipped default; without one the text is removed (status MISSING). */
export async function resetText(entry: TextResponse, version: number): Promise<TextResponse> {
  const { texts } = await call(api.resetTexts({ body: { texts: [{ key: entry.key, language: entry.language,
    version }] } }));
  return texts[0] ?? entry;
}

/** A downloaded file: name and content as the server sent them. */
export interface ExportedFile {
  fileName: string;
  content: string;
  mimeType: string;
}

/** W25.4: the texts of a language as a file, passed through unchanged; the name from `Content-Disposition`. */
export async function exportTexts(language: string, format: TransferFormat): Promise<ExportedFile> {
  const { text, response } = await callForText(api.exportTexts({ query: { language, format }, parseAs: 'text',
    headers: requestTimeout(TRANSFER_TIMEOUT_MS) }));
  const named = FILE_NAME.exec(response.headers.get('Content-Disposition') ?? '')?.[1];
  return { fileName: named ?? `texts_${language}.${format}`, content: text,
    mimeType: format === 'json' ? JSON_TYPE : PROPERTIES_TYPE };
}

/** The format of a chosen file: JSON by its type or extension, everything else is read as properties. */
export function formatOfFile(file: File): TransferFormat {
  return file.type === JSON_TYPE || file.name.toLowerCase().endsWith('.json') ? 'json' : 'properties';
}

/**
 * W25.4: imports a file into a language, all or nothing (no dry run in the contract). The bytes are sent unchanged
 * (the server reports invalid UTF-8); the content type names the format.
 */
export async function importTexts(language: string, file: File): Promise<TextImportResponse> {
  const bytes = new Uint8Array(await file.arrayBuffer());
  return call(api.importTexts({
    query: { language },
    // The generated type is the JSON variant of the body (one object of strings); the file is sent as it is.
    body: bytes as never,
    bodySerializer: null,
    headers: { 'Content-Type': formatOfFile(file) === 'json' ? JSON_TYPE : PROPERTIES_TYPE,
      ...requestTimeout(TRANSFER_TIMEOUT_MS) },
  }));
}
