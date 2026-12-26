import { screen, within } from '@testing-library/vue';
import { describe, expect, it } from 'vitest';
import { settle } from '@/test/app';
import { removed } from '@/test/events';
import { button, copiesOf, renderPrint } from '@/test/labels/labelPages';
import type { User } from '@/test/pageActions';
import { type FakeCamera, installFakeCamera, patiently } from '@/test/scan/fakeCamera';

const cameraDialog = () => screen.findByRole('dialog', { name: 'Scan with the camera' });

async function scanWith(user: User, camera: FakeCamera, code: string): Promise<void> {
  camera.sees([]);
  await user.click(button('Scan with camera'));
  const dialog = await cameraDialog();
  camera.sees([code]);
  await removed(dialog);
  await settle();
}

describe('the camera on the page of the labels (W27.1, FM-QR-2)', () => {
  it('W27.1, FM-QR-2: a barcode and the QR code of a label each add their product, as a hand scan does', async () => {
    const camera = installFakeCamera();
    const { user } = await renderPrint({ listed: { 1: 2 } });
    await scanWith(user, camera, '4001234567893');
    await screen.findByText('Added: Milk. Labels: 3.');
    await patiently(() => expect(copiesOf('Milk')).toHaveValue('3'));
    expect(button('Scan with camera')).toHaveFocus(); // ready for the next one
    await scanWith(user, camera, 'grocman:p:1');
    await screen.findByText('Added: Milk. Labels: 4.');
    expect(camera.isOff()).toBe(true);
  });

  it('W27.1: a code nobody knows is said on the page, as after a hand scan', async () => {
    const camera = installFakeCamera();
    const { user } = await renderPrint();
    await scanWith(user, camera, 'grocman:p:99');
    expect(await screen.findByText('grocman:p:99: This label is not known here.')).toBeInTheDocument();
  });

  it('FM-QR-2: an address on a package is no code: said at the camera, the server is not asked', async () => {
    const camera = installFakeCamera();
    const { user, server } = await renderPrint();
    camera.sees(['https://maker.example.org']);
    await user.click(button('Scan with camera'));
    await within(await cameraDialog()).findByText(/This is neither a barcode nor the code of a label\.$/);
    expect(server.requestsTo('GET', '/api/v1/scan')).toHaveLength(0);
  });

  it('W27.1: without https or localhost there is no button', async () => {
    installFakeCamera({ secure: false });
    await renderPrint();
    expect(screen.queryByRole('button', { name: 'Scan with camera' })).toBeNull();
    expect(button('Search')).toBeInTheDocument();
  });
});
