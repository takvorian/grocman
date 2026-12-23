import { computed, onMounted, readonly, ref, watch, type ComputedRef, type Ref } from 'vue';
import {
  onBeforeRouteUpdate, useRoute, useRouter, type LocationQuery, type RouteLocationNormalized, type RouteLocationRaw,
} from 'vue-router';
import { confirmLeave, navigateAfterSave, parseRecordId, type LeaveRequests } from '@/shared/form';
import type { RecordPanelHandle } from './recordPanel';

/** The record a list shows beside it, named by the address (`/units?unit=7`). */
export interface ChosenRecord<R> {
  /** The parameter as the address has it: `:key` and `id-param` of the panel; `undefined` when nothing is chosen. */
  readonly param: ComputedRef<string | undefined>;
  /** Its id, or `undefined` when nothing (valid) is chosen. */
  readonly id: ComputedRef<number | undefined>;
  /** The record was chosen on the page, not by the address the page was opened with: its panel takes the focus. */
  readonly chosenHere: Readonly<Ref<boolean>>;
  linkTo(id: number): RouteLocationRaw;
  /** The link of the record already shown changes nothing in the address, but leads to it all the same. */
  revealAgain(id: number): void;
  /** After creating: chooses the new record, unless the user went elsewhere while it was saved (M1-W0 (4)). */
  showCreated(id: number, save: LeaveRequests): Promise<void>;
  /** The record was deleted: if it is the chosen one, its panel goes without a question about its input. */
  dropDeleted(id: number): Promise<void>;
  /** Changes made beside the panel (order, active): the panel of the chosen record goes on with the new version. */
  takeOwnChanges(before: readonly R[], saved: readonly R[]): void;
}

export interface ChosenRecordOptions {
  /** The parameters of the lists before this one on the page: a record they name wins over one of this list. */
  yieldsTo?: readonly string[];
  /** The part of the page this list is (`#product-groups`): the links to its records name it, too (W00.2). */
  hash?: string;
}

/** A parameter of an address: an empty one counts as absent, one given several times as its first value. */
function valueIn(query: LocationQuery, parameter: string): string | undefined {
  const given = query[parameter];
  return (Array.isArray(given) ? given[0] : given) || undefined;
}

/** One question per navigation, however many lists of the page watch the address. */
const questions = new WeakMap<RouteLocationNormalized, Promise<boolean>>();

function askOnce(to: RouteLocationNormalized): Promise<boolean> {
  const asked = questions.get(to) ?? confirmLeave();
  questions.set(to, asked);
  return asked;
}

/**
 * W07.1, W08.1: the chosen record of a list in the query of its page. Switching records keeps the page, so the question
 * about unsaved changes (W00.7) is asked here. Several lists of one page each have a parameter of their own; a link
 * names only its own, so at most one record of the page is chosen, and at most one form is open beside the lists. An
 * address that names several all the same (typed, put together) shows the record of the first list only: each further
 * list names the parameters of those before it in `yieldsTo`, and its own is taken out of the address. A part of the
 * page the address names (its hash) stays: it says where the user is, not which record is shown.
 * `panel` is the panel on the page: `useTemplateRef<RecordPanelHandle<Unit>>('panel')` with `<UnitPanel ref="panel">`.
 */
export function useChosenRecord<R extends { id: number }>(routeName: string, parameter: string,
  panel: Readonly<Ref<RecordPanelHandle<R> | null>>, { yieldsTo = [], hash }: ChosenRecordOptions = {}):
  ChosenRecord<R> {
  const route = useRoute();
  const router = useRouter();
  function chosenIn(query: LocationQuery): string | undefined {
    return yieldsTo.some((other) => valueIn(query, other) !== undefined) ? undefined : valueIn(query, parameter);
  }
  const param = computed(() => chosenIn(route.query));
  const id = computed(() => parseRecordId(param.value));
  const chosenHere = ref(false);
  watch(param, () => {
    chosenHere.value = true;
  });
  onBeforeRouteUpdate((to, from) => (chosenIn(to.query) === chosenIn(from.query) ? true : askOnce(to)));

  /** The address says what is shown: the record once, and not one that yields to another list's, nor an empty name. */
  async function tidyAddress(): Promise<void> {
    if (parameter in route.query && route.query[parameter] !== param.value) {
      const others = Object.entries(route.query).filter(([name]) => name !== parameter);
      const own = param.value === undefined ? [] : [[parameter, param.value]];
      await router.replace({ name: routeName, query: Object.fromEntries([...others, ...own]), hash: route.hash });
    }
  }
  onMounted(tidyAddress);
  watch(() => route.query, tidyAddress);

  const linkTo = (recordId: number): RouteLocationRaw =>
    ({ name: routeName, query: { [parameter]: String(recordId) }, hash });
  return {
    param,
    id,
    chosenHere: readonly(chosenHere),
    linkTo,
    revealAgain(recordId) {
      if (recordId === id.value) {
        panel.value?.reveal();
      }
    },
    async showCreated(recordId, save) {
      await navigateAfterSave(save, router, linkTo(recordId));
    },
    async dropDeleted(recordId) {
      if (recordId === id.value) {
        panel.value?.discardInput();
        await router.replace({ name: routeName, hash });
      }
    },
    takeOwnChanges(before, saved) {
      const old = before.find((record) => record.id === id.value);
      const current = saved.find((record) => record.id === id.value);
      if (old !== undefined && current !== undefined) {
        panel.value?.takeOwnChange(old, current);
      }
    },
  };
}
