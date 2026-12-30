import type {
  Ref as RecordRef, StateActionResponse, StockedEntryResponse, StockOverviewRowResponse, StockTransactionResponse,
} from '@/api';

/** What a page knows of the product a booking is for. */
export interface BookingProduct extends RecordRef {
  kind: StockOverviewRowResponse['kind'];
  stockUnit: StockOverviewRowResponse['stockAmount']['unit'];
}

/** An entry as the overview, the leftovers and the expiring stock show it; the dialog books against its `entry.version`. */
export type BookedEntry = StockedEntryResponse;

/** What the dialog starts with; without either the user chooses in it. */
export interface BookingStart {
  /** The product; the server, or the user in the dialog, chooses among its entries (FM-S-4). */
  product?: BookingProduct;
  /** This entry. */
  entry?: BookedEntry;
}

/** The bookings a page can ask for (W03.3, W03.4, W03.7, W19, W20), each with what the caller hands over. */
export interface BookingRequests {
  /** FM-BK-7: without a shopping list. */
  purchase: { product?: BookingProduct };
  consumption: BookingStart;
  spoilage: BookingStart;
  opening: BookingStart;
  transfer: BookingStart;
  split: BookingStart;
  /** FM-BK-14: entries of one product in one state. */
  merge: { entries?: readonly BookedEntry[] };
  /** FM-ST-3: one of the actions the server names for the entry. */
  stateChange: BookingStart & { action?: StateActionResponse };
  /** W03.7. */
  amount: { entry: BookedEntry };
  dueDate: { entry: BookedEntry };
  chillFrom: { entry: BookedEntry };
  container: { entry: BookedEntry };
  note: { entry: BookedEntry };
  /** W03.3; never for a dish (FM-CK-9). */
  shoppingList: { product: BookingProduct };
}

export type BookingKind = keyof BookingRequests;
/** One request; `kind` tells which. */
export type BookingRequest<K extends BookingKind = BookingKind> =
  { [P in K]: { readonly kind: P } & Readonly<BookingRequests[P]> }[K];

/** What was booked; without a transaction for what the journal does not know (a note, the shopping list). */
export interface BookingResult {
  readonly transaction?: StockTransactionResponse;
  /** Of a booking whose content could not be read: it can be undone all the same. */
  readonly transactionId?: number;
  /** What the same save booked after it (W06.6: a transfer, then a correction): "undo" reverses these first, the last one first. */
  readonly later?: readonly StockTransactionResponse[];
  /** The save changed container type, tare or note as well: no booking, so "undo" does not restore them. */
  readonly detailsChanged?: boolean;
}
