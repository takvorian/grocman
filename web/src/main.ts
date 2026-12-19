import { createApp } from 'vue';
import { createPinia } from 'pinia';
import { configureApi } from '@/api';
import { installErrorReporting } from '@/app/errors/errorReporting';
import { createAppRouter } from '@/app/router';
import { createSessionEvents } from '@/app/sessionEvents';
import { useLanguageStore } from '@/app/stores/language';
import { useNoticeStore } from '@/app/stores/notices';
import { useSessionStore } from '@/app/stores/session';
import { useStartupStore } from '@/app/stores/startup';
import { useColorScheme } from '@/shared/composables/useColorScheme';
import { appI18n } from '@/shared/i18n';
import { installUiKit } from '@/shared/ui';
import App from './App.vue';

const app = createApp(App);
const pinia = createPinia();
app.use(pinia);
app.use(appI18n);
installUiKit(app);
installErrorReporting(app, useNoticeStore(pinia));

const session = useSessionStore(pinia);
const language = useLanguageStore(pinia);
const router = createAppRouter({ session, startup: useStartupStore(pinia) });
configureApi({ language: () => language.current, events: createSessionEvents(session, router) });
useColorScheme();

app.use(router);
app.mount('#app');
