import { existsSync, readdirSync, readFileSync } from 'node:fs';
import { dirname, join, relative, resolve } from 'node:path';
import ts from 'typescript';
import { parse } from 'vue/compiler-sfc';

/** The source of the web app (tests run in web/). Paths below are relative to it, with `/`. */
export const SOURCE = resolve(process.cwd(), 'src');
const EXCLUDED = [/\.spec\.ts$/, /^test\//, /^api\/generated\//];
/** The parts of the template AST of vue/compiler-sfc read here (node types of @vue/compiler-core). */
interface TemplateNode {
  type: number;
  content?: { content?: string } | string;
  props?: { type: number; exp?: { content?: string } }[];
  children?: TemplateNode[];
}

const ELEMENT = 1;
const INTERPOLATION = 5;
const DIRECTIVE = 7;

/** The application's own source files (no tests, no test support, no generated client). */
export function sourceFiles(): string[] {
  return readdirSync(SOURCE, { recursive: true }).map(String)
    .map((file) => file.replaceAll('\\', '/'))
    .filter((file) => /\.(ts|vue)$/.test(file) && !EXCLUDED.some((pattern) => pattern.test(file)));
}

export function readSource(file: string): string {
  return readFileSync(join(SOURCE, file), 'utf8');
}

/** The string literals of TypeScript code; comments are not code, so a key in a comment is not found. */
export function stringLiterals(code: string): string[] {
  const found: string[] = [];
  const visit = (node: ts.Node): void => {
    if (ts.isStringLiteral(node) || ts.isNoSubstitutionTemplateLiteral(node)) {
      found.push(node.text);
    }
    ts.forEachChild(node, visit);
  };
  visit(ts.createSourceFile('source.ts', code, ts.ScriptTarget.Latest, true));
  return found;
}

function templateExpressions(nodes: readonly TemplateNode[]): string[] {
  return nodes.flatMap((node): string[] => {
    if (node.type === INTERPOLATION) {
      return typeof node.content === 'object' && node.content.content !== undefined ? [node.content.content] : [];
    }
    if (node.type !== ELEMENT) {
      return []; // text and comments
    }
    const bound = (node.props ?? []).flatMap((prop) => (prop.type === DIRECTIVE && prop.exp?.content !== undefined
      ? [prop.exp.content] : []));
    return [...bound, ...templateExpressions(node.children ?? [])];
  });
}

/** The code of a source file: the file itself, or the scripts and template expressions of a component. */
export function codeOf(file: string): string[] {
  const content = readSource(file);
  if (!file.endsWith('.vue')) {
    return [content];
  }
  const { descriptor } = parse(content, { filename: file });
  const scripts = [descriptor.script, descriptor.scriptSetup].flatMap((block) => (block === null ? [] : [block.content]));
  const template = (descriptor.template?.ast?.children ?? []) as unknown as TemplateNode[];
  const expressions = templateExpressions(template).map((expression) => `(${expression});`);
  return [...scripts, ...expressions];
}

/** The modules a file imports statically (`import … from`, `export … from`), as source paths. */
export function staticImports(file: string): string[] {
  const imports: string[] = [];
  for (const code of codeOf(file)) {
    const source = ts.createSourceFile('source.ts', code, ts.ScriptTarget.Latest, true);
    for (const statement of source.statements) {
      if ((ts.isImportDeclaration(statement) || ts.isExportDeclaration(statement))
        && statement.moduleSpecifier !== undefined && ts.isStringLiteral(statement.moduleSpecifier)) {
        const resolved = resolveImport(file, statement.moduleSpecifier.text);
        if (resolved !== undefined) {
          imports.push(resolved);
        }
      }
    }
  }
  return imports;
}

function resolveImport(from: string, specifier: string): string | undefined {
  let base: string;
  if (specifier.startsWith('@/')) {
    base = join(SOURCE, specifier.substring(2));
  } else if (specifier.startsWith('.')) {
    base = resolve(SOURCE, dirname(from), specifier);
  } else {
    return undefined; // a package
  }
  const candidate = [base, `${base}.ts`, join(base, 'index.ts')].find((path) => /\.(ts|vue)$/.test(path)
    && existsSync(path));
  return candidate === undefined ? undefined : relative(SOURCE, candidate).replaceAll('\\', '/');
}

/** A file and every file it imports statically, transitively (dynamic `import()` is a separate page). */
export function staticClosure(roots: readonly string[]): string[] {
  const seen = new Set<string>();
  const pending = [...roots];
  while (pending.length > 0) {
    const file = pending.pop() as string;
    if (!seen.has(file)) {
      seen.add(file);
      pending.push(...staticImports(file));
    }
  }
  return [...seen].sort();
}

/** The route records of the route table with `meta.public: true`: their own code and their page component. */
export function publicRoutes(): { code: string; component: string }[] {
  const table = ts.createSourceFile('routes.ts', readSource('app/router/routes.ts'), ts.ScriptTarget.Latest, true);
  const found: { code: string; component: string }[] = [];
  const visit = (node: ts.Node): void => {
    if (ts.isObjectLiteralExpression(node) && isPublic(node)) {
      const component = /import\(\s*'([^']+)'\s*\)/.exec(node.getText())?.[1];
      const resolved = component === undefined ? undefined : resolveImport('app/router/routes.ts', component);
      if (resolved !== undefined) {
        found.push({ code: node.getText(), component: resolved });
      }
    }
    ts.forEachChild(node, visit);
  };
  visit(table);
  return found;
}

function isPublic(route: ts.ObjectLiteralExpression): boolean {
  return route.properties.some((property) => ts.isPropertyAssignment(property) && property.name.getText() === 'meta'
    && ts.isObjectLiteralExpression(property.initializer) && property.initializer.properties.some((entry) =>
      ts.isPropertyAssignment(entry) && entry.name.getText() === 'public'
      && entry.initializer.kind === ts.SyntaxKind.TrueKeyword));
}
