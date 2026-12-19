/**
 * Reads a Java properties file as the backend ships it (UTF-8, backend PropertiesFormat): comments `#` and `!`,
 * separators `=`, `:` or white space, line continuations and the escapes \t \n \r \f \uXXXX.
 */
export function parseProperties(content: string): Map<string, string> {
  const result = new Map<string, string>();
  for (const line of logicalLines(content)) {
    const match = /^((?:\\.|[^\s:=\\])+)\s*[:=\s]?\s*(.*)$/s.exec(line);
    if (match?.[1] !== undefined) {
      result.set(unescape(match[1]), unescape(match[2] ?? ''));
    }
  }
  return result;
}

function logicalLines(content: string): string[] {
  const lines: string[] = [];
  let pending = '';
  for (const raw of content.split(/\r\n|\r|\n/)) {
    const line = raw.trimStart();
    if (pending === '' && (line === '' || line.startsWith('#') || line.startsWith('!'))) {
      continue;
    }
    if (endsWithOddBackslashes(line)) {
      pending += line.slice(0, -1);
      continue;
    }
    lines.push(pending + line);
    pending = '';
  }
  if (pending !== '') {
    lines.push(pending);
  }
  return lines;
}

function endsWithOddBackslashes(line: string): boolean {
  const trailing = /\\*$/.exec(line)?.[0].length ?? 0;
  return trailing % 2 === 1;
}

const ESCAPES: Record<string, string> = { t: '\t', n: '\n', r: '\r', f: '\f' };

function unescape(value: string): string {
  return value.replace(/\\(u[0-9a-fA-F]{4}|.)/gs, (_, escaped: string) => {
    if (escaped.startsWith('u') && escaped.length === 5) {
      return String.fromCharCode(Number.parseInt(escaped.substring(1), 16));
    }
    return ESCAPES[escaped] ?? escaped;
  });
}
