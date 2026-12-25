import {
  api, call, callForFile, requestTimeout, type LabelFormatCreateRequest, type LabelFormatResponse,
  type LabelFormatUpdateRequest, type LabelItemRequest, type LabelPreviewResponse, type LabelPrintItemRequest,
  type PrintListEntryResponse, type ProductResponse, type ScanResponse,
} from '@/api';
import { loadAllPages } from '@/shared/list';

/** The resources of W27 under the names the pages use. */
export type LabelFormat = LabelFormatResponse;
export type PrintListEntry = PrintListEntryResponse;
export type PrintItem = LabelPrintItemRequest;
export type LabelPreview = LabelPreviewResponse;
export type LabelSheet = LabelPreview['sheets'][number];
export type PlacedLabel = LabelSheet['labels'][number];

const PDF = 'application/pdf';
/** W27.4: 2,000 labels take longer than an ordinary request. */
const PDF_TIMEOUT_MS = 120_000;
/** The setting of the format the print page starts with: the id of a format, 0 = none (D42 g). */
export const DEFAULT_FORMAT_SETTING = 'labels.defaultFormatId';

/** Every label format, in the order they were created. */
export function loadAllFormats(signal?: AbortSignal, headers?: Record<string, string>): Promise<LabelFormat[]> {
  return loadAllPages((paging) => call(api.listLabelFormats({ query: { ...paging, sort: ['id,asc'] }, signal, headers })));
}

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

/** The id of the default format; `undefined` when none is set. */
export async function loadDefaultFormatId(signal?: AbortSignal): Promise<number | undefined> {
  const settings = await call(api.getSettings({ signal }));
  const setting = settings.find(({ key }) => key === DEFAULT_FORMAT_SETTING);
  const id = Number(setting?.value ?? setting?.defaultValue ?? 0);
  return id > 0 ? id : undefined;
}

export async function loadPrintList(): Promise<PrintListEntry[]> {
  return (await call(api.getPrintList())).entries;
}

/** Adds labels; those of a product already listed are added up. Answers the whole list. */
export async function addToPrintList(items: LabelItemRequest[]): Promise<PrintListEntry[]> {
  return (await call(api.addToPrintList({ body: { items } }))).entries;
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

export interface PrintJob {
  formatId: number;
  items: PrintItem[];
  startPosition: number;
}

/** W27.3: where every label stands and how its text is wrapped and cut. */
export function loadPreview(job: PrintJob, signal?: AbortSignal): Promise<LabelPreview> {
  return call(api.printLabels({ query: { preview: true }, body: job, signal }));
}

export async function createLabelsPdf(job: PrintJob): Promise<Blob> {
  return (await callForFile(api.printLabels({ body: job, parseAs: 'blob', headers: requestTimeout(PDF_TIMEOUT_MS) }),
    PDF)).file;
}

/** W27.1: saves the label text at the product; an empty one removes it, the label then shows the name. */
export async function saveLabelText({ id, version }: PrintListEntry['product'], text: string): Promise<ProductResponse> {
  const { products } = await call(api.patchProducts({ body: { products: [{ id, version,
    labelText: text.trim() || null }] } }));
  return products[0] as ProductResponse;
}

/** The product of a barcode or a label; `undefined` when the code is one of something else. */
export async function findScanned(code: string): Promise<ScannedProduct | undefined> {
  const answer: ScanResponse = await call(api.resolveScan({ query: { code } }));
  return answer.product;
}
export type ScannedProduct = NonNullable<ScanResponse['product']>;
