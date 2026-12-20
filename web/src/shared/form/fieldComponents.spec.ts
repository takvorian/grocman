import { screen } from '@testing-library/vue';
import userEvent from '@testing-library/user-event';
import { describe, expect, it, vi } from 'vitest';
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
  ['UiMultiSelect', () => screen.getByRole('checkbox', { name: 'Dairy' }), 'categories'],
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

  it('W00.7: UiMultiSelect sends the chosen values in the order of the options',
    async () => {
      const { server } = await renderApp('/demo/fields', { user: testUser(), features: [...FEATURES, demoFeature],
        before: (fake) => installDemoServer(fake, []) });
      const user = userEvent.setup();
      await user.click(await screen.findByRole('checkbox', { name: 'Bakery' }));
      await user.click(screen.getByRole('checkbox', { name: 'Fruit' }));
      await user.click(screen.getByRole('checkbox', { name: 'Bakery' }));
      await user.click(screen.getByRole('checkbox', { name: 'Dairy' }));
      await user.click(screen.getByRole('button', { name: 'Save' }));
      await vi.waitFor(() => expect(server.requestsTo('POST', '/api/v1/demo/fields')).toHaveLength(1));
      const body = await server.requestsTo('POST', '/api/v1/demo/fields')[0]?.clone().json() as { categories: unknown };
      expect(body.categories).toEqual(['Dairy', 'Fruit']);
    });
});
