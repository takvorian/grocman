import { definePreset } from '@openvue/themes';
import badge from '@openvue/themes/aura/badge';
import base from '@openvue/themes/aura/base';
import button from '@openvue/themes/aura/button';
import checkbox from '@openvue/themes/aura/checkbox';
import iconfield from '@openvue/themes/aura/iconfield';
import inputtext from '@openvue/themes/aura/inputtext';
import menu from '@openvue/themes/aura/menu';
import message from '@openvue/themes/aura/message';
import ripple from '@openvue/themes/aura/ripple';
import select from '@openvue/themes/aura/select';
import textarea from '@openvue/themes/aura/textarea';
import virtualscroller from '@openvue/themes/aura/virtualscroller';

/**
 * Aura with the tokens of only the OpenVue components the UI kit uses (and the components they use). The whole Aura
 * preset carries the tokens of some eighty components (about 90 kB) and is loaded at start; a component wrapped
 * later adds its tokens to COMPONENT_TOKENS (theme.spec.ts fails until it does).
 */
export const COMPONENT_TOKENS = {
  badge, button, checkbox, iconfield, inputtext, menu, message, ripple, select, textarea, virtualscroller,
};
const AURA_FOR_USED_COMPONENTS: Record<string, unknown> = { ...base, components: COMPONENT_TOKENS };

/**
 * The design tokens of the UI kit (D10): Aura with the GrocMan purple of the logo as primary colour and neutral
 * surfaces. The application's own tokens (layout, navigation) are in tokens.css; both switch to dark with the class
 * of useColorScheme.
 */
export const GrocmanPreset = definePreset(AURA_FOR_USED_COMPONENTS, {
  semantic: {
    // H4: a clearly visible focus ring on every control, inputs included (Aura has none on inputs).
    focusRing: { width: '2px', style: 'solid', color: '{primary.color}', offset: '2px', shadow: 'none' },
    formField: {
      focusRing: { width: '2px', style: 'solid', color: '{primary.color}', offset: '1px', shadow: 'none' },
    },
    primary: {
      50: '#f8f3fa',
      100: '#efe2f3',
      200: '#dfc5e7',
      300: '#c79dd5',
      400: '#a96fbc',
      500: '#8f4fa3',
      600: '#7a3e8e',
      700: '#653275',
      800: '#542b61',
      900: '#472752',
      950: '#2b1233',
    },
    colorScheme: {
      light: {
        surface: {
          0: '#ffffff', 50: '#f8f8fa', 100: '#f1f1f4', 200: '#e4e4ea', 300: '#cfcfd8', 400: '#a1a1ae',
          500: '#71717f', 600: '#545462', 700: '#3f3f4a', 800: '#2a2a33', 900: '#1d1d24', 950: '#121217',
        },
      },
      dark: {
        primary: {
          color: '{primary.300}',
          contrastColor: '{primary.950}',
          hoverColor: '{primary.200}',
          activeColor: '{primary.100}',
        },
        surface: {
          0: '#ffffff', 50: '#f4f3f6', 100: '#e2e0e7', 200: '#c6c3cf', 300: '#a29eae', 400: '#7d7889',
          500: '#5d5868', 600: '#46424f', 700: '#35313d', 800: '#26232d', 900: '#1c1a22', 950: '#141218',
        },
      },
    },
  },
});
