import { BarcodeProviders, PRODUCT_SERVICE } from '../support/productService';
import { expect, test as setup } from '../support/test';

/**
 * A fresh installation asks the shipped services on the internet, so this comes before every test. The network of the
 * stack has no way out as well (deploy/docker-compose.e2e.yml).
 */
setup('Q-QA-5 FM-BC-5 FM-BC-6: barcodes are looked up at the stand-in of the stack and nowhere else', async ({
  administrator,
}) => {
  const providers = new BarcodeProviders(administrator);
  await providers.deactivateShipped();
  await providers.addStandIn();
  const active = (await providers.list()).filter((provider) => provider.active);
  expect(active.map(({ name, address }) => ({ name, address })))
    .toEqual([{ name: PRODUCT_SERVICE.name, address: PRODUCT_SERVICE.address }]);
});
