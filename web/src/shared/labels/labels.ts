import {
  api, call, type LabelFormatResponse, type LabelItemRequest, type LabelPreviewResponse, type LabelPrintItemRequest,
  type PrintListEntryResponse, type ProductResponse,
} from '@/api';
import { loadAllPages } from '@/shared/list';

/** The resources of the labels (FM-QR) that the print page and the page of a product share. */
export type LabelFormat = LabelFormatResponse;
export type PrintListEntry = PrintListEntryResponse;
export type PrintItem = LabelPrintItemRequest;
export type LabelPreview = LabelPreviewResponse;
export type LabelSheet = LabelPreview['sheets'][number];
export type PlacedLabel = LabelSheet['labels'][number];
/** What a label and its text need to know of a product. */
export type LabelledProduct = PrintListEntry['product'];

/** The longest label text of a product; the server checks it again. */
export const LABEL_TEXT_MAX_LENGTH = 100;
/** The setting of the format the print page starts with: the id of a format, 0 = none (D42 g). */
export const DEFAULT_FORMAT_SETTING = 'labels.defaultFormatId';

/** Every label format, in the order they were created. */
export function loadAllFormats(signal?: AbortSignal, headers?: Record<string, string>): Promise<LabelFormat[]> {
  return loadAllPages((paging) => call(api.listLabelFormats({ query: { ...paging, sort: ['id,asc'] }, signal, headers })));
}

/** The id of the default format; `undefined` when none is set. */
export async function loadDefaultFormatId(signal?: AbortSignal): Promise<number | undefined> {
  const settings = await call(api.getSettings({ signal }));
  const setting = settings.find(({ key }) => key === DEFAULT_FORMAT_SETTING);
  const id = Number(setting?.value ?? setting?.defaultValue ?? 0);
  return id > 0 ? id : undefined;
}

/** W27.2: the format labels are shown with first: the default one if it can be printed, else the first that can. */
export function firstFormat(formats: readonly LabelFormat[], defaultId: number | undefined): LabelFormat | undefined {
  const offered = formats.filter(({ active }) => active);
  return offered.find(({ id }) => id === defaultId) ?? offered[0];
}

/** Adds labels; those of a product already listed are added up. Answers the whole list. */
export async function addToPrintList(items: LabelItemRequest[]): Promise<PrintListEntry[]> {
  return (await call(api.addToPrintList({ body: { items } }))).entries;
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

/** W27.1, W04.8: saves the label text at the product; an empty one removes it, the label then shows the name. */
export async function saveLabelText({ id, version }: Pick<LabelledProduct, 'id' | 'version'>, text: string):
  Promise<ProductResponse> {
  const { products } = await call(api.patchProducts({ body: { products: [{ id, version,
    labelText: text.trim() || null }] } }));
  return products[0] as ProductResponse;
}
