import type { RouteRecordRaw } from 'vue-router';
import type { Feature } from '@/app/features/feature';
import { textKey } from '@/shared/i18n';
import { ShellRoute } from './names';

/** The route table (Q-QA-2: excluded from coverage): shell pages and the feature pages inside the shell. */
export function buildRoutes(features: readonly Feature[]): RouteRecordRaw[] {
  return [
    {
      path: '/login',
      name: ShellRoute.LOGIN,
      component: () => import('@/app/auth/LoginView.vue'),
      meta: { public: true, bare: true, titleKey: textKey('web.login.title') },
    },
    {
      path: '/password',
      name: ShellRoute.PASSWORD_CHANGE,
      component: () => import('@/app/auth/PasswordChangeView.vue'),
      meta: { bare: true, titleKey: textKey('web.password.title') },
    },
    {
      path: '/',
      component: () => import('@/app/shell/AppShell.vue'),
      children: [
        ...features.flatMap((feature) => feature.routes),
        {
          path: ':pathMatch(.*)*',
          name: ShellRoute.NOT_FOUND,
          component: () => import('@/app/views/NotFoundView.vue'),
          meta: { titleKey: textKey('web.notFound.title') },
        },
      ],
    },
  ];
}
