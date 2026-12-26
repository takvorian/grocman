/** A picture in shades of grey, one byte per pixel, row by row. */
export interface GreyPicture {
  readonly data: Uint8ClampedArray<ArrayBuffer>;
  readonly width: number;
  readonly height: number;
}

/** Rows become columns: bars that lie on their side stand upright. */
export function turned({ data, width, height }: GreyPicture): GreyPicture {
  const result = new Uint8ClampedArray(data.length);
  for (let y = 0; y < height; y += 1) {
    for (let x = 0; x < width; x += 1) {
      result[x * height + y] = data[y * width + x] ?? 0;
    }
  }
  return { data: result, width: height, height: width };
}

/** Half as wide and high, each pixel the mean of four: less noise, and a blurred code has sharper edges. */
export function halved({ data, width, height }: GreyPicture): GreyPicture {
  const [columns, rows] = [Math.floor(width / 2), Math.floor(height / 2)];
  const result = new Uint8ClampedArray(columns * rows);
  for (let y = 0; y < rows; y += 1) {
    for (let x = 0; x < columns; x += 1) {
      const at = 2 * (y * width + x);
      result[y * columns + x] = ((data[at] ?? 0) + (data[at + 1] ?? 0) + (data[at + width] ?? 0) + (data[at + width + 1] ?? 0)) >> 2;
    }
  }
  return { data: result, width: columns, height: rows };
}
