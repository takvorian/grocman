import lentils from '../product-service/lentils.json' with { type: 'json' };
import oatDrink from '../product-service/oat-drink.json' with { type: 'json' };
import type { Api } from './api';
import { uniqueArticleNumber } from './unique';

/**
 * The stand-in for a barcode service (`product-service` of deploy/docker-compose.e2e.yml), described as FM-BC-6 wants
 * it.
 */
export const PRODUCT_SERVICE = {
  name: 'Example product service',
  address: 'http://product-service:8080/products/{barcode}',
  paths: [
    { lookupField: 'NAME', path: '$.product.title' },
    { lookupField: 'BRAND', path: '$.product.brand' },
    { lookupField: 'CONTENT', path: '$.product.size' },
    { lookupField: 'PICTURE', path: '$.product.pictures[0]' },
    { lookupField: 'PRODUCT_PAGE', path: '$.product.page' },
    { lookupField: 'ENERGY_KCAL', path: '$.product.nutrients.energyKcal' },
    { lookupField: 'FAT', path: '$.product.nutrients.fat' },
    { lookupField: 'SATURATED_FAT', path: '$.product.nutrients.saturatedFat' },
    { lookupField: 'CARBOHYDRATES', path: '$.product.nutrients.carbohydrates' },
    { lookupField: 'SUGAR', path: '$.product.nutrients.sugar' },
    { lookupField: 'FIBRE', path: '$.product.nutrients.fibre' },
    { lookupField: 'PROTEIN', path: '$.product.nutrients.protein' },
    { lookupField: 'SALT', path: '$.product.nutrients.salt' },
  ],
} as const;

const TIMEOUT_SECONDS = 10;

interface Article {
  product: { title: string; brand: string; size: string; page: string };
}

/** The article with a barcode no test has used yet, as the stand-in answers it. */
function withOwnBarcode<T extends Article>({ product }: T, prefix: string): T['product'] & { barcode: string } {
  const barcode = uniqueArticleNumber(prefix);
  const filled = (text: string): string => text.replaceAll('{barcode}', barcode);
  return { ...product, title: filled(product.title), page: filled(product.page), barcode };
}

// The prefixes are those of e2e/product-service/nginx.conf.
export const lentilsOfService = () => withOwnBarcode(lentils, '21');
export const oatDrinkOfService = () => withOwnBarcode(oatDrink, '22');
/** An article number the stand-in does not know. */
export const barcodeUnknownToService = (): string => uniqueArticleNumber('29');

export interface BarcodeProvider {
  id: number;
  version: number;
  name: string;
  /** Only shipped services, all of them on the internet, have one. */
  service?: string;
  active: boolean;
  timeoutSeconds: number;
  address?: string;
}

/** The barcode services of the installation, which all tests share. */
export class BarcodeProviders {
  constructor(private readonly api: Api) {}

  list(): Promise<BarcodeProvider[]> {
    return this.api.getAll('/barcode-providers');
  }

  /** Shipped services cannot be deleted; an inactive one is never asked. */
  async deactivateShipped(): Promise<void> {
    for (const { id, version, name, timeoutSeconds, service, active } of await this.list()) {
      if (service !== undefined && active) {
        await this.api.put(`/barcode-providers/${id}`, { name, timeoutSeconds, active: false, version });
      }
    }
  }

  /** On a stack that was kept the stand-in is known already. */
  async addStandIn(): Promise<void> {
    if (!(await this.list()).some(({ name }) => name === PRODUCT_SERVICE.name)) {
      await this.api.post('/barcode-providers', { ...PRODUCT_SERVICE, active: true, timeoutSeconds: TIMEOUT_SECONDS });
    }
  }
}
