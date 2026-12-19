import type { App } from 'vue';
import OpenVue from 'openvue/config';
import '@openvue/openicons/openicons.css';
import './tokens.css';
import { DARK_SCHEME_CLASS } from '@/shared/composables/useColorScheme';
import { GrocmanPreset } from './theme';

/** Installs the UI kit (D10) with the GrocMan theme; dark when the root element has the colour-scheme class. */
export function installUiKit(app: App): void {
  app.use(OpenVue, {
    ripple: false,
    theme: {
      preset: GrocmanPreset,
      options: { darkModeSelector: `.${DARK_SCHEME_CLASS}`, cssLayer: false },
    },
  });
}
