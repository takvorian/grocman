import pluginVue from 'eslint-plugin-vue';
import { vueTsConfigs, withVueTs } from '@vue/eslint-config-typescript';

/** Characters a template may show without a text key (separators and punctuation, no words). */
const ALLOWED_TEMPLATE_CHARACTERS = ['·', '›', '/', '–', '—', '-', '(', ')', ':', ',', '.', '|', '×', '+', '…'];

/** Q-I18N-8: properties that carry user-facing text must get it from t(), never from a literal. */
const TEXT_PROPERTIES = '/^(label|title|summary|detail|message|placeholder|ariaLabel|text|tooltip|header)$/';

const UI_KIT_ONLY = {
  patterns: [
    {
      group: ['openvue', 'openvue/*', '@openvue/*'],
      message: 'D10: use the UI kit in @/shared/ui; only it imports OpenVue.',
    },
    {
      group: ['@/api/generated', '@/api/generated/*', '**/api/generated/*'],
      message: 'Use the API wrapper in @/api; only it imports the generated client.',
    },
  ],
};

const FORMATTERS_ONLY_PROPERTIES = ['toLocaleString', 'toLocaleDateString', 'toLocaleTimeString'].map((property) => ({
  property,
  message: 'Q-I18N-6: format with the formatters of @/shared/format.',
}));

const NO_HTML_PROPERTIES = ['innerHTML', 'outerHTML', 'insertAdjacentHTML'].map((property) => ({
  property,
  message: 'D20: texts and server messages are plain text; never render them as HTML.',
}));

const NO_DYNAMIC_KEYS = [
  {
    selector: 'CallExpression[callee.name=/^\\$?t$/] > TemplateLiteral.arguments:first-child',
    message: 'Q-I18N-8: text keys are literals; build dynamic keys with enumKey() from @/shared/i18n.',
  },
  {
    selector: 'CallExpression[callee.property.name=/^\\$?t$/] > TemplateLiteral.arguments:first-child',
    message: 'Q-I18N-8: text keys are literals; build dynamic keys with enumKey() from @/shared/i18n.',
  },
  {
    selector: `Property[key.name=${TEXT_PROPERTIES}] > Literal[value=/[A-Za-zÀ-ž]/]`,
    message: 'Q-I18N-8: no user-facing text in code; use t() with a text key.',
  },
  {
    selector: `Property[key.name=${TEXT_PROPERTIES}] > TemplateLiteral`,
    message: 'Q-I18N-8: no user-facing text in code; use t() with a text key.',
  },
];

export default withVueTs(
  { ignores: ['dist/**', 'coverage/**', 'src/api/generated/**', 'node_modules/**'] },
  pluginVue.configs['flat/recommended'],
  vueTsConfigs.recommendedTypeChecked,
  {
    files: ['**/*.{ts,vue}'],
    rules: {
      'vue/no-bare-strings-in-template': ['error', { allowlist: ALLOWED_TEMPLATE_CHARACTERS }],
      'vue/no-v-html': 'error',
      'vue/no-v-text-v-html-on-component': 'error',
      'vue/block-lang': ['error', { script: { lang: 'ts' } }],
      'vue/component-api-style': ['error', ['script-setup']],
      'vue/multi-word-component-names': 'off',
      'vue/max-attributes-per-line': 'off',
      'vue/singleline-html-element-content-newline': 'off',
      'vue/html-self-closing': 'off',
      'vue/html-indent': 'off',
      'vue/html-closing-bracket-newline': 'off',
      'vue/multiline-html-element-content-newline': 'off',
      'no-restricted-imports': ['error', UI_KIT_ONLY],
      'no-restricted-properties': ['error', ...FORMATTERS_ONLY_PROPERTIES, ...NO_HTML_PROPERTIES],
      'no-restricted-globals': [
        'error',
        { name: 'Intl', message: 'Q-I18N-6: format with the formatters of @/shared/format.' },
        { name: 'fetch', message: 'Call the server through the API wrapper in @/api.' },
      ],
      'no-restricted-syntax': ['error', ...NO_DYNAMIC_KEYS],
      'vue/no-restricted-syntax': ['error', ...NO_DYNAMIC_KEYS],
      eqeqeq: ['error', 'always'],
      'no-console': 'error',
      '@typescript-eslint/consistent-type-imports': 'error',
    },
  },
  {
    files: ['src/shared/ui/**'],
    rules: { 'no-restricted-imports': 'off' },
  },
  {
    files: ['src/api/**'],
    rules: {
      'no-restricted-imports': 'off',
      'no-restricted-globals': ['error', { name: 'Intl', message: 'Q-I18N-6: use @/shared/format.' }],
    },
  },
  {
    files: ['src/shared/format/**'],
    rules: {
      'no-restricted-properties': ['error', ...NO_HTML_PROPERTIES],
      'no-restricted-globals': ['error', { name: 'fetch', message: 'Use the API wrapper in @/api.' }],
    },
  },
  {
    // Tests stand in for the server (its messages are data) and use the browser API directly.
    files: ['src/**/*.spec.ts', 'src/test/**'],
    rules: {
      'no-restricted-globals': 'off',
      'no-restricted-syntax': 'off',
      '@typescript-eslint/unbound-method': 'off',
    },
  },
  ...vueTsConfigs.disableTypeChecked.map((config) => ({ ...config, files: ['*.config.{js,ts}', 'scripts/**'] })),
  {
    files: ['scripts/**'],
    languageOptions: { globals: { console: 'readonly', process: 'readonly' } },
    rules: { 'no-console': 'off' },
  },
);
