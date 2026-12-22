/**
 * Q-I18N-8, D10: the ESLint rules of the web app that ESLint and eslint-plugin-vue do not have. Tested by
 * grocman-plugin.spec.ts with fixture snippets.
 */

/** A string is text when it contains a letter of any script. */
const LETTER = /\p{L}/u;
const SVG_NAMESPACE = 'http://www.w3.org/2000/svg';

/**
 * Attributes whose values are technical, never shown to the user: names, references, tokens. Everything else
 * (`label`, `title`, `placeholder`, `alt`, `aria-label`, `header`, `tooltip`, …) is text and must come from `t()`.
 * The last group are the enum-like props of the UI kit's own components (src/shared/ui).
 */
const TECHNICAL_ATTRIBUTES = new Set([
  'class', 'style', 'key', 'ref', 'name', 'type', 'for', 'role', 'href', 'to', 'src', 'lang', 'dir', 'tabindex',
  'autocomplete', 'autocapitalize', 'spellcheck', 'inputmode', 'enterkeyhint', 'target', 'rel', 'method', 'slot',
  'active-class', 'exact-active-class', 'xmlns', 'focusable', 'width', 'height', 'scope', 'is',
  'aria-current', 'aria-haspopup', 'aria-hidden', 'aria-live', 'aria-modal', 'aria-controls', 'aria-labelledby',
  'aria-describedby', 'aria-expanded', 'aria-checked', 'aria-pressed', 'aria-selected', 'aria-invalid',
  'aria-required', 'aria-atomic', 'aria-busy', 'aria-orientation',
  'variant', 'tone', 'icon', 'size', 'politeness',
]);
/**
 * N8: `value` is a technical value (an option's or a choice's code), except on the elements that show it as their
 * text: buttons and inputs, unless the input is a checkbox, radio button or hidden.
 */
const VALUE_ATTRIBUTE = 'value';
const VALUE_SHOWN_BY = new Set(['input', 'button']);
const INPUT_TYPES_HIDING_VALUE = new Set(['checkbox', 'radio', 'hidden']);

function showsValue(element) {
  if (!VALUE_SHOWN_BY.has(element.rawName.toLowerCase())) {
    return false;
  }
  const type = element.startTag.attributes.find((attribute) => !attribute.directive && attribute.key.name === 'type');
  return !INPUT_TYPES_HIDING_VALUE.has(type?.value?.value.toLowerCase() ?? '');
}

/** Ids and references to ids (`id`, `input-id`, `title-id`) and data attributes are technical as well. */
const TECHNICAL_ATTRIBUTE = /^(id|.+-id|data-.+)$/;

/** The text functions: their first argument is a key. */
const TEXT_FUNCTIONS = new Set(['t', '$t']);
/** Functions whose arguments are keys or key parts: textKey('web.…'), enumKey('Permission', value). */
const KEY_FUNCTIONS = new Set(['textKey', 'enumKey']);
/** Event names are technical: emit('navigate'). */
const EVENT_FUNCTIONS = new Set(['emit', '$emit']);
/** Functions of the form building block whose first argument is a field path: bind('lines[2].amount'). */
const PATH_FUNCTIONS = new Set(['bind', 'idOf', 'errorsOf', 'rows']);
/**
 * A field path: identifier segments joined by dots, each with optional indexes `[n]` (`[]` where a template literal
 * puts the index: `lines[${index}].amount`). Anything else (a space, a sentence) is text, even inside bind().
 */
const FIELD_PATH = /^[A-Za-z_$][\w$]*(\[\d*\])*(\.[A-Za-z_$][\w$]*(\[\d*\])*)*$/;
/** A literal compared with something is not shown: `kind === 'group'`. */
const COMPARISONS = new Set(['===', '!==', '==', '!=', 'in', 'instanceof']);

function hyphenate(name) {
  return name.replace(/([a-z0-9])([A-Z])/g, '$1-$2').toLowerCase();
}

function isTechnicalAttribute(name, extra, element) {
  const attribute = hyphenate(name);
  if (attribute === VALUE_ATTRIBUTE) {
    return !showsValue(element);
  }
  return TECHNICAL_ATTRIBUTES.has(attribute) || TECHNICAL_ATTRIBUTE.test(attribute) || extra.has(attribute);
}

function calleeName(callee) {
  if (callee.type === 'Identifier') {
    return callee.name;
  }
  if (callee.type === 'MemberExpression' && !callee.computed && callee.property.type === 'Identifier') {
    return callee.property.name;
  }
  return undefined;
}

function textOf(node) {
  return node.type === 'Literal' ? (typeof node.value === 'string' ? node.value : '')
    : node.quasis.map((quasi) => quasi.value.cooked ?? '').join('');
}

/** Whether the literal is used as something other than shown text, looking up to its expression container. */
function isTechnicalUse(node, extra) {
  let child = node;
  let parent = node.parent;
  while (parent !== null && parent !== undefined && parent.type !== 'VExpressionContainer') {
    if (parent.type === 'CallExpression' && parent.arguments.includes(child)) {
      const name = calleeName(parent.callee);
      const first = parent.arguments[0] === child;
      if (KEY_FUNCTIONS.has(name) || (first && (TEXT_FUNCTIONS.has(name) || EVENT_FUNCTIONS.has(name)))) {
        return true;
      }
      if (first && PATH_FUNCTIONS.has(name) && FIELD_PATH.test(textOf(child))) {
        return true;
      }
    }
    if (parent.type === 'BinaryExpression' && COMPARISONS.has(parent.operator)) {
      return true;
    }
    if ((parent.type === 'Property' && parent.key === child) || (parent.type === 'MemberExpression'
      && parent.property === child)) {
      return true;
    }
    child = parent;
    parent = parent.parent;
  }
  const directive = parent?.parent;
  if (directive?.type !== 'VAttribute' || !directive.directive) {
    return false;
  }
  const { name, argument } = directive.key;
  return name.name === 'bind' && argument?.type === 'VIdentifier'
    && isTechnicalAttribute(argument.rawName, extra, directive.parent.parent);
}

const noTemplateText = {
  meta: {
    type: 'problem',
    docs: { description: 'Q-I18N-8: no literal user-facing text in templates; text comes from t().' },
    messages: {
      attribute: 'Q-I18N-8: "{{name}}" is text: bind it to t(\'…\') (technical attributes: see eslint/grocman-plugin.js).',
      expression: 'Q-I18N-8: no literal text in a template expression; use t(\'…\') with a text key.',
    },
    // `technicalAttributes`: more technical attributes for one folder (the props of OpenVue inside src/shared/ui).
    schema: [{
      type: 'object',
      properties: { technicalAttributes: { type: 'array', items: { type: 'string' } } },
      additionalProperties: false,
    }],
  },
  create(context) {
    const services = context.sourceCode.parserServices;
    if (services?.defineTemplateBodyVisitor === undefined) {
      return {};
    }
    const extra = new Set(context.options[0]?.technicalAttributes ?? []);
    const checkExpression = (node) => {
      if (LETTER.test(textOf(node)) && !isTechnicalUse(node, extra)) {
        context.report({ node, messageId: 'expression' });
      }
    };
    return services.defineTemplateBodyVisitor({
      'VAttribute[directive=false]'(node) {
        const element = node.parent.parent;
        if (node.value === null || !LETTER.test(node.value.value) || element.namespace === SVG_NAMESPACE
          || isTechnicalAttribute(node.key.rawName, extra, element)) {
          return;
        }
        context.report({ node, messageId: 'attribute', data: { name: node.key.rawName } });
      },
      'VExpressionContainer Literal': checkExpression,
      'VExpressionContainer TemplateLiteral': checkExpression,
    });
  },
};

function checkKeyCall(context, node) {
  const name = calleeName(node.callee);
  const [key] = node.arguments;
  if (name === '$t') {
    context.report({ node, messageId: 'globalT' });
    return;
  }
  if (name === 'textKey') {
    if (key?.type !== 'Literal' || typeof key.value !== 'string') {
      context.report({ node, messageId: 'textKeyLiteral' });
    }
    return;
  }
  if (!TEXT_FUNCTIONS.has(name) || node.callee.type !== 'Identifier') {
    return;
  }
  const literal = key?.type === 'Literal' && typeof key.value === 'string';
  const reference = key?.type === 'Identifier' || key?.type === 'MemberExpression';
  const keyCall = key?.type === 'CallExpression' && KEY_FUNCTIONS.has(calleeName(key.callee));
  if (!literal && !reference && !keyCall) {
    context.report({ node: key ?? node, messageId: 'literalKey' });
  }
}

const literalTextKey = {
  meta: {
    type: 'problem',
    docs: { description: 'Q-I18N-8: text keys are literals; only enumKey() builds keys.' },
    messages: {
      literalKey: 'Q-I18N-8: the key of t() is a literal (or a TextKey from textKey()/enumKey()), never computed.',
      textKeyLiteral: 'Q-I18N-8: textKey() takes a string literal.',
      globalT: 'Q-I18N-8: use t from useText() (@/shared/i18n), not $t.',
    },
    schema: [],
  },
  create(context) {
    const visitor = { CallExpression: (node) => checkKeyCall(context, node) };
    const services = context.sourceCode.parserServices;
    return services?.defineTemplateBodyVisitor === undefined
      ? visitor
      : services.defineTemplateBodyVisitor(visitor, visitor);
  },
};

export default {
  meta: { name: 'grocman' },
  rules: {
    'no-template-text': noTemplateText,
    'literal-text-key': literalTextKey,
  },
};
