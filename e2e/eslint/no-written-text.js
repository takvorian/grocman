/**
 * Q-QA-5: refuses a text written out where a text of the page is expected (accessible names, texts, labels, titles).
 * Written is every string, template or regular expression with letters, also inside an array, a concatenation, a
 * condition, `new RegExp(…)` or a method call on it, and behind a constant of the same file. A constant that is
 * composed with a value (`Lentils ${mark}`) is data of the test's own and accepted.
 * The arguments that a helper of support/ puts into the text of its key are part of the accessible name as well,
 * but often what the test itself has typed or created: refused is only one written out there, nothing but literals.
 * Such data comes from where the test made it, in a constant or a property. The array of the arguments is also found
 * behind a constant of the same file and in a condition.
 * Not seen, so reviews reject it: what arrives through a parameter, a loop, a property of an object, the result of a
 * function or another file; among the arguments of a key also a written fallback (`[name ?? 'Kilogram']`), a constant
 * that holds the text (`[label]`, which may as well be what the test has typed) and every argument of `t(key, […])`.
 */
const FIRST_ARGUMENT = new Set([
  'getByText', 'getByLabel', 'getByTitle', 'getByPlaceholder', 'getByAltText', 'selectOption',
  'toHaveText', 'toContainText', 'toHaveTitle',
  'toHaveAccessibleName', 'toHaveAccessibleDescription', 'toHaveAccessibleErrorMessage',
  'heading', 'expectPicture', 'row', 'chooseRowAction', 'openRowMenu', // of support/app.ts
  'expectChoices', 'book', // of support/booking.ts
  'create', 'createWithStock', // of support/productCreation.ts: the name of the product
  'expectSums', // of support/journalPage.ts
  'cell', 'edit', // of support/editableTable.ts: the row
  'question', // of support/importPage.ts: the record the import asks about
]);
/** The helpers of support/ that take a key, and the place of the arguments (`args`) of its text. */
const KEY_ARGUMENTS = { field: 2, button: 2, dialog: 1, region: 1, input: 1, effects: 1 };
/** The helpers of support/ that take texts of the page, or a list of them, in another place than the first. */
const TEXTS_AT = {
  expectFact: 1, // of support/app.ts: what the page says as this label
  expectPlanned: 2, // of support/entryTable.ts
  createWithStock: 1, // of support/productCreation.ts: what the confirmation names
};
/** Options whose value is a text of the page, by the methods that take them. */
const OPTIONS = {
  getByRole: ['name', 'description'],
  filter: ['hasText', 'hasNotText'],
  locator: ['hasText', 'hasNotText'],
  selectOption: ['label'],
  expectRow: ['key', 'states'], // of support/journalPage.ts: the key of the booking, the states of its product
  expectRows: ['key', 'states'],
};
const TEXT_ATTRIBUTES = new Set(['aria-label', 'aria-description', 'aria-roledescription', 'aria-valuetext',
  'aria-placeholder', 'title', 'placeholder', 'alt']);
const LETTER = /\p{L}/u;

const nameOf = (node, computed) => (node.type === 'Identifier' && !computed ? node.name
  : node.type === 'Literal' ? String(node.value) : undefined);

/** The expression without type assertions around it. */
function bare(node) {
  return ['TSAsExpression', 'TSSatisfiesExpression', 'TSNonNullExpression', 'TSTypeAssertion'].includes(node.type)
    ? bare(node.expression) : node;
}

/** The parts an expression is composed of; `undefined` when it is not one of the forms this rule looks into. */
function partsOf(node) {
  switch (node.type) {
    case 'ArrayExpression': return node.elements.filter((element) => element !== null);
    case 'BinaryExpression': return [node.left, node.right];
    case 'LogicalExpression': return [node.left, node.right];
    case 'ConditionalExpression': return [node.consequent, node.alternate];
    case 'TemplateLiteral': return node.expressions;
    case 'SpreadElement': return [node.argument];
    case 'NewExpression': return node.arguments;
    case 'CallExpression':
      if (node.callee.type === 'MemberExpression') {
        return [node.callee.object]; // ['a', 'b'].join(' '), 'a'.concat(…)
      }
      return nameOf(node.callee) === 'RegExp' ? node.arguments : undefined;
    default: return undefined;
  }
}

function hasLetters(node) {
  if (node.type === 'Literal') {
    return LETTER.test(node.regex?.pattern ?? (typeof node.value === 'string' ? node.value : ''));
  }
  return node.type === 'TemplateLiteral' && node.quasis.some(({ value }) => LETTER.test(value.raw));
}

/** What `'Lentils '.concat(mark)` adds: a value makes it data of the test's own, as in a template. */
function concatenatedTo(node) {
  return node.type === 'CallExpression' && node.callee.type === 'MemberExpression'
    && nameOf(node.callee.property, node.callee.computed) === 'concat' ? node.arguments : [];
}

/** Whether nothing but literals makes up the expression. */
function isConstant(expression) {
  const node = bare(expression);
  return node.type === 'Literal'
    || ((partsOf(node)?.every(isConstant) ?? false) && concatenatedTo(node).every(isConstant));
}

export default {
  meta: {
    type: 'problem',
    schema: [],
    messages: {
      text: 'Q-QA-5: name the text by its key, t(\'web.…\'); a test contains no text of the application.',
      argument: 'Q-QA-5: an argument is a text of the application by its key, t(\'web.…\'), or data of the test: '
        + 'name what the test has typed or created by its constant or property.',
      snapshot: 'Q-QA-5: an aria snapshot is made of texts of the application; check the elements by role and key.',
    },
  },
  create(context) {
    /** The value of a `const` of this file. */
    function constantBehind(identifier) {
      for (let scope = context.sourceCode.getScope(identifier); scope !== null; scope = scope.upper) {
        const variable = scope.set.get(identifier.name);
        if (variable !== undefined) {
          const [definition] = variable.defs;
          return definition?.type === 'Variable' && definition.parent.kind === 'const'
            && definition.node.id.type === 'Identifier' ? definition.node.init ?? undefined : undefined;
        }
      }
      return undefined;
    }

    function isWritten(expression) {
      const node = bare(expression);
      if (node.type === 'Identifier') {
        const value = constantBehind(node);
        return value !== undefined && isConstant(value) && isWritten(value);
      }
      return hasLetters(node) || (partsOf(node)?.some(isWritten) ?? false);
    }

    function check(expression) {
      if (isWritten(expression)) {
        context.report({ node: expression, messageId: 'text' });
      }
    }

    function checkKeyArguments(expression) {
      const node = bare(expression);
      if (node.type === 'ArrayExpression') {
        partsOf(node).filter((element) => isConstant(element) && isWritten(element))
          .forEach((element) => { context.report({ node: element, messageId: 'argument' }); });
      } else if (node.type === 'ConditionalExpression' || node.type === 'LogicalExpression') {
        partsOf(node).forEach(checkKeyArguments);
      } else if (node.type === 'Identifier') {
        const value = constantBehind(node);
        if (value !== undefined) {
          checkKeyArguments(value);
        }
      }
    }

    function checkOptions(expression, names) {
      const node = bare(expression);
      if (node.type === 'ArrayExpression') {
        partsOf(node).forEach((element) => checkOptions(element, names));
      } else if (node.type === 'ObjectExpression') {
        node.properties
          .filter((property) => property.type === 'Property' && names.includes(nameOf(property.key, property.computed)))
          .forEach((property) => check(property.value));
      }
    }

    return {
      CallExpression(node) {
        if (node.callee.type !== 'MemberExpression') {
          return;
        }
        const method = nameOf(node.callee.property, node.callee.computed);
        const [first, second] = node.arguments;
        if (method === 'toMatchAriaSnapshot') {
          context.report({ node, messageId: 'snapshot' });
        }
        if (first === undefined) {
          return;
        }
        if (FIRST_ARGUMENT.has(method)) {
          check(first);
        }
        const texts = Object.hasOwn(TEXTS_AT, method) ? node.arguments[TEXTS_AT[method]] : undefined;
        if (texts !== undefined) {
          check(texts);
        }
        if (Object.hasOwn(OPTIONS, method)) {
          node.arguments.forEach((argument) => checkOptions(argument, OPTIONS[method]));
        }
        const keyArguments = Object.hasOwn(KEY_ARGUMENTS, method) ? node.arguments[KEY_ARGUMENTS[method]] : undefined;
        if (keyArguments !== undefined) {
          checkKeyArguments(keyArguments);
        }
        if (method === 'toHaveAttribute' && second !== undefined && TEXT_ATTRIBUTES.has(nameOf(bare(first)))) {
          check(second);
        }
      },
    };
  },
};
