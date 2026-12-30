import { readFileSync } from 'node:fs';
import { resolve } from 'node:path';
import ts from 'typescript';
import { describe, expect, it } from 'vitest';
import { codeOf, readSource, sourceFiles } from '@/test/sources';

/**
 * W00.6, API-C-4: a list sorts by what its endpoint can sort by (`x-sortable-fields` of the contract), or the click on
 * the column head is answered with 400. The lists are read from the sources: the operation a list calls with
 * `pageParams` and the literal `sortField`s of its file. A list that sorts in the browser (`pageLocally`) sends none.
 */
const CONTRACT = resolve(process.cwd(), '../backend/openapi/openapi.json');

interface Operation {
  operationId?: string;
  'x-sortable-fields'?: string[];
  parameters?: { name?: string; 'x-sortable-fields'?: string[] }[];
}

/** Lists whose endpoint is handed in from outside (`TokenSource`): every operation behind it. */
const INDIRECT: Record<string, string[]> = { 'shared/account/AccessTokens.vue': ['listOwnTokens', 'listUserTokens'] };

function sortableFields(): Map<string, string[]> {
  const { paths } = JSON.parse(readFileSync(CONTRACT, 'utf8')) as { paths: Record<string, Record<string, Operation>> };
  return new Map(Object.values(paths).flatMap((path) => Object.values(path)).flatMap((operation) => {
    const fields = operation['x-sortable-fields']
      ?? operation.parameters?.find((parameter) => parameter.name === 'sort')?.['x-sortable-fields'];
    return fields === undefined || operation.operationId === undefined ? [] : [[operation.operationId, fields] as const];
  }));
}

interface ListSource {
  sortFields: string[];
  /** Operations called with `pageParams(…)` among their arguments. */
  operations: string[];
  local: boolean;
}

/** The values an expression can have: both of a conditional one. */
function alternatives(node: ts.Expression): ts.Expression[] {
  return ts.isParenthesizedExpression(node) ? alternatives(node.expression)
    : ts.isConditionalExpression(node) ? [...alternatives(node.whenTrue), ...alternatives(node.whenFalse)] : [node];
}

/**
 * What a file says about its lists; `sortField` and the field of `defaultSort`, both literals: a field that comes from
 * elsewhere (`{ sortField }`, a variable) could not be checked and is refused. A `defaultSort` may be a choice between
 * several (`isShort ? { field: 'a' } : { field: 'b' }`): each of them counts.
 */
function readList(file: string, codes: readonly string[] = codeOf(file)): ListSource {
  const found: ListSource = { sortFields: [], operations: [], local: false };
  const defaultSorts = new Set<ts.Node>();
  const isInDefaultSort = (node: ts.Node): boolean => defaultSorts.has(node.parent);
  const visit = (node: ts.Node): void => {
    if (ts.isPropertyAssignment(node) && node.name.getText() === 'defaultSort') {
      for (const sort of alternatives(node.initializer)) {
        if (!ts.isObjectLiteralExpression(sort)) {
          throw new Error(`${file}: ${sort.getText()} is not a literal`);
        }
        defaultSorts.add(sort);
      }
    }
    if (ts.isShorthandPropertyAssignment(node) && (node.name.text === 'sortField' || node.name.text === 'defaultSort'
      || (node.name.text === 'field' && isInDefaultSort(node)))) {
      throw new Error(`${file}: { ${node.name.text} } is not a literal`);
    }
    if (ts.isPropertyAssignment(node) && (node.name.getText() === 'sortField' || (node.name.getText() === 'field'
      && isInDefaultSort(node)))) {
      expect(ts.isStringLiteral(node.initializer), `${file}: ${node.getText()} is a literal`).toBe(true);
      found.sortFields.push((node.initializer as ts.StringLiteral).text);
    }
    if (ts.isCallExpression(node)) {
      const called = node.expression.getText();
      if (called.startsWith('api.') && node.getText().includes('pageParams(')) {
        found.operations.push(called.substring('api.'.length));
      }
      found.local ||= called === 'pageLocally';
    }
    ts.forEachChild(node, visit);
  };
  codes.forEach((code) => visit(ts.createSourceFile('source.ts', code, ts.ScriptTarget.Latest, true)));
  return { ...found, operations: INDIRECT[file] ?? found.operations };
}

/** The files that call `useListView` (its own file and the comments of others only name it). */
const lists = sourceFiles().filter((file) => readSource(file).includes('useListView(') && codeOf(file).some((code) => {
  let calls = false;
  const visit = (node: ts.Node): void => {
    calls ||= ts.isCallExpression(node) && node.expression.getText() === 'useListView';
    ts.forEachChild(node, visit);
  };
  visit(ts.createSourceFile('source.ts', code, ts.ScriptTarget.Latest, true));
  return calls;
}));

describe('sort fields of the lists (W00.6, API-C-4)', () => {
  it('M1-W0b (A6) API-C-4: the lists of the features are found', () => {
    expect(lists).toEqual(expect.arrayContaining(['features/users/UserListView.vue', 'features/keys/KeysView.vue',
      'shared/account/AccessTokens.vue']));
  });

  it('M1-W0b (A6) API-C-4: a sort field that is no literal is refused, also as a shorthand property', () => {
    const list = (code: string) => () => readList('Snippet.vue', [code]);
    expect(list("columns([{ key: 'a', sortField: 'name' }]); useListView({ defaultSort: { field: 'id' } })")().sortFields)
      .toEqual(['name', 'id']);
    expect(list("useListView({ defaultSort: a ? { field: 'id' } : (b ? { field: 'name' } : { field: 'date' }) })")()
      .sortFields)
      .toEqual(['id', 'name', 'date']);
    for (const code of ["columns([{ key: 'a', sortField }])", 'useListView({ defaultSort: { field } })',
      'useListView({ defaultSort })', 'useListView({ defaultSort: order })',
        "useListView({ defaultSort: a ? { field: 'id' } : order })",
      "useListView({ defaultSort: a ? { field: 'id' } : { field: other } })",
        "columns([{ key: 'a', sortField: other }])"]) {
      expect(list(code), code).toThrow(/literal/);
    }
    expect(list('call({ field })'), 'another field').not.toThrow();
  });

  it.each(lists)('M1-W0b (A6) W00.6, API-C-4: %s sorts only by fields its endpoint can sort by', (file) => {
    const { sortFields, operations, local } = readList(file);
    if (local) {
      expect(operations, 'a list is paged by the server or in the browser, not both').toEqual([]);
      return;
    }
    expect(operations, 'the operation of the list is found').not.toEqual([]);
    expect(sortFields).not.toEqual([]);
    const contract = sortableFields();
    for (const operation of operations) {
      expect(contract.get(operation), `${operation} names its sortable fields`).toEqual(expect.arrayContaining(sortFields));
    }
  });
});
