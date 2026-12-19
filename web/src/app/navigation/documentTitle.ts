import { watchEffect } from 'vue';
import { useRoute, type RouteLocationNormalized } from 'vue-router';
import { useSessionStore } from '@/app/stores/session';
import { useStartupStore } from '@/app/stores/startup';
import { textKey, useText, type TextKey } from '@/shared/i18n';
import { breadcrumbKeys, routePermitted } from './access';

/** H5: the title of the page shown: the same key as the end of the breadcrumb, or the state the page is in. */
export function pageTitleKey(route: RouteLocationNormalized, permitted: boolean, startupFailed: boolean):
  TextKey | undefined {
  if (startupFailed) {
    return textKey('web.login.system.unreachable');
  }
  if (!permitted) {
    return textKey('web.noAccess.title');
  }
  return breadcrumbKeys(route).at(-1);
}

/** H5: keeps the document title at `<page> – GrocMan`, in the current language. */
export function useDocumentTitle(): void {
  const { t } = useText();
  const route = useRoute();
  const session = useSessionStore();
  const startup = useStartupStore();
  watchEffect(() => {
    const permitted = routePermitted(route, (permissions) => session.holdsAny(permissions));
    const key = pageTitleKey(route, permitted, startup.failed);
    const application = t('common.app.name');
    document.title = key === undefined ? application : t('web.login.system.documentTitle', [t(key), application]);
  });
}
