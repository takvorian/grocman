import pluginVue from 'eslint-plugin-vue';
import { vueTsConfigs, withVueTs } from '@vue/eslint-config-typescript';
import grocman from './eslint/grocman-plugin.js';

/** Characters a template may show without a text key (separators and punctuation, no words). */
const ALLOWED_TEMPLATE_CHARACTERS = ['·', '›', '/', '–', '—', '-', '(', ')', ':', ',', '.', '|', '×', '+', '…'];

/** Q-I18N-8: properties that carry user-facing text must get it from t(), never from a literal. */
const TEXT_PROPERTIES = '/^(label|title|summary|detail|message|placeholder|ariaLabel|text|tooltip|header)$/';

const OPENVUE = {
  group: ['openvue', 'openvue/*', '@openvue/*'],
  message: 'D10: use the UI kit in @/shared/ui; only it uses OpenVue (components, types, icons).',
};
const GENERATED_API = {
  group: ['@/api/generated', '@/api/generated/*', '**/api/generated/*'],
  message: 'Use the API wrapper in @/api; only it imports the generated client.',
};
const VUE_I18N = {
  group: ['vue-i18n'],
  message: 'Q-I18N-8: use useText() from @/shared/i18n; only it uses vue-i18n.',
};

const restrictedImports = (...patterns) => ['error', { patterns }];

/** Props of OpenVue components that take tokens, not text: allowed as literals inside the UI kit only. */
const OPENVUE_TECHNICAL_PROPS = ['severity', 'size', 'option-value', 'option-label', 'option-group-label'];

const INTL_MESSAGE = 'Q-I18N-6: format with the formatters of @/shared/format.';
const NETWORK_MESSAGE = 'Call the server through the API wrapper in @/api.';
const HTML_MESSAGE = 'D20: texts and server messages are plain text; never render them as HTML.';

/** `Intl` and the network, as globals and through `globalThis`/`window` (`no-restricted-properties` per name). */
const INTL_NAMES = ['Intl'];
const NETWORK_NAMES = ['fetch', 'XMLHttpRequest', 'WebSocket', 'EventSource', 'sendBeacon'];

function restrictedGlobals({ intl = true, network = true } = {}) {
  return ['error',
    ...(intl ? INTL_NAMES.map((name) => ({ name, message: INTL_MESSAGE })) : []),
    ...(network ? NETWORK_NAMES.map((name) => ({ name, message: NETWORK_MESSAGE })) : []),
  ];
}

function restrictedProperties({ intl = true, network = true } = {}) {
  return ['error',
    ...['innerHTML', 'outerHTML', 'insertAdjacentHTML'].map((property) => ({ property, message: HTML_MESSAGE })),
    ...(intl ? [...INTL_NAMES, 'toLocaleString', 'toLocaleDateString', 'toLocaleTimeString']
      .map((property) => ({ property, message: INTL_MESSAGE })) : []),
    ...(network ? NETWORK_NAMES.map((property) => ({ property, message: NETWORK_MESSAGE })) : []),
  ];
}

const NO_TEXT_IN_CODE = [
  {
    selector: `Property[key.name=${TEXT_PROPERTIES}] > Literal[value=/\\p{L}/u]`,
    message: 'Q-I18N-8: no user-facing text in code; use t() with a text key.',
  },
  {
    selector: `Property[key.name=${TEXT_PROPERTIES}] > TemplateLiteral`,
    message: 'Q-I18N-8: no user-facing text in code; use t() with a text key.',
  },
  {
    // N8: text in render functions: h('p', 'text'), h('p', ['text']), createTextVNode('text'); the tag is not text.
    selector: `CallExpression[callee.name='h'] > Literal[value=/\\p{L}/u]:not(:first-child), `
      + `CallExpression[callee.name='h'] > TemplateLiteral, CallExpression[callee.name='h'] > ArrayExpression > Literal, `
      + `CallExpression[callee.name='createTextVNode'] > :matches(Literal, TemplateLiteral)`,
    message: 'Q-I18N-8: no literal text in render functions; use t() with a text key.',
  },
  {
    selector: 'AssignmentExpression > MemberExpression.left[property.name=/^(textContent|innerText|outerText)$/]',
    message: 'Q-I18N-8: text reaches the page through templates and t(), never by setting element text.',
  },
];

export default withVueTs(
  { ignores: ['dist/**', 'coverage/**', 'src/api/generated/**', 'node_modules/**'] },
  pluginVue.configs['flat/recommended'],
  vueTsConfigs.recommendedTypeChecked,
  {
    files: ['**/*.{ts,vue}'],
    plugins: { grocman },
    rules: {
      'grocman/no-template-text': 'error',
      'grocman/literal-text-key': 'error',
      'vue/no-bare-strings-in-template': ['error', { allowlist: ALLOWED_TEMPLATE_CHARACTERS }],
      'vue/no-v-html': 'error',
      'vue/no-v-text-v-html-on-component': 'error',
      'vue/no-v-text': 'error',
      'vue/block-lang': ['error', { script: { lang: 'ts' } }],
      'vue/component-api-style': ['error', ['script-setup']],
      'vue/multi-word-component-names': 'off',
      'vue/max-attributes-per-line': 'off',
      'vue/singleline-html-element-content-newline': 'off',
      'vue/html-self-closing': 'off',
      'vue/html-indent': 'off',
      'vue/html-closing-bracket-newline': 'off',
      'vue/multiline-html-element-content-newline': 'off',
      'vue/first-attribute-linebreak': 'off',
      'no-restricted-imports': restrictedImports(OPENVUE, GENERATED_API, VUE_I18N),
      'no-restricted-properties': restrictedProperties(),
      'no-restricted-globals': restrictedGlobals(),
      'no-restricted-syntax': ['error', ...NO_TEXT_IN_CODE],
      'vue/no-restricted-syntax': ['error', ...NO_TEXT_IN_CODE],
      eqeqeq: ['error', 'always'],
      'no-console': 'error',
      '@typescript-eslint/consistent-type-imports': 'error',
    },
  },
  {
    files: ['src/shared/ui/**'],
    rules: {
      'no-restricted-imports': restrictedImports(GENERATED_API, VUE_I18N),
      'grocman/no-template-text': ['error', { technicalAttributes: OPENVUE_TECHNICAL_PROPS }],
    },
  },
  {
    files: ['src/shared/i18n/**'],
    rules: { 'no-restricted-imports': restrictedImports(OPENVUE, GENERATED_API) },
  },
  {
    files: ['src/api/**'],
    rules: {
      'no-restricted-imports': restrictedImports(OPENVUE, VUE_I18N),
      'no-restricted-globals': restrictedGlobals({ network: false }),
      'no-restricted-properties': restrictedProperties({ network: false }),
    },
  },
  {
    files: ['src/shared/format/**'],
    rules: {
      'no-restricted-globals': restrictedGlobals({ intl: false }),
      'no-restricted-properties': restrictedProperties({ intl: false }),
    },
  },
  {
    // Tests stand in for the server (its messages are data) and use the browser API directly.
    files: ['src/**/*.spec.ts', 'src/test/**', 'eslint/**/*.spec.ts', 'tools/**/*.spec.ts'],
    rules: {
      'no-restricted-globals': 'off',
      'no-restricted-properties': 'off',
      'no-restricted-syntax': 'off',
      'no-restricted-imports': 'off',
      'vue/one-component-per-file': 'off',
      '@typescript-eslint/unbound-method': 'off',
    },
  },
  ...vueTsConfigs.disableTypeChecked.map((config) => ({
    ...config, files: ['*.config.{js,ts}', 'scripts/**', 'eslint/**', 'tools/**'],
  })),
  {
    files: ['scripts/**', 'eslint/**/*.js'],
    languageOptions: { globals: { console: 'readonly', process: 'readonly' } },
    rules: { 'no-console': 'off' },
  },
);
