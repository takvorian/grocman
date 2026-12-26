import { screen } from '@testing-library/vue';
import { appeared } from '@/test/events';
import type { FakeServer } from '@/test/fakeServer';
import { renderProduct, type ProductPageOptions } from '@/test/products/productPages';
import { household, installLabelsServer, type LabelsState } from './labelsServer';

/** Test support only: the tab "QR code" of a product (W04.8) with the labels API beside the products. */
export async function renderQrCode(id: number, name: string,
  { defaultFormat, labels: prepare, ...options }: ProductPageOptions & { defaultFormat?: number;
    labels?: (labels: LabelsState, server: FakeServer) => void } = {}) {
  let labels: LabelsState | undefined;
  const app = await renderProduct(id, name, { ...options, arrange(state, server, lookup) {
    labels = { ...household(), products: state };
    installLabelsServer(server, labels, defaultFormat);
    options.arrange?.(state, server, lookup);
    prepare?.(labels, server);
  } });
  const shown = appeared('.product-code');
  await app.user.click(screen.getByRole('tab', { name: 'QR code' }));
  await shown;
  return { ...app, labels: labels as unknown as LabelsState };
}
