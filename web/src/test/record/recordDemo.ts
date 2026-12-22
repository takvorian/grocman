import { ApiError } from '@/api';
import { defineFeature } from '@/app/features/feature';
import { textKey } from '@/shared/i18n';

/** Test support only: a page of the building blocks of `@/shared/record` (route `/records`), with its records here. */
export interface Thing {
  id: number;
  name: string;
  version: number;
  active: boolean;
  uses: number;
}

export interface ThingForm {
  name: string;
}

/** The records "on the server"; tests change them and replace the functions. */
export const things = {
  records: [] as Thing[],
  reads: 0,
  load: (id: number): Promise<Thing> => {
    things.reads += 1;
    const found = things.records.find((thing) => thing.id === id);
    return found === undefined ? Promise.reject(new ApiError(404, 'NOT_FOUND', 'gone')) : Promise.resolve({ ...found });
  },
  loadAll: (): Promise<Thing[]> => Promise.resolve(things.records.map((thing) => ({ ...thing }))),
  save: (id: number, { name }: ThingForm, version: number | undefined): Promise<Thing> => {
    const found = things.records.find((thing) => thing.id === id) as Thing;
    if (found.version !== version) {
      return Promise.reject(new ApiError(409, 'CONCURRENT_MODIFICATION', 'stale'));
    }
    Object.assign(found, { name, version: found.version + 1 });
    return Promise.resolve({ ...found });
  },
  create: ({ name }: ThingForm): Promise<Thing> => {
    const created = { id: 9, name, version: 0, active: true, uses: 0 };
    things.records.push(created);
    return Promise.resolve({ ...created });
  },
  reorder: (order: readonly Thing[]): Promise<Thing[]> => {
    things.records = order.map((thing) => ({ ...thing, version: thing.version + 1 }));
    return things.loadAll();
  },
};
const ORIGINAL = { ...things };

export function resetThings(): void {
  Object.assign(things, ORIGINAL, { reads: 0, records: ['One', 'Two', 'Three'].map((name, index) =>
    ({ id: index + 1, name, version: 0, active: true, uses: index })) });
}

export const recordDemoFeature = defineFeature({
  name: 'recordDemo',
  routes: [{ path: 'records', name: 'recordDemo', component: () => import('./RecordDemoView.vue'),
    meta: { titleKey: textKey('web.demo.title') } }],
});
