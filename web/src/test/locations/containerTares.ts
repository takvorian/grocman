import type { ContainerTareUseResponse, ContainerTypeUpdateRequest, Permission, StockEntryResponse } from '@/api';
import { jsonResponse, type FakeServer } from '@/test/fakeServer';
import { problem } from '@/test/masterData/masterDataServer';
import { CONTAINER_TYPES_PATH, type LocationsState } from './locationsServer';

/**
 * Test support only: the tare of a container type and the stock entries that have it (backend `ContainerTypeService`,
 * `ContainerTares`), beside `installLocationsServer`: `GET /container-types/{id}/tare-use` and `PUT /container-types/{id}` with
 * `stockEntriesFollow`. The permission is checked before anything else, the entries change only when the type was changed.
 */
export const tareUsePath = (id: number): string => `${CONTAINER_TYPES_PATH}/${id}/tare-use`;

export interface ContainerTares {
  /** The open entries; read each time. */
  entries: () => readonly StockEntryResponse[];
  /** What the signed-in user may do. */
  permissions: readonly Permission[];
}

export function installContainerTares(server: FakeServer, state: LocationsState, { entries, permissions }: ContainerTares): void {
  const tareOf = (id: number): number | undefined => state.containerTypes.find((type) => type.id === id)?.tareWeight;
  const inType = (id: number): StockEntryResponse[] => entries().filter(({ containerType }) => containerType?.id === id);

  server.on('GET', new RegExp(`^${CONTAINER_TYPES_PATH}/(\\d+)/tare-use$`), (_request, match) => {
    const id = Number(match[1]);
    const tare = tareOf(id);
    if (tare === undefined) {
      return problem(404, 'NOT_FOUND');
    }
    const all = inType(id);
    const following = all.filter(({ tareWeight }) => tareWeight === tare).length;
    return jsonResponse({ following, ownTare: all.length - following } satisfies ContainerTareUseResponse);
  });

  for (const { id } of [...state.containerTypes]) {
    const path = `${CONTAINER_TYPES_PATH}/${id}`;
    const change = server.handlerFor('PUT', path);
    server.on('PUT', path, async (request) => {
      const { stockEntriesFollow, ...body } = await request.clone().json() as ContainerTypeUpdateRequest;
      if (stockEntriesFollow === true && !permissions.includes('STOCK_BOOK')) {
        return problem(403, 'FORBIDDEN');
      }
      const before = tareOf(id);
      const answer = await change(new Request(request.url, { method: 'PUT', body: JSON.stringify(body) }));
      const after = tareOf(id);
      if (answer.ok && stockEntriesFollow === true && before !== after) {
        for (const entry of inType(id).filter(({ tareWeight }) => tareWeight === before)) {
          Object.assign(entry, { tareWeight: after, version: entry.version + 1 });
        }
      }
      return answer;
    });
  }
}
