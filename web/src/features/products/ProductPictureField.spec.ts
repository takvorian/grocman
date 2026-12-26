import { screen, within } from '@testing-library/vue';
import { describe, expect, it, vi } from 'vitest';
import { settle } from '@/test/app';
import { arrivalAt, onPage } from '@/test/events';
import { switchLanguage } from '@/test/languageSwitch';
import { expectBusyWithFocus, expectReady, holdAnswers, plain } from '@/test/pageActions';
import {
  button, expectFocusOnPage, READER, renderProduct, text, type ProductPageOptions,
} from '@/test/products/productPages';
import { PRODUCTS_PATH } from '@/test/products/productsServer';
import { enableUploads, fileOf } from '@/test/uploads';
import { PICTURE_MAX_BYTES } from './limits';

describe('the picture of a product (W04.2, FM-P-9)', () => {
  const PICTURE = `${PRODUCTS_PATH}/2/picture`;
  const CONFLICT = /^The picture was not changed: someone else has changed the product in the meantime/;
  const input = (label: 'Upload a picture' | 'Replace the picture') => onPage(() => screen.queryByLabelText(label));
  const picture = (content = 'PNG', name = 'flour.png', type = 'image/png') => fileOf(content, name, type);
  const shown = (name = 'Flour') => screen.queryByRole('img', { name: `Picture of ${name}` });

  async function renderFlour(options: ProductPageOptions = {}) {
    await enableUploads();
    return renderProduct(2, 'Flour', options);
  }

  it('FM-P-9: types and size are said before; a chosen file is uploaded at once, replaced and removed', async () => {
    const removal = holdAnswers('DELETE', PICTURE);
    const { user, server, stored } = await renderFlour({ before: removal.before });
    const field = await input('Upload a picture');
    expect(field).toHaveAccessibleDescription(/^PNG, JPEG or GIF, at most 10 MiB\./);
    await user.upload(field, picture());
    await vi.waitFor(() => expect(shown()).toHaveAttribute('src', '/api/v1/files/100'));
    expect(server.requestsTo('PUT', PICTURE)[0]?.headers.get('If-Match')).toBe('"0"');
    await user.upload(await input('Replace the picture'), picture('JPEG', 'flour.jpg', 'image/jpeg'));
    await vi.waitFor(() => expect(shown()).toHaveAttribute('src', '/api/v1/files/101'));
    await vi.waitFor(() => expectReady(button('Remove picture')));
    await user.click(button('Remove picture'));
    const question = await screen.findByRole('alertdialog', { name: 'Remove the picture?' });
    await user.click(within(question).getByRole('button', { name: 'Remove picture' }));
    await vi.waitFor(() => expect(server.requestsTo('DELETE', PICTURE)).toHaveLength(1));
    await settle();
    expectBusyWithFocus(button('Remove picture'));
    removal.open();
    await vi.waitFor(() => expect(shown()).toBeNull());
    expect(stored()).toMatchObject({ pictureFileId: undefined, version: 3 });
    await input('Upload a picture');
    await expectFocusOnPage();
  });

  it.each([
    ['another type', 'SVG', /image\/png/], ['an empty file', '', /./], ['too many pixels', 'HUGE', /16,384/],
    ['too complex', 'COMPLEX', /./], ['unreadable', 'BROKEN', /./],
  ])('FM-P-9: a refused file (%s) is explained at the field; the next one takes the message away', async (_case, content,
    expected) => {
    const { user, stored } = await renderFlour();
    const field = await input('Upload a picture');
    await user.upload(field, picture(content));
    await vi.waitFor(() => expect(field).toHaveAttribute('aria-invalid', 'true'));
    const message = plain(document.getElementById('product-picture-file-errors')?.textContent);
    expect(message).toMatch(expected);
    expect(message).not.toMatch(/server\.|[{}]|[A-Z]_[A-Z]/);
    await expectFocusOnPage();
    await user.upload(field, picture());
    await vi.waitFor(() => expect(stored().pictureFileId).toBe(100));
    expect(field).not.toHaveAttribute('aria-invalid');
  });

  it('FM-P-9, Q-I18N-3: a file over 10 MiB is not sent; the message follows the language', async () => {
    const { user, server } = await renderFlour();
    const field = await input('Upload a picture');
    await user.upload(field, fileOf(new Uint8Array(PICTURE_MAX_BYTES + 1), 'big.png', 'image/png'));
    await vi.waitFor(() => expect(field).toHaveAccessibleDescription(/The file is too large/));
    expect(server.requestsTo('PUT', PICTURE)).toHaveLength(0);
    await switchLanguage(server, user, 'Deutsch');
    await vi.waitFor(() => expect(field).toHaveAccessibleDescription(/Die Datei ist zu groß/));
  });

  it('FM-P-9: a file only the server or a proxy finds too large (413) is explained at the field, too', async () => {
    const { user } = await renderFlour({ before: (server) => server.on('PUT', PICTURE, () =>
      new Response('<html></html>', { status: 413, headers: { 'Content-Type': 'text/html' } })) });
    const field = await input('Upload a picture');
    await user.upload(field, picture());
    await vi.waitFor(() => expect(field).toHaveAccessibleDescription(/The file is too large/));
  });

  it('FM-P-9, W00.7: an upload beside a form with input keeps it, and it is saved without a conflict', async () => {
    const { user, stored } = await renderFlour();
    await user.type(text('Description'), 'Fine');
    await user.upload(await input('Upload a picture'), picture());
    await vi.waitFor(() => expect(shown()).not.toBeNull());
    expect(text('Description')).toHaveValue('Fine');
    await vi.waitFor(() => expectReady(button('Save')));
    await user.click(button('Save'));
    await vi.waitFor(() => expect(stored()).toMatchObject({ description: 'Fine', pictureFileId: 100, version: 2 }));
    expect(shown()).toHaveAttribute('src', '/api/v1/files/100');
  });

  it('FM-P-9, W00.7: a foreign change under a form with input refuses the upload and keeps the input', async () => {
    const { user, stored } = await renderFlour();
    await user.type(text('Description'), 'Fine');
    Object.assign(stored(), { tareWeight: 5, version: 4 });
    await user.upload(await input('Upload a picture'), picture());
    expect(await screen.findByText(CONFLICT)).toBeInTheDocument();
    expect(text('Description')).toHaveValue('Fine');
    expect(stored()).toMatchObject({ version: 4 });
    expect(stored().pictureFileId).toBeUndefined();
  });

  it('FM-P-9, W00.7: leaving during an upload waits for it; a refusal is said afterwards with the product\'s name',
    async () => {
      const answers = holdAnswers('PUT', PICTURE);
      const { user, router } = await renderFlour({ before: answers.before });
      await user.upload(await input('Upload a picture'), picture('COMPLEX'));
      await screen.findByText('Uploading the picture');
      await user.click(screen.getByRole('link', { name: 'Products' }));
      await settle();
      expect(router.currentRoute.value.path).toBe('/products/2');
      const arrived = arrivalAt(router, '/products');
      answers.open();
      await arrived;
      await screen.findByRole('link', { name: 'Milk' });
      expect(await screen.findByText(/^The change to “Flour” was not saved: ./)).toBeInTheDocument();
    });

  it('FM-P-9, Q-SEC-7: a reader sees the picture and cannot change it', async () => {
    await renderProduct(1, 'Milk', { permissions: READER });
    expect(shown('Milk')).toHaveAttribute('src', '/api/v1/files/7');
    expect(screen.queryByLabelText('Replace the picture')).toBeNull();
  });
});
