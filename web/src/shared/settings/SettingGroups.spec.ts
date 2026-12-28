import { screen, within } from '@testing-library/vue';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';
import { defineComponent, h, onMounted } from 'vue';
import type { SettingResponse } from '@/api';
import { defineFeature } from '@/app/features/feature';
import { textKey } from '@/shared/i18n';
import { renderApp, settle } from '@/test/app';
import { onPage, pageBecomes } from '@/test/events';
import { problemResponse, withPermissions } from '@/test/fakeServer';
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
    return () => [h('h1', '–'),
      h(SettingEntriesForm, { settings, legend: '3', groups }, { 'after-texts': () => h('output', '+') })];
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

  /** Rows that allow different values of their enum: the first fewer than the second. */
  const DIFFERENT = SETTINGS.map((setting) => (setting.key === 'test.first'
    ? { ...setting, allowedValues: ['LIGHT', 'DARK'], value: ['LIGHT', 'SYSTEM'], stored: true, version: 1 } : setting));

  it('FM-N-2: the table has a column for every value a row allows, a box only where it is allowed, and drops no value',
    async () => {
      let own: ReturnType<typeof installOwnSettingsServer> | undefined;
      await renderApp('/groups', { user: withPermissions(), features: [feature],
        before: (fake) => {
          own = installOwnSettingsServer(fake, DIFFERENT);
        } });
      const group = within(await onPage(() => screen.queryByRole('group', { name: '1' })));
      const user = userEvent.setup();
      expect(group.getAllByRole('columnheader').map((head) => head.textContent.trim())).toEqual(['#', 'Light', 'Dark', 'Follow the system']);
      const [, first, second] = group.getAllByRole('row').map((row) => within(row));
      expect(first?.getAllByRole('cell').map((cell) => within(cell).queryAllByRole('checkbox').length)).toEqual([1, 1, 0]);
      expect(second?.getAllByRole('checkbox')).toHaveLength(3);
      await user.click(first?.getAllByRole('checkbox')[1] as HTMLElement);
      await user.click(second?.getAllByRole('checkbox')[2] as HTMLElement);
      await user.click(screen.getByRole('button', { name: 'Save' }));
      await settle();
      expect(await own?.putBodies()).toEqual([{ settings: [
        { key: 'test.first', value: ['LIGHT', 'DARK', 'SYSTEM'], version: 1 }, { key: 'test.second', value: ['SYSTEM'] }] }]);
    });

  it('W00.7, Q-UX-1: while the settings are not there nothing of the form is shown; "try again" keeps the focus until they are',
    async () => {
      let fails = true;
      const { notices } = await renderApp('/groups', { user: withPermissions(), features: [feature], before: (fake) => {
        installOwnSettingsServer(fake, SETTINGS);
        const answer = fake.handlerFor('GET', '/api/v1/me/settings');
        fake.on('GET', '/api/v1/me/settings', (request) => (fails ? problemResponse(500, 'INTERNAL', 'Broken.')
          : answer(request)));
      } });
      expect(await screen.findByText('The settings could not be loaded.')).toBeInTheDocument();
      const main = within(screen.getByRole('main'));
      expect(main.queryByRole('group')).toBeNull();
      expect(main.queryByText('+')).toBeNull();
      expect(main.getAllByRole('button')).toHaveLength(1);
      expect(main.queryByText('Loading the settings')).toBeNull();
      expect(notices.notices).toEqual([]);
      const user = userEvent.setup();
      await user.click(main.getByRole('button', { name: 'Try again' }));
      await settle();
      expect(main.getByRole('button', { name: 'Try again' })).toHaveFocus();
      fails = false;
      await user.click(main.getByRole('button', { name: 'Try again' }));
      await pageBecomes(() => expect(within(screen.getByRole('group', { name: '1' })).getAllByRole('checkbox')[0]).toHaveFocus());
      expect(main.getByText('+')).toBeInTheDocument();
    });

  it('Q-UX-1: settings that are only shown have no field: after "try again" the focus is on the heading', async () => {
    let fails = true;
    await renderApp('/groups', { user: withPermissions(), features: [feature], before: (fake) => {
      installOwnSettingsServer(fake, SETTINGS.map((setting) => ({ ...setting, changeable: false })));
      const answer = fake.handlerFor('GET', '/api/v1/me/settings');
      fake.on('GET', '/api/v1/me/settings', (request) => (fails ? problemResponse(500, 'INTERNAL', 'Broken.')
        : answer(request)));
    } });
    const retry = await screen.findByRole('button', { name: 'Try again' });
    fails = false;
    await userEvent.setup().click(retry);
    await pageBecomes(() => expect(screen.getByRole('heading', { level: 1 })).toHaveFocus());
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
