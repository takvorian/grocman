import { render } from '@testing-library/vue';
import { describe, expect, it, vi } from 'vitest';
import type { Component } from 'vue';
import AppLogo from './AppLogo.vue';
import FieldErrors from './FieldErrors.vue';
import { installUiKit } from './install';
import UiButton from './UiButton.vue';
import UiCheckbox from './UiCheckbox.vue';
import UiDialog from './UiDialog.vue';
import UiDrawer from './UiDrawer.vue';
import UiIcon from './UiIcon.vue';
import UiMenuButton from './UiMenuButton.vue';
import UiMessage from './UiMessage.vue';
import UiPageHeader from './UiPageHeader.vue';
import UiSegmented from './UiSegmented.vue';
import UiSelect from './UiSelect.vue';
import UiSelectField from './UiSelectField.vue';
import UiTextArea from './UiTextArea.vue';
import UiTextField from './UiTextField.vue';

const OPTIONS = [{ value: 'a', label: 'A', short: 'A', lang: 'en' }];

/** Every wrapper of the UI kit with the props it needs (D10). */
const WRAPPERS: [string, Component, Record<string, unknown>][] = [
  ['AppLogo', AppLogo, {}],
  ['FieldErrors', FieldErrors, { id: 'f', errors: [{ code: 'X', message: 'm' }] }],
  ['UiButton', UiButton, { label: 'b' }],
  ['UiCheckbox', UiCheckbox, { id: 'c', label: 'c', modelValue: false }],
  ['UiDialog', UiDialog, { open: true, title: 't', closeLabel: 'c' }],
  ['UiDrawer', UiDrawer, { id: 'd', open: true, label: 'd', closeWhen: '(min-width: 1px)', fallbackFocusId: 'x' }],
  ['UiIcon', UiIcon, { name: 'home' }],
  ['UiMenuButton', UiMenuButton, { id: 'm', label: 'm', entries: [] }],
  ['UiMessage', UiMessage, {}],
  ['UiPageHeader', UiPageHeader, { title: 't' }],
  ['UiSegmented', UiSegmented, { modelValue: 'a', options: OPTIONS, label: 's' }],
  ['UiSelect', UiSelect, { modelValue: 'a', options: OPTIONS, label: 's' }],
  ['UiSelectField', UiSelectField, { id: 's', modelValue: 'a', options: OPTIONS, label: 's', placeholder: 'p' }],
  ['UiTextArea', UiTextArea, { id: 'a', label: 'a', modelValue: '' }],
  ['UiTextField', UiTextField, { id: 't', label: 't', modelValue: '' }],
];

describe('wrappers of the UI kit (D10, N9)', () => {
  it.each(WRAPPERS)('N9: %s passes on only class, id, aria-* and data-*', async (_name, component, props) => {
    const { unmount } = render(component, {
      props: { ...props, class: 'passed-class', 'data-passed': 'yes', 'aria-description': 'passed',
        severity: 'danger', title: 'stray', unstyled: true },
      global: { plugins: [{ install: installUiKit }] },
    });
    // UiSelect and the menu load their library component lazily.
    const passed = await vi.waitFor(() => {
      const element = document.body.querySelector('[data-passed="yes"]');
      expect(element).not.toBeNull();
      return element;
    });
    expect(passed).toHaveClass('passed-class');
    expect(passed).toHaveAttribute('aria-description', 'passed');
    expect(document.body.querySelector('[title="stray"], [severity], [unstyled]')).toBeNull();
    unmount();
  });
});
