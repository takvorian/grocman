import type { MissingPart } from './followUps';

/**
 * W05.5, W05.6: what products still lack when the session ends between creating them and taking the rest over, or when the
 * dialog that names it closes: kept in memory for the user who created them, until the page below the dialog, or the
 * creation of a product opened again in this tab, takes it. Nobody else gets anything of it.
 */
const keptOf = new Map<number, readonly MissingPart[]>();

export function keepParts(userId: number, parts: readonly MissingPart[]): void {
  if (parts.length > 0) {
    keptOf.set(userId, [...keptOf.get(userId) ?? [], ...parts]);
  }
}

/** What is kept for the user, once. */
export function takeKeptParts(userId: number): readonly MissingPart[] {
  const parts = keptOf.get(userId) ?? [];
  keptOf.delete(userId);
  return parts;
}
