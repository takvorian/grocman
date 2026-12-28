import { useRouter } from 'vue-router';
import { useSessionStore } from '@/app/stores/session';
import { routePermitted } from './access';

/**
 * Q-SEC-7: whether a page may lead to the route of this name: its feature is there and the user may open it. A route with
 * parameters is judged with any value for them (`params`). Reactive to the permissions of the user.
 */
export function useReachable(): (name: string, params?: Readonly<Record<string, number>>) => boolean {
  const router = useRouter();
  const session = useSessionStore();
  return (name, params = {}) => router.hasRoute(name)
    && routePermitted({ ...router.resolve({ name, params }), name }, (permissions) => session.holdsAny(permissions));
}
