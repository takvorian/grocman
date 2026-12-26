/**
 * D34 (b): an address that comes from elsewhere (a barcode service) and is to be linked. Only an absolute `http:` or
 * `https:` address is one; anything else (`javascript:`, `data:`, a relative address) answers `undefined` and is shown as
 * text, and so does an address with user information: `https://known.example@other.example/` leads to the other one.
 * The server refuses such addresses, too: this is the second barrier.
 */
export function webAddress(address: string): string | undefined {
  return /^https?:\/\/[^/\\?#@\s]+(?:[/?#]|$)/i.test(address) && URL.canParse(address) ? address : undefined;
}
