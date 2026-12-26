import { loadTransition, type Transition } from '@/shared/transitions';

/** A state change as the panel shows it: the record of a panel has a name. */
export type NamedTransition = Transition & { name: string };

export function named(transition: Transition): NamedTransition {
  return { ...transition, name: `${transition.product.name}: ${transition.action.name}` };
}

export async function loadNamedTransition(id: number, signal?: AbortSignal): Promise<NamedTransition> {
  return named(await loadTransition(id, signal));
}
