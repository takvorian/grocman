import { screen, within } from '@testing-library/vue';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';
import { defineComponent, h, onMounted } from 'vue';
import type { SettingResponse } from '@/api';
import { defineFeature } from '@/app/features/feature';
import { textKey } from '@/shared/i18n';
import { renderApp, settle } from '@/test/app';
import { onPage } from '@/test/events';
import { withPermissions } from '@/test/fakeServer';
import { installOwnSettingsServer } from '@/test/settings/settingsServer';
import { recordOptions } from './recordOptions';
import SettingEntriesForm from './SettingEntriesForm.vue';
import { toApiValue, toEditor, type EditedSetting } from './settingValues';
import { OWN_SETTINGS, useSettingEntries } from './useSettingEntries';

/** Groups, tables and other sources of the settings form (FM-SET), on a test-only page. */
const COMMON = { secret: false, stored: false, changeable: true } as const;
const SCHEMES = { ...COMMON, type: 'ENUM_SET', enumName: 'ColorScheme', allowedValues: ['LIGHT', 'DARK', 'SYSTEM'] } as const;
const SETTINGS = [
  { ...SCHEMES, key: 'test.first', defaultValue: ['LIGHT'] },
  { ...SCHEMES, key: 'test.second', defaultValue: [] },
  { ...COMMON, key: 'test.name', type: 'TEXT', defaultValue: 'x' },
  { ...COMMON, key: 'test.forgotten', type: 'TEXT', defaultValue: 'y' },
].map((setting) => ({ ...setting })) as unknown as SettingResponse[];

const Page = defineComponent({
  setup() {
    const texts = Object.fromEntries(SETTINGS.map(({ key }) => [key,
      { label: textKey('web.settings.save'), help: textKey('web.settings.empty') }]));
    const settings = useSettingEntries({ source: OWN_SETTINGS, include: ({ key }) => key.startsWith('test.'), texts,
      applied: () => undefined });
    onMounted(() => settings.load());
    const groups = [{ id: 'sets', legend: '1', keys: ['test.first', 'test.second'], table: '#' },
      { id: 'texts', legend: '2', keys: ['test.name'] }];
    return () => [h('h1', '–'), settings.loading.value ? null
      : h(SettingEntriesForm, { settings, legend: '3', groups }, { 'after-texts': () => h('output', '+') })];
  },
});
const feature = defineFeature({ name: 'testGroups', routes: [{ path: 'groups', name: 'testGroups', component: Page }] });

describe('groups of settings (FM-SET, W23.2)', () => {
  it('FM-SET: groups with headings, tables and slots; a setting in no group is shown after them; own settings', async () => {
    let own: ReturnType<typeof installOwnSettingsServer> | undefined;
    const { server } = await renderApp('/groups', { user: withPermissions(), features: [feature],
      before: (fake) => {
        own = installOwnSettingsServer(fake, SETTINGS);
      } });
    await onPage(() => screen.queryByRole('group', { name: '1' }));
    const user = userEvent.setup();
    expect(within(screen.getByRole('group', { name: '1' })).getAllByRole('row')).toHaveLength(3);
    expect(within(screen.getByRole('group', { name: '2' })).getByRole('textbox')).toHaveValue('x');
    expect(within(screen.getByRole('group', { name: '2' })).getByText('+')).toBeInTheDocument();
    expect(within(screen.getByRole('group', { name: '3' })).getByRole('textbox')).toHaveValue('y');
    await user.click(within(screen.getByRole('group', { name: '1' })).getAllByRole('checkbox')[5] as HTMLElement);
    await user.click(screen.getByRole('button', { name: 'Save' }));
    await settle();
    expect(await own?.putBodies()).toEqual([{ settings: [{ key: 'test.second', value: ['SYSTEM'] }] }]);
    expect(server.requestsTo('PUT', '/api/v1/settings')).toHaveLength(0);
  });

  it('FM-N-2: a list of ids is edited as a set in one order, a set of what is not wanted as its rest', () => {
    const ids = { setting: { type: 'TEXT' }, editing: 'ids' } as const;
    expect(toEditor(ids, '17,3')).toEqual(['3', '17']);
    expect(toEditor(ids, '')).toEqual([]);
    expect(toApiValue(ids, ['3', '17'])).toBe('3,17');
    expect(toApiValue(ids, [])).toBe('');
    const inverted: EditedSetting = { setting: { type: 'ENUM_SET', allowedValues: ['A', 'B', 'C'] }, editing: 'inverted' };
    expect(toEditor(inverted, ['B'])).toEqual(['A', 'C']);
    expect(toEditor(inverted, undefined)).toEqual(['A', 'B', 'C']);
    expect(toApiValue(inverted, ['A'])).toEqual(['B', 'C']);
  });

  it('D36 (a): the choices of a record: none, active ones, and what is set whatever became of it', () => {
    const records = [{ id: 1, name: 'One', active: true }, { id: 2, name: 'Two', active: false },
      { id: 3, name: 'Three', active: false }];
    expect(recordOptions(records, ['0', '3', '9'], { none: 'None', inactive: (name) => `${name}?`, missing: (id) => `#${id}` })
      .map(({ value, label }) => `${value} ${label}`)).toEqual(['0 None', '1 One', '3 Three?', '9 #9']);
  });
});
