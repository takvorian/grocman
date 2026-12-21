import { readFile } from 'node:fs/promises';
import ts from 'typescript';
import type { Plugin } from 'vite';

/**
 * M1-W0 (1): the generated SDK (src/api/generated/sdk.gen.ts) is one module with one function per API operation. A
 * bundler never splits a module, so every operation used by any page would land in the chunk that loads first (the
 * entry, because the shell signs in). The generator has no option for one file per operation or tag, so the build
 * splits the module itself: sdk.gen.ts becomes a list of re-exports, each operation a module of its own
 * (`sdk.gen.ts?operation=<name>`) holding the operation and the file's imports. `api.someOperation` then ends up in
 * the chunk of the page that uses it. Only for the build; the dev server and the tests use the file as it is.
 */
export const SDK_MODULE = /[\\/]src[\\/]api[\\/]generated[\\/]sdk\.gen\.ts$/;
const OPERATION_QUERY = '?operation=';

interface SdkModule {
  /** The statements every operation needs (imports, types), as source text. */
  shared: string;
  /** The source text of each exported operation, by name. */
  operations: Map<string, string>;
}

function exportedConstant(statement: ts.Statement): string | undefined {
  if (!ts.isVariableStatement(statement)
    || !statement.modifiers?.some((modifier) => modifier.kind === ts.SyntaxKind.ExportKeyword)) {
    return undefined;
  }
  const [declaration, ...more] = statement.declarationList.declarations;
  if (declaration === undefined || more.length > 0 || !ts.isIdentifier(declaration.name)) {
    throw new Error(`sdk.gen.ts: unexpected export ${statement.getText().slice(0, 80)}`);
  }
  return declaration.name.text;
}

function isTypeOnly(statement: ts.Statement): boolean {
  return ts.isTypeAliasDeclaration(statement) || ts.isInterfaceDeclaration(statement);
}

/** Splits the generated SDK into the shared statements and one piece per exported operation. */
export function splitSdk(code: string): SdkModule {
  const source = ts.createSourceFile('sdk.gen.ts', code, ts.ScriptTarget.Latest, true);
  const shared: string[] = [];
  const operations = new Map<string, string>();
  for (const statement of source.statements) {
    const text = code.slice(statement.getFullStart(), statement.getEnd());
    const name = exportedConstant(statement);
    if (name !== undefined) {
      operations.set(name, text);
    } else if (ts.isImportDeclaration(statement) || isTypeOnly(statement)) {
      shared.push(text);
    } else {
      // Anything else (a function, a class, code with effects) might be needed by every operation: fail loudly.
      throw new Error(`sdk.gen.ts: unexpected statement ${statement.getText().slice(0, 80)}`);
    }
  }
  if (operations.size === 0) {
    throw new Error('sdk.gen.ts: no operations found');
  }
  return { shared: shared.join('\n'), operations };
}

/** The module that replaces sdk.gen.ts: one re-export per operation. */
export function reexports(file: string, sdk: SdkModule): string {
  const base = `./${file.split(/[\\/]/).pop() as string}`;
  return [...sdk.operations.keys()]
    .map((name) => `export { ${name} } from ${JSON.stringify(`${base}${OPERATION_QUERY}${name}`)};`).join('\n');
}

/** The module of one operation, as JavaScript. */
export function operationModule(sdk: SdkModule, name: string): string {
  const operation = sdk.operations.get(name);
  if (operation === undefined) {
    throw new Error(`sdk.gen.ts: no operation ${name}`);
  }
  return ts.transpileModule(`${sdk.shared}\n${operation}\n`, {
    compilerOptions: { module: ts.ModuleKind.ESNext, target: ts.ScriptTarget.ES2022 },
  }).outputText;
}

export function apiOperationModules(): Plugin {
  return {
    name: 'grocman:api-operation-modules',
    apply: 'build',
    enforce: 'pre',
    async load(id) {
      const [file, name] = id.split(OPERATION_QUERY);
      if (name === undefined || file === undefined || !SDK_MODULE.test(file)) {
        return null;
      }
      return operationModule(splitSdk(await readFile(file, 'utf8')), name);
    },
    transform(code, id) {
      return SDK_MODULE.test(id) ? { code: reexports(id, splitSdk(code)), map: null } : null;
    },
  };
}
