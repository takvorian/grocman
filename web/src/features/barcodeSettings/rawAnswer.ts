const INDENT = '  ';
/** A string (its end may be cut off), a bracket or separator, or any other value; white space between them is dropped. */
const TOKEN = /"(?:[^"\\]|\\.)*"?|[[\]{},:]|[^\s"[\]{},:]+/gs;
const JSON_START = /^\s*[[{]/;
const CLOSING: Record<string, string> = { '{': '}', '[': ']' };

function isJson(text: string): boolean {
  try {
    JSON.parse(text);
    return true;
  } catch {
    return false;
  }
}

/** Only the white space between the tokens changes, so numbers and escapes stay as the service wrote them. */
function indent(text: string): string {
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
    if (token === ':') {
      result += ' ';
    }
  }
  return result;
}

/**
 * W23.3: the raw answer of a service, readable: services send their JSON in one line, and a JSON path is hard to find
 * there. An answer that is no JSON is shown as it is.
 */
export function readableAnswer({ body, truncated }: { body: string; truncated: boolean }): string {
  return isJson(body) || (truncated && JSON_START.test(body)) ? indent(body) : body;
}
