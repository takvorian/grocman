import {
  api, call, callForFile, requestTimeout, type LabelFormatCreateRequest, type LabelFormatUpdateRequest, type ScanResponse,
} from '@/api';
import type { LabelFormat, PrintJob, PrintListEntry } from '@/shared/labels';

/** The resources of W27 under the names the pages use; those the page of a product uses too are in `@/shared/labels`. */
export {
  addToPrintList, DEFAULT_FORMAT_SETTING, loadAllFormats, loadDefaultFormatId, saveLabelText,
} from '@/shared/labels';
export type { LabelFormat, LabelPreview, PrintItem, PrintListEntry } from '@/shared/labels';

const PDF = 'application/pdf';
/** W27.4: 2,000 labels take longer than an ordinary request. */
const PDF_TIMEOUT_MS = 120_000;
export function loadFormat(id: number, signal?: AbortSignal): Promise<LabelFormat> {
  return call(api.getLabelFormat({ path: { id }, signal }));
}

export function createFormat(body: LabelFormatCreateRequest): Promise<LabelFormat> {
  return call(api.createLabelFormat({ body }));
}

export function updateFormat(id: number, body: LabelFormatUpdateRequest): Promise<LabelFormat> {
  return call(api.updateLabelFormat({ path: { id }, body }));
}

export function deleteFormat(id: number, headers: Record<string, string>): Promise<unknown> {
  return call(api.deleteLabelFormat({ path: { id }, headers }));
}

/** W27.4: the sheet of a format with nothing but the frames of its labels. */
export async function loadTestPage(id: number): Promise<Blob> {
  return (await callForFile(api.getLabelFormatTestPage({ path: { id }, parseAs: 'blob' }), PDF)).file;
}

export async function loadPrintList(): Promise<PrintListEntry[]> {
  return (await call(api.getPrintList())).entries;
}

export function changeCopies({ id, version }: PrintListEntry, copies: number): Promise<PrintListEntry> {
  return call(api.updatePrintListEntry({ path: { id }, body: { copies, version } }));
}

export function removeEntry(id: number, headers: Record<string, string>): Promise<unknown> {
  return call(api.removeFromPrintList({ path: { id }, headers }));
}

export function clearPrintList(): Promise<unknown> {
  return call(api.clearPrintList());
}

export async function createLabelsPdf(job: PrintJob): Promise<Blob> {
  return (await callForFile(api.printLabels({ body: job, parseAs: 'blob', headers: requestTimeout(PDF_TIMEOUT_MS) }),
    PDF)).file;
}

/** The product of a barcode or a label; `undefined` when the code is one of something else. */
export async function findScanned(code: string): Promise<ScannedProduct | undefined> {
  const answer: ScanResponse = await call(api.resolveScan({ query: { code } }));
  return answer.product;
}
export type ScannedProduct = NonNullable<ScanResponse['product']>;
