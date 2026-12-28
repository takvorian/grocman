import { readFileSync } from 'node:fs';
import { resolve } from 'node:path';
import { render, within } from '@testing-library/vue';
import userEvent from '@testing-library/user-event';
import { describe, expect, it, vi } from 'vitest';
import { defineComponent, h, type Component } from 'vue';
import ButtonStyle from 'openvue/button/style';
import { appeared } from '@/test/events';
import AppLogo from './AppLogo.vue';
import FieldErrors from './FieldErrors.vue';
import { installUiKit } from './install';
import UiBadge from './UiBadge.vue';
import UiButton from './UiButton.vue';
import UiChartMarker from './UiChartMarker.vue';
import UiCheckbox from './UiCheckbox.vue';
import UiDialog from './UiDialog.vue';
import UiDrawer from './UiDrawer.vue';
import UiFileField from './UiFileField.vue';
import UiIcon from './UiIcon.vue';
import UiMenuButton from './UiMenuButton.vue';
import UiMessage from './UiMessage.vue';
import UiPageHeader from './UiPageHeader.vue';
import UiProgress from './UiProgress.vue';
import UiSegmented from './UiSegmented.vue';
import UiSelect from './UiSelect.vue';
import UiSelectField from './UiSelectField.vue';
import UiTabs from './UiTabs.vue';
import UiTextArea from './UiTextArea.vue';
import UiTextField from './UiTextField.vue';
import UiTimeChart from './UiTimeChart.vue';

const KIT = { plugins: [{ install: installUiKit }] };
const OPTIONS = [{ value: 'a', label: 'A', short: 'A', lang: 'en' }];

/** Every wrapper of the UI kit with the props it needs (D10). */
const WRAPPERS: [string, Component, Record<string, unknown>][] = [
  ['AppLogo', AppLogo, {}],
  ['FieldErrors', FieldErrors, { id: 'f', errors: [{ code: 'X', message: 'm' }] }],
  ['UiBadge', UiBadge, {}],
  ['UiButton', UiButton, { label: 'b' }],
  ['UiChartMarker', UiChartMarker, {}],
  ['UiCheckbox', UiCheckbox, { id: 'c', label: 'c', modelValue: false }],
  ['UiDialog', UiDialog, { open: true, title: 't', closeLabel: 'c' }],
  ['UiDrawer', UiDrawer, { id: 'd', open: true, label: 'd', closeWhen: '(min-width: 1px)', fallbackFocusId: 'x' }],
  ['UiFileField', UiFileField, { id: 'f', label: 'f', modelValue: null }],
  ['UiIcon', UiIcon, { name: 'home' }],
  ['UiMenuButton', UiMenuButton, { id: 'm', label: 'm', entries: [] }],
  ['UiMessage', UiMessage, {}],
  ['UiPageHeader', UiPageHeader, { title: 't' }],
  ['UiProgress', UiProgress, { value: 12, label: 'p', text: '12 %' }],
  ['UiSegmented', UiSegmented, { modelValue: 'a', options: OPTIONS, label: 's' }],
  ['UiSelect', UiSelect, { modelValue: 'a', options: OPTIONS, label: 's' }],
  ['UiSelectField', UiSelectField, { id: 's', modelValue: 'a', options: OPTIONS, label: 's', placeholder: 'p' }],
  ['UiTabs', UiTabs, { modelValue: 'a', tabs: OPTIONS, label: 't' }],
  ['UiTextArea', UiTextArea, { id: 'a', label: 'a', modelValue: '' }],
  ['UiTextField', UiTextField, { id: 't', label: 't', modelValue: '' }],
  ['UiTimeChart', UiTimeChart, { label: 'c', description: 'd', legendLabel: 'l', series: [], period: {}, valueDecimals: 4,
    formatValue: String, formatDate: String }],
];

describe('wrappers of the UI kit (D10, N9)', () => {
  it.each(WRAPPERS)('N9: %s passes on only class, id, aria-* and data-*', async (_name, component, props) => {
    const { unmount } = render(component, {
      props: { ...props, class: 'passed-class', 'data-passed': 'yes', 'aria-description': 'passed',
        severity: 'danger', title: 'stray', unstyled: true },
      global: { plugins: [{ install: installUiKit }] },
    });
    // UiSelect and the menu load their library component lazily.
    const passed = await appeared('body [data-passed="yes"]');
    expect(passed).toHaveClass('passed-class');
    expect(passed).toHaveAttribute('aria-description', 'passed');
    expect(document.body.querySelector('[title="stray"], [severity], [unstyled]')).toBeNull();
    unmount();
  });

  it('Q-UX-1, W00.7: a busy button keeps the focus, takes no press and submits nothing, not even by Enter in a field', async () => {
    const [presses, submits] = [vi.fn(), vi.fn((event: Event) => event.preventDefault())];
    const Page = defineComponent({ props: { busy: Boolean }, setup: (props) => () => h('form', { onSubmit: submits }, [
      h('input', { 'aria-label': 'f' }), h(UiButton, { label: 'b', type: 'submit', busy: props.busy, disabled: props.busy, onClick: presses })]) });
    const page = render(Page, { props: { busy: false }, global: KIT });
    const button = page.getByRole('button', { name: 'b' });
    await userEvent.click(button);
    expect([presses.mock.calls.length, submits.mock.calls.length]).toEqual([1, 1]);
    await page.rerender({ busy: true });
    expect(button).toHaveFocus();
    expect(button).toHaveAttribute('aria-disabled', 'true');
    expect(button).toHaveAttribute('aria-busy', 'true');
    await userEvent.keyboard('{Enter} ');
    await userEvent.click(button);
    await userEvent.type(page.getByRole('textbox'), '{Enter}');
    expect([presses.mock.calls.length, submits.mock.calls.length]).toEqual([1, 1]);
    await page.rerender({ busy: false });
    expect(button).not.toHaveAttribute('aria-disabled');
    expect(button).not.toHaveAttribute('aria-busy');
    page.unmount();
  });

  it('Q-UX-1: a button blocked by the action of another one keeps the focus and takes no press, but is not busy itself', async () => {
    const press = vi.fn();
    const page = render(UiButton, { props: { label: 'b', icon: 'check', blocked: false, onClick: press }, global: KIT });
    const button = page.getByRole('button', { name: 'b' });
    button.focus();
    await page.rerender({ blocked: true, disabled: true });
    await userEvent.keyboard('{Enter}');
    await userEvent.click(button);
    expect(press).not.toHaveBeenCalled();
    expect(button).toHaveFocus();
    expect(button).toHaveAttribute('aria-disabled', 'true');
    expect(button).not.toHaveAttribute('aria-busy');
    expect(button.querySelector('.ui-icon, svg')).toBeVisible();
    page.unmount();
  });

  it('W00.7: a button that takes no press keeps its colours when it is hovered over or pressed, in every variant', () => {
    const ownStyle = readFileSync(resolve(process.cwd(), 'src/shared/ui/UiButton.vue'), 'utf8');
    const { style: kitStyle } = ButtonStyle as unknown as { style: string }; // its types name the classes only
    // the rules of the variants of UiButton: primary, secondary, danger and quiet (text)
    const rules = [...kitStyle.matchAll(/\n\s*(\.p-button(?:-secondary|-danger|-text)?):not\(:disabled\):(?:hover|active)\s*\{([^}]*)\}/g)];
    expect(rules).toHaveLength(8);
    const tokens = rules.flatMap(([, , body = '']) => [...body.matchAll(/dt\('([^']*)'\)/g)].map(([, token = '']) => token))
      .filter((token) => /\.(?:hover|active)\./.test(token));
    expect(tokens).toHaveLength(20);
    for (const token of tokens) {
      const rest = token.startsWith('button.text.') ? 'transparent' : `var(--p-${token.replace(/\.(?:hover|active)/, '').replaceAll('.', '-')})`;
      expect(ownStyle).toContain(`--p-${token.replaceAll('.', '-')}: ${rest};`);
    }
  });

  it('W00.7, W25.1: a check box reads its hint (why it cannot be changed) and its errors with it', () => {
    const box = render(UiCheckbox, { props: { id: 'box', label: 'Active', modelValue: true, disabled: true,
      hint: 'Always active.', errors: [{ code: 'X', message: 'Wrong' }] }, global: KIT });
    expect(box.getByRole('checkbox', { name: 'Active' })).toHaveAccessibleDescription('Always active. Wrong');
    expect(box.getByRole('checkbox', { name: 'Active' })).toBeDisabled();
    box.unmount();
  });

  it('W23.2: a check box of a row is marked and described by the messages of its row', () => {
    const { container } = render({ components: { UiCheckbox },
      template: `<p id="row-errors">Changed meanwhile</p>
        <UiCheckbox id="box" label="Web" :model-value="true" invalid described-by="row-errors" />` }, { global: KIT });
    const box = within(container as HTMLElement).getByRole('checkbox', { name: 'Web' });
    expect(box).toHaveAttribute('aria-invalid', 'true');
    expect(box).toHaveAccessibleDescription('Changed meanwhile');
  });

  it('W00.7, W25.4: text area and file field read their hint and errors with the field', async () => {
    const area = render(UiTextArea, { props: { id: 'area', label: 'Text', modelValue: '', hint: 'Placeholders: {0}',
      errors: [{ code: 'X', message: 'Wrong' }] }, global: KIT });
    expect(area.getByLabelText('Text')).toHaveAccessibleDescription('Placeholders: {0} Wrong');
    area.unmount();
    const changes: (File | null)[] = [];
    const field = render(UiFileField, { props: { id: 'file', label: 'File', modelValue: null, accept: '.json',
      hint: 'At most 2 MiB', 'onUpdate:modelValue': (file: File | null) => changes.push(file) }, global: KIT });
    const input = field.getByLabelText('File');
    expect(input).toHaveAttribute('accept', '.json');
    expect(input).toHaveAccessibleDescription('At most 2 MiB');
    const file = new File(['{}'], 'texts_de.json', { type: 'application/json' });
    await userEvent.upload(input, file);
    expect(changes).toEqual([file]);
    await field.rerender({ modelValue: file });
    expect(input).toHaveProperty('files.length', 1);
    await field.rerender({ modelValue: null }); // the page took it: the same file can be chosen again (W10.1)
    expect(input).toHaveProperty('files.length', 0);
    field.unmount();
    const progress = render(UiProgress, { props: { value: 12, label: 'Français', text: '12 %' }, global: KIT });
    expect(progress.getByRole('progressbar', { name: 'Français' })).toHaveAttribute('value', '12');
    expect(progress.getByText('12 %', { selector: '.ui-progress__text' })).toBeVisible();
  });
  it('M1-W0 (5) W00.7: a message is an alert by default; a polite one is a status that interrupts nothing', () => {
    const alert = render(UiMessage, { slots: { default: 'Failed.' }, global: KIT });
    expect(alert.getByRole('alert')).toHaveAttribute('aria-live', 'assertive');
    alert.unmount();
    const status = render(UiMessage, { props: { tone: 'info', politeness: 'polite' }, slots: { default: 'Waiting.' },
      global: KIT });
    expect(status.getByRole('status')).toHaveAttribute('aria-live', 'polite');
    expect(status.queryByRole('alert')).toBeNull();
    status.unmount();
  });

  it('W05.1: a class given to a field that had no attributes yet reaches its input, and goes again', async () => {
    const page = render(UiSelectField, { global: KIT, props: { id: 's', modelValue: 'a', options: OPTIONS, label: 's' } });
    await page.rerender({ class: 'marked' });
    expect(page.getByRole('combobox')).toHaveClass('marked');
    await page.rerender({ class: undefined });
    expect(page.getByRole('combobox')).not.toHaveClass('marked');
  });
});
