const INDENT = '  ';
/**
 * Each line is indented by its depth, so an answer of nothing but brackets would grow with the square of its length and
 * freeze the page. No service nests this deep or sends that much; what goes beyond is shown as sent.
 */
const MOST_LEVELS = 50;
const LONGEST_TEXT = 400_000;
/** A string, a bracket or separator, or any other value; white space between them is dropped. */
const TOKEN = /"(?:[^"\\]|\\.)*"|[[\]{},:]|[^\s"[\]{},:]+/gs;
const CLOSING: Record<string, string> = { '{': '}', '[': ']' };

function isJson(text: string): boolean {
  try {
    JSON.parse(text);
    return true;
  } catch {
    return false;
  }
}

/**
 * Only the white space between the tokens changes, so numbers and escapes stay as the service wrote them. `undefined`:
 * beyond the limits.
 */
function indent(text: string): string | undefined {
  const tokens = text.match(TOKEN) ?? [];
  let depth = 0;
  let result = '';
  const newLine = (): string => `\n${INDENT.repeat(depth)}`;
  for (const [index, token] of tokens.entries()) {
    const previous = tokens[index - 1] ?? '';
    if (token === '}' || token === ']') {
      depth = Math.max(0, depth - 1);
      result += CLOSING[previous] === token ? token : newLine() + token;
    } else {
      result += CLOSING[previous] !== undefined || previous === ',' ? newLine() + token : token;
      if (CLOSING[token] !== undefined) {
        depth += 1;
      }
    }
    if (depth > MOST_LEVELS || result.length > LONGEST_TEXT) {
      return undefined;
    }
    if (token === ':') {
      result += ' ';
    }
  }
  return result;
}

export interface ReadableAnswer {
  text: string;
  /** JSON that is nested too deeply or too long to be indented: shown as the service sent it. */
  asSent: boolean;
}

/**
 * W23.3: the raw answer of a service, readable: services send their JSON in one line, and a JSON path is hard to find
 * there. Only complete JSON is indented; anything else, also an answer that was cut off, is shown as it is.
 */
export function readableAnswer(body: string): ReadableAnswer {
  const indented = isJson(body) ? indent(body) : body;
  return { text: indented ?? body, asSent: indented === undefined };
}

const PART_LENGTH = 2000;
const FIRST_HALF_OF_PAIR = /[\uD800-\uDBFF]$/;

/**
 * The text in parts, each drawn as a block of its own: a browser takes seconds to lay out one long run of right-to-left
 * text, but not many short ones. A part ends with a line where it can, so that only a line longer than a part gets a
 * break it does not have; the parts together are the text.
 */
export function partsOf(text: string): string[] {
  const parts: string[] = [];
  for (let start = 0; start < text.length;) {
    const window = text.slice(start, start + PART_LENGTH);
    const lineEnd = window.lastIndexOf('\n') + 1;
    const isLast = start + PART_LENGTH >= text.length;
    const part = isLast ? window : lineEnd > 0 ? window.slice(0, lineEnd) : window.replace(FIRST_HALF_OF_PAIR, '');
    parts.push(part);
    start += part.length;
  }
  return parts;
}
