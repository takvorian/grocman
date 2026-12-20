import { screen } from '@testing-library/vue';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';
import { FEATURES } from '@/app/features/registry';
import { renderApp } from '@/test/app';
import { demoFeature } from '@/test/demo/demoFeature';
import { installDemoServer } from '@/test/demo/demoServer';
import { testUser } from '@/test/fakeServer';

/** Every field component of the UI kit on the demo page `demo/fields`, by its accessible name and the bound path. */
const FIELDS: [string, () => HTMLElement, string][] = [
  ['UiTextField', () => screen.getByRole('textbox', { name: 'Name' }), 'text'],
  ['UiTextArea', () => screen.getByRole('textbox', { name: 'Note' }), 'note'],
  ['UiSelectField', () => screen.getByRole('combobox', { name: 'Category' }), 'category'],
  ['UiCheckbox', () => screen.getByRole('checkbox', { name: 'Active' }), 'active'],
  ['UiDecimalField', () => screen.getByRole('textbox', { name: 'Quantity' }), 'quantity'],
  ['UiDateField', () => screen.getByLabelText('Best before'), 'bestBefore'],
];

describe('field components with form.bind (W00.7)', () => {
  it.each(FIELDS)('W00.7: %s shows a server field error at the field, with aria-invalid and the description',
    async (_name, element, path) => {
      await renderApp('/demo/fields', { user: testUser(), features: [...FEATURES, demoFeature],
        before: (server) => installDemoServer(server, []) });
      await userEvent.setup().click(await screen.findByRole('button', { name: 'Save' }));
      expect(await screen.findByText(`Rejected: ${path}`)).toBeInTheDocument();
      expect(element()).toHaveAttribute('aria-invalid', 'true');
      expect(element()).toHaveAccessibleDescription(`Rejected: ${path}`);
    });
});
