// @vitest-environment node
import { resolve } from 'node:path';
import { ESLint } from 'eslint';
import tseslint from 'typescript-eslint';
import { describe, expect, it } from 'vitest';

/**
 * Q-I18N-8, D10, L1, L3: the lint rules of the web app with the real configuration (eslint.config.js), on snippets
 * placed at paths of the source. Type information is switched off (the snippets are not files of the project); the
 * rules checked here do not need it.
 */
const eslint = new ESLint({
  cwd: resolve(process.cwd()),
  overrideConfig: [{ ...tseslint.configs.disableTypeChecked, files: ['**/*.ts', '**/*.vue'] }],
});

const FEATURE_VUE = 'src/features/fixture/Fixture.vue';
const FEATURE_TS = 'src/features/fixture/fixture.ts';
const APP_VUE = 'src/app/fixture/Fixture.vue';

async function ruleIds(code: string, filePath: string): Promise<string[]> {
  const [result] = await eslint.lintText(code, { filePath });
  return (result?.messages ?? []).map((message) => message.ruleId ?? `fatal: ${message.message}`);
}

function component(template: string, script = ''): string {
  return `<script setup lang="ts">
import { useText } from '@/shared/i18n';
const { t } = useText();
const flag = true;
const key = 'web.login.submit';
const area = 'login';
${script}
</script>

<template>
  ${template}
</template>
`;
}

describe('ESLint rules of the web app (Q-I18N-8, L1)', () => {
  it.each([
    ['a static text attribute on a component', '<UiButton label="Save" />'],
    ['a static text attribute on an element', '<input placeholder="Name">'],
    ['a static aria-label', '<button aria-label="Close"></button>'],
    ['a static title', '<span title="Hint">{{ t(key) }}</span>'],
    ['a static alt', '<img alt="Logo" src="/logo.svg">'],
    ['a literal in a bound aria-label', `<button :aria-label="'Search field'"></button>`],
    ['a literal in a ternary of a bound attribute', `<span :title="flag ? 'Yes' : 'No'"></span>`],
    ['a literal in a ternary of a mustache', `<p>{{ flag ? 'Ja' : 'Nein' }}</p>`],
    ['a template literal in a mustache', '<p>{{ `literal ${area}` }}</p>'],
    ['a concatenation in a mustache', `<p>{{ 'Hello ' + area }}</p>`],
    ['a literal as further argument of t', `<p>{{ t('web.home.welcome', ['Alex']) }}</p>`],
    ['N8: a static value of a text input', '<input value="Search">'],
    ['N8: a static value of a button', '<input type="submit" value="Save">'],
    ['N8: a bound literal value of an input', `<input :value="'Search'">`],
    ['W00.7: a sentence as the path of bind', `<UiTextField v-bind="form.bind('Your name')" />`],
    ['W00.7: a sentence as the path of errorsOf', `<p>{{ form.errorsOf('Please check this') }}</p>`],
    ['W00.7: a text inside a path template', '<p :title="form.idOf(`Amount of ${area}`)"></p>'],
  ])('rejects text in templates: %s', async (_case, template) => {
    expect(await ruleIds(component(template), FEATURE_VUE)).toContain('grocman/no-template-text');
  });

  it.each([
    ['a computed key in a template', `<p>{{ t('web.' + 'login.submit') }}</p>`],
    ['a template-literal key in a template', '<p>{{ t(`web.${area}.submit`) }}</p>'],
    ['a conditional key in a template', `<p>{{ t(flag ? 'web.login.submit' : 'web.login.title') }}</p>`],
    ['$t in a template', `<p>{{ $t('web.login.submit') }}</p>`],
  ])('rejects keys that are not literals: %s', async (_case, template) => {
    expect(await ruleIds(component(template), FEATURE_VUE)).toContain('grocman/literal-text-key');
  });

  it.each([
    ['a computed key in a script', `const text = t('web.' + 'login.submit');`],
    ['a template-literal key in a script', 'const text = t(`web.${area}.submit`);'],
    ['textKey without a literal', `import { textKey } from '@/shared/i18n';\nconst stored = textKey(key);`],
  ])('rejects keys that are not literals: %s', async (_case, script) => {
    expect(await ruleIds(component('<p></p>', script), FEATURE_VUE)).toContain('grocman/literal-text-key');
  });

  it.each([
    ['setting textContent', `document.body.textContent = 'Hello';`, 'no-restricted-syntax'],
    ['setting innerText', `document.body.innerText = 'Hello';`, 'no-restricted-syntax'],
    ['a literal label property', `export const entry = { label: 'Save' };`, 'no-restricted-syntax'],
    ['Intl as global', 'export const f = new Intl.NumberFormat();', 'no-restricted-globals'],
    ['Intl through globalThis', 'export const f = new globalThis.Intl.NumberFormat();', 'no-restricted-properties'],
    ['Intl through window', 'export const f = new window.Intl.NumberFormat();', 'no-restricted-properties'],
    ['toLocaleString', 'export const s = (1).toLocaleString();', 'no-restricted-properties'],
    ['fetch as global', `export const r = fetch('/api/v1/me');`, 'no-restricted-globals'],
    ['fetch through window', `export const r = window.fetch('/api/v1/me');`, 'no-restricted-properties'],
    ['XMLHttpRequest', 'export const r = new XMLHttpRequest();', 'no-restricted-globals'],
    ['sendBeacon', `export const r = navigator.sendBeacon('/api/v1/me');`, 'no-restricted-properties'],
    ['innerHTML', `document.body.innerHTML = '<b>x</b>';`, 'no-restricted-properties'],
    ['N8: text as child of h()', `import { h } from 'vue';\nexport const v = h('p', 'Hello');`, 'no-restricted-syntax'],
    ['N8: text in the children of h()', `import { h } from 'vue';\nexport const v = h('p', {}, ['Hello']);`,
      'no-restricted-syntax'],
    ['N8: a template literal in h()', `import { h } from 'vue';\nexport const v = h('p', \`Hi\`);`,
      'no-restricted-syntax'],
    ['N8: createTextVNode with a literal',
      `import { createTextVNode } from 'vue';\nexport const v = createTextVNode('Hello');`, 'no-restricted-syntax'],
    ['vue-i18n directly', `export { useI18n } from 'vue-i18n';`, 'no-restricted-imports'],
    ['the generated client', `export * from '@/api/generated/sdk.gen';`, 'no-restricted-imports'],
  ])('rejects in scripts: %s', async (_case, code, rule) => {
    expect(await ruleIds(code, FEATURE_TS)).toContain(rule);
  });

  it.each([
    ['a component of OpenVue', `import Button from 'openvue/button';\nexport { Button };`],
    ['a type of OpenVue', `import type { MenuItem } from 'openvue/menuitem';\nexport type Item = MenuItem;`],
    ['the icon set', `import '@openvue/openicons/openicons.css';`],
  ])('L3: only the UI kit uses OpenVue, also in src/app: %s', async (_case, code) => {
    expect(await ruleIds(code, 'src/app/fixture/fixture.ts')).toContain('no-restricted-imports');
    expect(await ruleIds(code, FEATURE_TS)).toContain('no-restricted-imports');
    expect(await ruleIds(code, 'src/shared/ui/fixture.ts')).not.toContain('no-restricted-imports');
  });

  it('allows the legitimate forms', async () => {
    const template = `
  <section :class="{ active: flag }" class="fixture" data-test="x" role="region" :aria-labelledby="'title-' + area">
    <h1 id="title-x" :title="t('web.login.title')">{{ t('web.login.submit') }}</h1>
    <p>{{ t(key) }} {{ t('web.home.welcome', [area]) }} – {{ flag ? t('web.login.submit') : t('web.login.title') }}</p>
    <input type="password" autocomplete="current-password" spellcheck="false" :aria-label="t('web.login.password')">
    <RouterLink :to="{ name: 'home' }" exact-active-class="active">{{ t('web.nav.home') }}</RouterLink>
    <span v-if="area === 'login'" :aria-current="flag ? 'page' : undefined" :style="\`width: \${area}\`"></span>
    <UiButton variant="quiet" icon="close" tone="error" :label="text" @click="emit('close')" />
    <UiLiveRegion :announcer="announcer" politeness="assertive" />
    <UiDialog size="small" :open="flag" :title="text" /><input inputmode="decimal">
    <UiTextField v-bind="form.bind('name')" :id="form.idOf('note')" :errors="form.errorsOf(\`lines[\${area}].amount\`)" />
    <UiTextField v-bind="form.bind('lines[2].amount')" :errors="form.errorsOf('address.street_2')" />
    <p v-for="(row, index) in form.rows('lines').items" :key="form.rows('lines').key(index)">{{ row }}</p>
    <table><tr><th scope="col"></th><component :is="flag ? 'th' : 'td'" :scope="flag ? 'row' : undefined" /></tr></table>
    <input type="radio" value="dark"><input type="checkbox" :value="'light'"><input type="hidden" value="token">
    <option value="system">{{ t('web.colorScheme.system') }}</option>
  </section>`;
    const script = `import { textKey } from '@/shared/i18n';
const emit = defineEmits<{ close: [] }>();
const stored = textKey('web.nav.home');
const text = t(stored);`;
    expect(await ruleIds(component(template, script), APP_VUE)).toEqual([]);
  });

  it('N8: the tag of h() and render functions without text are allowed', async () => {
    expect(await ruleIds(`import { h } from 'vue';\nexport const v = h('p', { class: 'x' }, [h('span')]);`,
      FEATURE_TS)).toEqual([]);
  });

  it('allows Intl in the formatters and fetch in the API wrapper only', async () => {
    expect(await ruleIds('export const f = new Intl.NumberFormat();', 'src/shared/format/fixture.ts')).toEqual([]);
    expect(await ruleIds(`export const r = globalThis.fetch('/x');`, 'src/api/fixture.ts')).toEqual([]);
    expect(await ruleIds('export const f = new Intl.NumberFormat();', 'src/api/fixture.ts'))
      .toContain('no-restricted-globals');
  });
});
