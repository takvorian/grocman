import { computed, type ComputedRef } from 'vue';
import { useRouter } from 'vue-router';
import {
  BOOKING_KINDS, isBookingAvailable, useStockBooking, type BookedEntry, type BookingKind, type BookingProduct,
  type BookingRequest,
} from '@/shared/booking';
import type { PageAccess } from '@/shared/composables/pageAccess';
import { useText } from '@/shared/i18n';
import { ACTION_ICON_NAMES } from '@/shared/transitions';
import type { MenuAction, MenuEntry } from '@/shared/ui';
import type { StockRow } from './stockApi';
import type { MergeableEntries, StockLine } from './stockLines';

const PRODUCT_ROUTE = 'product';
/** W03.7, in the order of the menu. */
const DETAIL_KINDS = ['amount', 'dueDate', 'chillFrom', 'container', 'note'] as const;
const ENTRY_KINDS = ['consumption', 'opening', 'spoilage', 'transfer', 'split', 'stateChange', ...DETAIL_KINDS] as const;

export interface StockActions {
  /** The booking has a dialog and the user may book it. */
  offers(kind: BookingKind): boolean;
  /** Any action of a line can be there. */
  readonly any: ComputedRef<boolean>;
  /** Whether the pages of the products can be opened. */
  readonly leadsToProducts: ComputedRef<boolean>;
  buttons(line: StockLine): MenuAction[];
  menu(line: StockLine): MenuEntry[];
  /** W04.6: what can be done with a product; `hasStock`: there is something to take from. */
  ofProduct(product: BookingProduct, hasStock: boolean): MenuAction[];
  purchase(product?: BookingProduct): Promise<void>;
  merge(marked: MergeableEntries): Promise<void>;
}

function bookingProduct({ product, kind, stockAmount: { unit } }: StockRow): BookingProduct {
  return { id: product.id, name: product.name, kind, stockUnit: unit };
}

/**
 * W03.3, W03.4, W03.7: what can be done with a line. Every booking goes through `useStockBooking`: the list is read again
 * whenever the stock changed, and the focus is back on the control, or on the list if that went with its line (Q-UX-1).
 */
export function useStockActions(access: PageAccess, reload: () => Promise<void>): StockActions {
  const { t } = useText();
  const router = useRouter();
  const booking = useStockBooking(reload);
  const offers = (kind: BookingKind): boolean => isBookingAvailable(kind)
    && access.holdsAny([BOOKING_KINDS[kind].permission]);
  const leadsToProducts = computed(() => access.leadsTo(PRODUCT_ROUTE, { id: 1 }));

  async function ask(request: BookingRequest): Promise<void> {
    await booking.book(request);
  }

  /** The action if it is offered: `flatMap` leaves out the others. */
  function action(request: BookingRequest): MenuAction[] {
    const { label, icon } = BOOKING_KINDS[request.kind];
    return offers(request.kind)
      ? [{ kind: 'action', id: request.kind, label: t(label), icon, select: () => void ask(request) }] : [];
  }

  const ofProduct = (product: BookingProduct, hasStock: boolean): MenuAction[] => [
    ...(hasStock ? action({ kind: 'consumption', product }) : []),
    ...(product.kind === 'DISH' ? [] : action({ kind: 'shoppingList', product })), // FM-CK-9
  ];

  function ofRow(row: StockRow): MenuAction[] {
    const product = bookingProduct(row);
    return [
      ...ofProduct(product, row.entries.length > 0),
      ...(leadsToProducts.value ? [{ kind: 'action' as const, id: 'details', label: t('web.stock.details'),
        icon: 'edit' as const,
        select: () => void router.push({ name: PRODUCT_ROUTE, params: { id: product.id } }) }] : []),
    ];
  }

  function ofEntry(entry: BookedEntry): MenuAction[] {
    return [
      ...action({ kind: 'consumption', entry }),
      ...(entry.entry.opened ? [] : action({ kind: 'opening', entry })),
      ...action({ kind: 'spoilage', entry }),
      ...action({ kind: 'transfer', entry }),
      ...action({ kind: 'split', entry }),
    ];
  }

  /** FM-ST-3: exactly the actions the server names for the entry. */
  function stateChanges(entry: BookedEntry): MenuAction[] {
    return entry.stateActions.flatMap((change) => action({ kind: 'stateChange', entry, action: change })
      .map((offered) => ({ ...offered, id: `state-${change.id}`, label: change.name, icon: ACTION_ICON_NAMES[change.icon] })));
  }

  function group(id: string, label: string, actions: readonly MenuAction[]): MenuEntry[] {
    return actions.length === 0 ? [] : [{ kind: 'group', id, label, actions }];
  }

  return {
    offers,
    any: computed(() => leadsToProducts.value || offers('shoppingList') || ENTRY_KINDS.some(offers)),
    leadsToProducts,
    ofProduct,
    buttons: ({ row, entry }) => (entry === undefined ? ofRow(row) : ofEntry(entry)),
    menu({ row, entry, isPart }) {
      return entry === undefined ? [] : [
        ...group('state', t(BOOKING_KINDS.stateChange.label), stateChanges(entry)),
        ...group('details', t('web.stock.changeDetails'), DETAIL_KINDS.flatMap((kind) => action({ kind, entry }))),
        // an entry on a line of its own has no line of its product above it
        ...(isPart ? [] : group('product', row.product.name, ofRow(row))),
      ];
    },
    purchase: (product) => ask({ kind: 'purchase', ...(product === undefined ? {} : { product }) }),
    merge: ({ entries }) => ask({ kind: 'merge', entries }),
  };
}
