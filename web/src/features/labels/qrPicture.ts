/** Free modules on every side of the picture (FM-QR-6, ISO/IEC 18004). */
const QUIET_ZONE = 4;
/** What a label's code holds before the number of the product (FM-QR-1). */
const CONTENT_PREFIX = 'grocman:p:';
/** The QR codes with error correction M by size: how many characters each holds, and its modules per side. */
const VERSIONS = [{ characters: 14, modules: 21 }, { characters: 26, modules: 25 }, { characters: 42, modules: 29 }];

/** The modules per side of a product's code, without the quiet zone. */
export function codeModules(productId: number): number {
  const length = `${CONTENT_PREFIX}${productId}`.length;
  return (VERSIONS.find(({ characters }) => length <= characters) ?? VERSIONS[2]!).modules;
}

/**
 * Where the picture of a product's code (`productQrCodeUrl`) is drawn so that the code itself has its place on the label:
 * the picture has the quiet zone around the code, the measures of the server (`codeX`, `codeY`, `codeSize`) do not.
 */
export function pictureBox(productId: number, code: { codeX: number; codeY: number; codeSize: number }):
  { x: number; y: number; size: number } {
  const module = code.codeSize / codeModules(productId);
  return { x: code.codeX - QUIET_ZONE * module, y: code.codeY - QUIET_ZONE * module,
    size: code.codeSize + 2 * QUIET_ZONE * module };
}
