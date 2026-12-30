import { screen, within } from '@testing-library/vue';
import { describe, expect, it, vi } from 'vitest';
import { settle } from '@/test/app';
import { appeared, removed } from '@/test/events';
import { expectReady, holdAnswers, plain, replace, type User } from '@/test/pageActions';
import { code, created, focused, lookupsOf, name, open, pageShows, searchFor, valued } from '@/test/products/creationPage';
import { chocolate, CHOCOLATE } from '@/test/products/lookupServer';
import { button, choice, renderProduct, type ProductPageOptions } from '@/test/products/productPages';
import { PRODUCTS_PATH } from '@/test/products/productsServer';
import { type FakeCamera, installFakeCamera, patiently } from '@/test/scan/fakeCamera';

const MILK = '4001234567893';
const NEW = '4099887766558';
const LABEL = 'grocman:p:2';
const cameraDialog = () => screen.findByRole('dialog', { name: 'Scan with the camera' });

const expectBusy = (control: HTMLElement) => expect(control).toHaveAttribute('aria-busy', 'true');

/** The user opens the camera with the keyboard or the mouse and holds the code in front of it. */
async function scanWith(user: User, camera: FakeCamera, scanned: string): Promise<void> {
  camera.sees([]);
  await user.click(button('Scan with camera'));
  const dialog = await cameraDialog();
  camera.sees([scanned]);
  await removed(dialog);
  await settle();
}

describe('the camera in the dialog of a barcode (W04.4)', () => {
  async function openDialog(options: ProductPageOptions = {}) {
    const app = await renderProduct(2, 'Flour', options);
    await app.router.push('/products/2?tab=barcodes');
    await appeared('.product-barcodes');
    await settle();
    await app.user.click(button('Add barcode'));
    const dialog = await screen.findByRole('dialog', { name: 'New barcode for “Flour”' });
    return { ...app, dialog, field: within(dialog).getByRole('textbox', { name: 'Barcode' }) };
  }

  it('W04.4: a code goes to the field, is looked up and stays selected, as after a hand scan; nothing is saved', async () => {
    const camera = installFakeCamera();
    const { user, server, field } = await openDialog();
    await replace(user, screen.getByRole('textbox', { name: 'Amount' }), '500');
    await scanWith(user, camera, MILK);
    expect(field).toHaveValue(MILK);
    expect(await screen.findByText(/This barcode belongs to “Milk”\./)).toBeInTheDocument();
    await focused(() => field);
    expect([(field as HTMLInputElement).selectionStart, (field as HTMLInputElement).selectionEnd]).toEqual([0, MILK.length]);
    expect(screen.getByRole('textbox', { name: 'Amount' })).toHaveValue('500');
    expect(server.requestsTo('POST', '/api/v1/products/2/barcodes')).toHaveLength(0);
    expect(camera.isOff()).toBe(true);
  });

  it('W04.4: the code of a label is no barcode: said at the camera, which goes on; "Cancel" changes nothing', async () => {
    const camera = installFakeCamera();
    const { user, field } = await openDialog();
    camera.sees([LABEL]);
    await user.click(button('Scan with camera'));
    const dialog = await cameraDialog();
    await within(dialog).findByText(`Read, but not used: ${LABEL}. This is the code of a printed label, not a barcode.`);
    expect(camera.isOff()).toBe(false);
    await user.keyboard('{Escape}');
    await settle();
    expect(dialog).not.toBeInTheDocument();
    expect(field).toBeInTheDocument(); // only the upper dialog closed
    expect(field).toHaveValue('');
    expect(button('Scan with camera')).toHaveFocus();
    expect(camera.isOff()).toBe(true);
  });

  it('W04.4: while the barcode is being saved the camera cannot be opened', async () => {
    installFakeCamera();
    const answers = holdAnswers('POST', `${PRODUCTS_PATH}/2/barcodes`);
    const { user, dialog, field } = await openDialog({ arrange: (_state, server) => answers.before(server) });
    await replace(user, field, NEW);
    expect(button('Scan with camera')).toBeEnabled();
    await user.click(within(dialog).getByRole('button', { name: 'Save' }));
    await patiently(() => expect(button('Scan with camera')).toBeDisabled());
    answers.open();
    await removed(dialog);
  });

  it('W04.4: without https or localhost there is no button', async () => {
    installFakeCamera({ secure: false });
    await openDialog();
    expect(screen.queryByRole('button', { name: 'Scan with camera' })).toBeNull();
  });
});

describe('the camera on the page that creates a product (W05.1)', () => {
  it('W05.1: a code is searched for at once and fills in the fields, as after a hand scan', async () => {
    const camera = installFakeCamera();
    const { user, server } = await open();
    await scanWith(user, camera, CHOCOLATE);
    expect(code()).toHaveValue(CHOCOLATE);
    await valued(name, 'Milk chocolate');
    await focused(name);
    expect(lookupsOf(server, CHOCOLATE)).toHaveLength(1);
  });

  it('W05.1: into the empty field a code belongs to the product being entered', async () => {
    const camera = installFakeCamera();
    const { user, server } = await open();
    await replace(user, name(), 'My chocolate');
    await scanWith(user, camera, CHOCOLATE);
    await patiently(() => expect(lookupsOf(server, CHOCOLATE)).toHaveLength(1));
    expect(code()).toHaveValue(CHOCOLATE);
    expect(name()).toHaveValue('My chocolate');
  });

  it('W05.1, W05.5: beside another barcode with input the code waits visibly, as after a hand scan', async () => {
    const camera = installFakeCamera();
    const { user, server } = await open();
    await replace(user, code(), NEW);
    await replace(user, name(), 'Something');
    await scanWith(user, camera, CHOCOLATE);
    await pageShows(`Scanned: ${CHOCOLATE}. It is searched for once this product is saved`);
    expect(code()).toHaveValue(NEW);
    expect(lookupsOf(server, CHOCOLATE)).toHaveLength(0);
  });

  it('W05.1: a hand scan while the camera is open goes to the camera\'s place once, not also to the page behind', async () => {
    const camera = installFakeCamera();
    const { user, server } = await open();
    await user.click(button('Scan with camera'));
    const dialog = await cameraDialog();
    let time = 1e13;
    vi.spyOn(Event.prototype, 'timeStamp', 'get').mockImplementation(() => (time += 1));
    await user.keyboard(`${CHOCOLATE}{Enter}`);
    await removed(dialog);
    await valued(name, 'Milk chocolate');
    expect(lookupsOf(server, CHOCOLATE)).toHaveLength(1);
    expect(camera.isOff()).toBe(true);
  });

  it.each(['Scan with camera', 'Search'])(
    'W05.1, Q-UX-1: "%s" keeps the focus while Ctrl+Enter saves, and takes no press', async (label) => {
      installFakeCamera();
      const answers = holdAnswers('POST', PRODUCTS_PATH);
      const { user, server } = await open({ before: answers.before });
      await replace(user, code(), NEW);
      await replace(user, name(), 'My chocolate');
      await user.selectOptions(choice('Stock unit'), 'Gram');
      await settle();
      const lookups = lookupsOf(server, NEW).length;
      expectReady(button(label));
      button(label).focus();
      await user.keyboard('{Control>}{Enter}{/Control}');
      await patiently(() => expectBusy(button('Save & next')));
      expect(button(label)).toHaveFocus();
      expect(button(label)).toHaveAttribute('aria-disabled', 'true');
      expect(button(label)).not.toHaveAttribute('aria-busy');
      await user.click(button(label));
      await settle();
      expect(screen.queryByRole('dialog')).toBeNull();
      expect(lookupsOf(server, NEW)).toHaveLength(lookups);
      expect(button(label)).toHaveFocus();
      answers.open();
      await patiently(() => expectReady(button(label)));
      expect(created(server)).toHaveLength(1);
      expect(document.body).not.toHaveFocus();
    });

  it('W05.1, FM-P-5, Q-UX-1: the camera is not opened while a barcode is being added to a product', async () => {
    installFakeCamera();
    const path = `${PRODUCTS_PATH}/1/barcodes`;
    const answers = holdAnswers('POST', path);
    const { user, server } = await open({ before: answers.before, arrange: (_state, _server, { known }) => {
      known.set(CHOCOLATE, { ...chocolate(), name: 'Whole Milk' });
    } });
    await searchFor(user, CHOCOLATE);
    await user.click(await screen.findByRole('button', { name: 'Add the barcode to “Milk”' }));
    await patiently(() => expect(server.requestsTo('POST', path)).toHaveLength(1));
    const camera = button('Scan with camera');
    await user.click(camera);
    await settle();
    expect(screen.queryByRole('dialog')).toBeNull();
    expect(camera).toHaveFocus();
    expect(camera).toHaveAttribute('aria-disabled', 'true');
    answers.open();
    await patiently(() => expectReady(camera));
  });

  describe('a question above the camera (W00.7, Q-UX-1)', () => {
    async function leaveWithInput() {
      const camera = installFakeCamera();
      const app = await open();
      await replace(app.user, name(), 'My chocolate');
      await app.user.click(button('Scan with camera'));
      const dialog = await cameraDialog();
      await patiently(() => expect(camera.detect).toHaveBeenCalled());
      const leaving = app.router.push('/products');
      const question = await screen.findByRole('alertdialog', { name: 'Discard changes?' });
      await patiently(() => expect(question).toContainElement(document.activeElement as HTMLElement));
      camera.sees([CHOCOLATE]);
      const readings = camera.detect.mock.calls.length;
      await new Promise((resolve) => setTimeout(resolve, 900));
      expect(camera.detect.mock.calls.length).toBeLessThanOrEqual(readings + 1); // one may have begun before
      expect(dialog).toBeInTheDocument();
      expect(question).toContainElement(document.activeElement as HTMLElement);
      expect(camera.isOff()).toBe(false);
      return { ...app, camera, dialog, question, leaving };
    }

    it('W05.1: no code is taken meanwhile; Escape answers the question, and reading goes on', async () => {
      const { user, server, question, dialog, leaving, router } = await leaveWithInput();
      expect(lookupsOf(server, CHOCOLATE)).toHaveLength(0);
      await user.keyboard('{Escape}');
      await leaving;
      expect(question).not.toBeInTheDocument();
      expect(router.currentRoute.value.path).toBe('/products/new');
      await removed(dialog); // the code is still in front of the camera
      await patiently(() => expect(lookupsOf(server, CHOCOLATE)).toHaveLength(1));
      expect(name()).toHaveValue('My chocolate');
    });

    it('W05.1: a camera that ends meanwhile leaves the focus in the question; leaving turns it off', async () => {
      const { user, camera, question, dialog, leaving } = await leaveWithInput();
      camera.tracks[0]?.dispatchEvent(new Event('ended'));
      await settle();
      expect(question).toContainElement(document.activeElement as HTMLElement);
      await user.click(within(question).getByRole('button', { name: 'Discard changes' }));
      await leaving;
      await settle();
      expect(dialog).not.toBeInTheDocument();
      expect(camera.isOff()).toBe(true);
    });
  });

  it('W05.1: the code of a label is refused at the camera', async () => {
    const camera = installFakeCamera();
    const { user, server } = await open({ german: false });
    camera.sees([LABEL]);
    await user.click(button('Scan with camera'));
    const dialog = await cameraDialog();
    await within(dialog).findByText(/This is the code of a printed label/);
    expect(plain(code().getAttribute('value') ?? '')).toBe('');
    expect(server.requests.filter(({ url }) => url.includes('barcode-lookup'))).toHaveLength(0);
  });

  it.each([
    ['the page is left', async (app: Awaited<ReturnType<typeof open>>) => app.router.push('/products')],
    ['the session ends', async (app: Awaited<ReturnType<typeof open>>) => {
      app.server.user = null; // the next answer is a 401
      await expect(app.session.refresh()).rejects.toThrow();
      await appeared('input[type="password"]');
    }],
  ])('W04.4, W05.1: the camera is off when %s', async (_when, leave) => {
    const camera = installFakeCamera();
    const app = await open();
    await app.user.click(button('Scan with camera'));
    const dialog = await cameraDialog();
    await patiently(() => expect(camera.detect).toHaveBeenCalled());
    expect(camera.isOff()).toBe(false);
    await leave(app);
    await settle();
    expect(dialog).not.toBeInTheDocument();
    expect(camera.isOff()).toBe(true);
  });

  it('W05.1: without https or localhost there is no button', async () => {
    installFakeCamera({ secure: false });
    await open();
    expect(screen.queryByRole('button', { name: 'Scan with camera' })).toBeNull();
    expect(button('Search')).toBeInTheDocument();
  });
});
