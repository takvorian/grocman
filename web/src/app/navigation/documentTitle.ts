import { watchEffect } from 'vue';
import { useRoute, type RouteLocationNormalized } from 'vue-router';
import { useSessionStore } from '@/app/stores/session';
import { useStartupStore } from '@/app/stores/startup';
import { recordTitle } from '@/shared/composables/pageState';
import { textKey, useText, type TextKey } from '@/shared/i18n';
import { routePermitted, shownBreadcrumbKeys } from './access';

/**
 * H5: the title of the page shown: the same key as the end of the breadcrumb (also when the page shows a state such as
 * "not found" in place of its content), or the state the application is in. The name of the record shown stands in its
 * place (`useRecordTitle`).
 */
export function pageTitleKey(route: RouteLocationNormalized, permitted: boolean, startupFailed: boolean):
  TextKey | undefined {
  if (startupFailed) {
    return textKey('web.login.system.unreachable');
  }
  if (!permitted) {
    return textKey('web.noAccess.title');
  }
  return shownBreadcrumbKeys(route).at(-1);
}

/** H5: keeps the document title at `<page> – GrocMan`, in the current language. */
export function useDocumentTitle(): void {
  const { t } = useText();
  const route = useRoute();
  const session = useSessionStore();
  const startup = useStartupStore();
  const record = recordTitle();
  watchEffect(() => {
    const permitted = routePermitted(route, (permissions) => session.holdsAny(permissions));
    const key = pageTitleKey(route, permitted, startup.failed);
    const application = t('common.app.name');
    // W00.1: the name of the record the page shows in place of the page's own title
    const name = permitted && !startup.failed ? record.value : undefined;
    document.title = key === undefined ? application : t('web.login.system.documentTitle', [name ?? t(key), application]);
  });
}
