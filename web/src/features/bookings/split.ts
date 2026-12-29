import { computed, nextTick, watch } from 'vue';
import {
  api, call, type ContainerTypeResponse, type DivisionPreviewLineResponse, type DivisionPreviewPartResponse, type Ref as RecordRef, type SplitRequest, type StockEntryResponse,
} from '@/api';
import type { BookingResult, BookingStart } from '@/shared/booking';
import {
  AMOUNT_RULES, EMPTY_HEAD, fieldOfLine, FREEZER_RULE, headRequest, idOf, loadContainerTypes, loadLocations, present, useBookingPreview,
  useFreezerConfirmations, useProductBooking, useProposals, useRecordField, useSeenEntry, useUnitsOfEntry,
  type BookingPreview, type EnterableUnits, type EntryOption, type ProductBooking,
  type Proposals, type RecordField,
} from '@/shared/booking/form';
import { calendarDate, decimal, required, type Validator } from '@/shared/form';
import { fromApiNumber, isLocalDateTime } from '@/shared/format';
import { textKey } from '@/shared/i18n';
import {
  bookedPart, CONTENT_FIELDS, contentOf, contentOfEntry, fieldOf, NO_PART, partAt, previewedPart, proposalsOf, TARE_RULE, type SplitPart, type SplitValues,
} from './splitRequest';

const splitEntry = (stockEntryId: string, version: number | undefined): Pick<SplitRequest, 'stockEntryId' | 'version'> =>
  ({ stockEntryId: Number(stockEntryId), ...present({ version }) });

/** The answer of a preview with the parts it is about: those that have an amount; they come and go while the server is asked. */
interface SplitPreview {
  readonly keys: readonly number[];
  readonly line: DivisionPreviewLineResponse | undefined;
}

const INITIAL: SplitValues = { ...EMPTY_HEAD, productId: '', stockEntryId: '', version: '', parts: [NO_PART] };

/**
 * W20.2, FM-BK-13: the form of a split: parts taken out of one entry, each an entry of its own afterwards. What stays is the rest: it has no
 * input, the preview says how much it is. The fields of a part hold what the entry has, then what the preview says (`useProposals`).
 */
export function useSplit(start: BookingStart, events: { booked: (result: BookingResult) => void; changed: () => void }) {
  const subject: ProductBooking<SplitValues> = useProductBooking<SplitValues, SplitRequest>({
    kind: 'split', type: 'SPLIT', start, initial: INITIAL, events,
    begin: ({ stockUnit }, entry) => ({ stockEntryId: entry === undefined ? '' : String(entry.id),
      parts: [{ ...NO_PART, unit: String(stockUnit.id), ...(entry === undefined ? {} : contentOfEntry(entry)) }] }),
    rules: {
      stockEntryId: [required()], 'parts[].amount': AMOUNT_RULES,
        'parts[].unit': [required(), (value, context) => units.available(value, context)],
        'parts[].dueDate': [calendarDate()],
      'parts[].locationId': [required(), ownOr(({ location }) => location, () => locations)],
      'parts[].containerTypeId': [ownOr(({ containerType }) => containerType, () => containerTypes)],
      'parts[].tareWeight': [decimal(TARE_RULE)], 'parts[].confirmNotFreezable': [FREEZER_RULE],
    },
    entryField: 'stockEntryId',
    firstField: (known) => ((known ?? []).length > 0 ? 'stockEntryId' : undefined),
    labels: {
      stockEntryId: textKey('web.booking.entry.label'), 'parts[].amount': textKey('web.booking.amount.amount'), 'parts[].unit': textKey('web.booking.amount.unit'),
      'parts[].locationId': textKey('web.booking.record.location'), 'parts[].opened': textKey('web.bookings.split.opened'),
      'parts[].containerTypeId': textKey('web.booking.record.containerType'), 'parts[].tareWeight': textKey('web.booking.record.tareWeight'),
      'parts[].dueDate': textKey('web.booking.date.due'), 'parts[].confirmNotFreezable': textKey('web.booking.freezer.confirm'),
    },
    fieldOf,
    refused: (error) => [locations, containerTypes, units].forEach((field) => field.refused(error)),
    request: (values) => ({ ...headRequest(values), ...splitEntry(values.stockEntryId, idOf(values.version)), parts: values.parts.map(bookedPart) }),
    send: (body, headers) => call(api.bookSplit({ body, headers })),
  });
  const { booking, entries, known, product } = subject;
  const { form } = booking;
  const rows = form.rows<SplitPart>('parts');
  const entry = computed(() => known.value?.find(({ id }) => String(id) === form.values.stockEntryId));

  const units: EnterableUnits = useUnitsOfEntry({
    product: () => product.chosen.value, booking,
    fields: () => rows.items.map((_part, index) => fieldOfLine(partAt(index), 'unit')), entry: () => entry.value });

  /** A part may stay where the entry is and in what it is, active or not. */
  function ownOr(own: (of: StockEntryResponse) => RecordRef | undefined, field: () => RecordField): Validator {
    return (value, context) => {
      const id = entry.value === undefined ? undefined : own(entry.value)?.id;
      return id !== undefined && String(id) === value ? undefined : field().available(value, context);
    };
  }

  /** The parts the preview can be asked about, by their row. */
  const asked = () => rows.items.flatMap((_part, index) => {
    const request = previewedPart(form, index);
    return request === undefined ? [] : [{ key: rows.key(index), request }];
  });
  const previewRequest = (): SplitRequest => ({
    ...headRequest({ keyId: '', note: '', occurredAt: isLocalDateTime(form.values.occurredAt) ? form.values.occurredAt : '' }),
    ...splitEntry(form.values.stockEntryId, entry.value?.version), parts: asked().map(({ request }) => request) });

  const seenEntry = useSeenEntry(booking, { entry: () => entry.value, entryField: 'stockEntryId', versionField: 'version',
    refresh: () => entries.load(), changed: events.changed });

  const effect: BookingPreview<SplitPreview> = useBookingPreview<SplitPreview>({
    subject: () => (form.values.stockEntryId === '' || asked().length === 0 ? undefined : form.values.stockEntryId),
    // with the version shown: another state of the entry is another question, and what was said of the one before is outdated
    input: () => JSON.stringify([previewRequest(), asked().map(({ key }) => key)]),
    read: async (signal) => {
      const keys = asked().map(({ key }) => key);
      return { keys, line: await seenEntry.watched(async () =>
        (await call(api.bookSplit({ query: { preview: true }, body: previewRequest(), signal }))).preview?.lines[0]) };
    },
  });
  const partOf = ({ keys, line }: SplitPreview, key: number): DivisionPreviewPartResponse | undefined => line?.parts[keys.indexOf(key)];

  const proposals: Proposals = useProposals<SplitValues, SplitPreview>(booking, effect, {
    proposed: (answer) => rows.items.flatMap((_part, index) => {
      const part = partOf(answer, rows.key(index));
      return part === undefined ? [] : proposalsOf(index, contentOf(part));
    }),
    fields: () => rows.items.flatMap((_part, index) => CONTENT_FIELDS.map((field) => fieldOfLine(partAt(index), field))),
    demanded: () => freezer.unconfirmed(),
    answered: (answer) => rows.items.flatMap((_part, index) =>
      (partOf(answer, rows.key(index)) === undefined ? [] : [fieldOfLine(partAt(index), 'answered')])),
  });

  const ownRecord = (of: (own: StockEntryResponse) => RecordRef | undefined) => (): RecordRef[] =>
    [entry.value === undefined ? undefined : of(entry.value)].filter((record) => record !== undefined);
  const isRepeat = (): boolean => booking.isRepeat();
  const locations = useRecordField({ load: loadLocations, field: 'locationId', named: ownRecord(({ location }) => location),
    chosen: () => form.values.parts.map(({ locationId }) => locationId), isRepeat });
  const containerTypes = useRecordField({ load: loadContainerTypes, field: 'containerTypeId', named: ownRecord(({ containerType }) => containerType),
    chosen: () => form.values.parts.map(({ containerTypeId }) => containerTypeId), isRepeat });

  const freezer = useFreezerConfirmations(form, () => rows.items.map(({ locationId }, index) => {
    const part = effect.value.value === undefined ? undefined : partOf(effect.value.value, rows.key(index));
    return { key: rows.key(index), path: fieldOfLine(partAt(index), 'confirmNotFreezable'), locationId,
      notFreezable: part?.notFreezable === true && String(part.location.id) === locationId };
  }));

  // what the entry has, until the preview knows more (it is asked for parts with an amount only)
  watch(entry, (now) => {
    if (now !== undefined) {
      rows.items.forEach((_part, index) => {
        const isDateEntered = form.holdsInput(fieldOfLine(partAt(index), 'dueDate')); // or emptied: it stays so
        proposalsOf(index, contentOf(now)).forEach(({ path, value }) => booking.propose(path, value));
        if (!isDateEntered) {
          booking.propose(fieldOfLine(partAt(index), 'answered'), contentOfEntry(now).answered);
        }
      });
    }
  });
  /** What the server takes for a container that is chosen without a tare; the entry's own container keeps its own. */
  function tareOf(typeId: string): string {
    if (entry.value !== undefined && String(entry.value.containerType?.id ?? '') === typeId) {
      return contentOf(entry.value).tareWeight;
    }
    return fromApiNumber((containerTypes.list.records.value as readonly ContainerTypeResponse[] | undefined)
      ?.find(({ id }) => String(id) === typeId)?.tareWeight);
  }
  // FM-CT-2: at once, for the server may not be there to say it, and the tare of the container before must not be booked
  watch(() => rows.items.map(({ containerTypeId }, index) => ({ key: rows.key(index), containerTypeId })), (parts, before) => {
    parts.forEach(({ key, containerTypeId }, index) => {
      if (before.some((part) => part.key === key && part.containerTypeId !== containerTypeId)) {
        booking.propose(fieldOfLine(partAt(index), 'tareWeight'), tareOf(containerTypeId));
      }
    });
  });
  // a product with one entry leaves nothing to choose
  watch(entries.value, (read) => {
    const [only] = read ?? [];
    if (read?.length === 1 && only !== undefined && form.values.stockEntryId === '') {
      booking.propose('stockEntryId', String(only.id));
    }
  });

  async function focusAmount(index: number): Promise<void> {
    await nextTick();
    document.getElementById(form.idOf(`${partAt(index)}.amount`))?.focus();
  }

  const options = computed<readonly EntryOption[]>(() => (known.value ?? []).map((one) => ({ entry: one })));

  return {
    ...subject, hasMoved: seenEntry.hasMoved, units, effect, proposals, options, locations, containerTypes, freezer, rows,
    isComplete: computed(() => options.value.length > 0 || form.values.stockEntryId !== ''),
    /** What the preview says of the rest, as long as it is about this input. */
    rest: computed(() => (effect.outdated.value ? undefined : effect.value.value?.line?.rest)),
    /** What it says of a part. */
    partShown: (index: number): DivisionPreviewPartResponse | undefined => (effect.outdated.value || effect.value.value === undefined ? undefined
      : partOf(effect.value.value, rows.key(index))),
    async addPart(): Promise<void> {
      rows.add({ ...NO_PART, unit: rows.items.at(-1)?.unit ?? '', ...(entry.value === undefined ? {} : contentOfEntry(entry.value)) });
      await focusAmount(rows.items.length - 1);
    },
    async removePart(index: number): Promise<void> {
      rows.remove(index);
      await focusAmount(Math.min(index, rows.items.length - 1));
    },
  };
}

export type Split = ReturnType<typeof useSplit>;
