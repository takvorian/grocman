import type { WithdrawalPreviewLineResponse, WithdrawalResponse } from '@/api';
import type { EntryOption } from '@/shared/booking/form';

/** The lines the server answered to `preview=true`. */
export const previewLines = ({ preview }: WithdrawalResponse): readonly WithdrawalPreviewLineResponse[] => preview?.lines ?? [];

/** What a preview says about each entry: how much of it is taken and what stays; by the id of the entry. */
export function takenByEntry(lines: readonly WithdrawalPreviewLineResponse[] | undefined): ReadonlyMap<number, EntryOption> {
  return new Map((lines ?? []).flatMap(({ entries }) => entries).filter(({ taken }) => taken !== undefined)
    .map((of) => [of.entry.id, of]));
}

/** The options with what the preview takes from them; the order stays. */
export function withTaken(options: readonly EntryOption[], taken: ReadonlyMap<number, EntryOption>): readonly EntryOption[] {
  return options.map((option) => taken.get(option.entry.id) ?? option);
}
