package de.tiktak.grocman.importing.domain;

import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.springframework.web.util.HtmlUtils;

/**
 * Turns the HTML of Grocy's descriptions into plain text (FM-IMP-3): paragraphs, line breaks and list items become
 * lines, character references are decoded, everything else is dropped. The result is text, never HTML again: a decoded
 * {@code &lt;b&gt;} stays the characters {@code <b>}. A text without any tag keeps its own lines.
 */
final class HtmlText {

    /** Elements whose content is no text. */
    private static final Set<String> WITHOUT_TEXT = Set.of("script", "style", "head", "template");
    private static final Set<String> LINES = Set.of("address", "article", "aside", "blockquote", "br", "dd", "div",
            "dl", "dt", "figcaption", "figure", "footer", "h1", "h2", "h3", "h4", "h5", "h6", "header", "hr", "li",
            "main", "nav", "ol", "p", "pre", "section", "table", "tr", "ul");
    private static final Set<String> CELLS = Set.of("td", "th");
    private static final Pattern NAME = Pattern.compile("/?([a-zA-Z][a-zA-Z0-9]*)");
    private static final Pattern REFERENCE = Pattern.compile(
            "&(?:#([0-9]{1,7})|#[xX]([0-9a-fA-F]{1,6})|[a-zA-Z][a-zA-Z0-9]{1,31});");
    private static final Pattern WHITE_SPACE = Pattern.compile("[ \\t\\r\\n\\f]+");
    private static final Pattern LINE_END = Pattern.compile("\\R");
    private static final String COMMENT = "<!--";
    private static final String COMMENT_END = "-->";
    /** Longest tag whose quotes are looked at; a longer one (a picture in the text) ends with the next {@code >}. */
    private static final int MAX_QUOTED_TAG = 10_000;
    private static final int HEXADECIMAL = 16;
    private static final int REPLACEMENT = 0xFFFD;

    private final String html;
    private final StringBuilder text = new StringBuilder();
    private int position;

    private HtmlText(String html) {
        this.html = html;
    }

    static String plain(String html) {
        return new HtmlText(html).convert();
    }

    private String convert() {
        boolean anyTag = false;
        int lastEnd = html.lastIndexOf('>');
        while (position < html.length()) {
            int tag = html.indexOf('<', position);
            if (tag < 0 || tag > lastEnd) {
                break;
            }
            if (isTag(tag)) {
                addText(tag);
                skipTag(tag);
                anyTag = true;
            } else {
                addText(tag + 1); // "a < b"
            }
        }
        if (!anyTag) {
            return decoded(html);
        }
        addText(html.length());
        return LINE_END.splitAsStream(text).map(String::strip).filter(line -> !line.isEmpty())
                .collect(Collectors.joining("\n"));
    }

    private boolean isTag(int start) {
        return start + 1 < html.length() && (html.startsWith("<!", start) || html.startsWith("<?", start)
                || NAME.matcher(html).region(start + 1, html.length()).lookingAt());
    }

    private void addText(int end) {
        text.append(decoded(WHITE_SPACE.matcher(html.substring(position, end)).replaceAll(" ")));
        position = end;
    }

    private void skipTag(int start) {
        if (html.startsWith(COMMENT, start)) {
            int end = html.indexOf(COMMENT_END, start + COMMENT.length());
            position = end < 0 ? html.length() : end + COMMENT_END.length();
            return;
        }
        position = endOfTag(start);
        Matcher named = NAME.matcher(html).region(start + 1, html.length());
        if (!named.lookingAt()) {
            return;
        }
        String name = named.group(1).toLowerCase(Locale.ROOT);
        boolean isEnd = html.charAt(start + 1) == '/';
        if (LINES.contains(name)) {
            text.append('\n');
        } else if (CELLS.contains(name) && !isEnd) {
            text.append(' ');
        } else if (WITHOUT_TEXT.contains(name) && !isEnd) {
            skipContent(name);
        }
    }

    /** Behind the {@code >} that ends the tag; one inside quotes does not, unless the quotes never end. */
    private int endOfTag(int start) {
        char quote = 0;
        int limit = Math.min(html.length(), start + MAX_QUOTED_TAG);
        for (int index = start; index < limit; index++) {
            char character = html.charAt(index);
            if (quote != 0) {
                quote = character == quote ? 0 : quote;
            } else if (character == '"' || character == '\'') {
                quote = character;
            } else if (character == '>') {
                return index + 1;
            }
        }
        return html.indexOf('>', start) + 1;
    }

    /** Up to the end tag; without one there is nothing but the content that is no text. */
    private void skipContent(String name) {
        Matcher end = Pattern.compile("</" + name, Pattern.CASE_INSENSITIVE).matcher(html);
        int close = end.find(position) ? html.indexOf('>', end.end()) : -1;
        position = close < 0 ? html.length() : close + 1;
    }

    private static String decoded(String part) {
        return REFERENCE.matcher(part).replaceAll(found -> Matcher.quoteReplacement(decoded(found.group(),
                found.group(1), found.group(2)))).replace('\u00A0', ' ');
    }

    private static String decoded(String reference, String decimal, String hexadecimal) {
        if (decimal == null && hexadecimal == null) {
            return "&apos;".equals(reference) ? "'" : HtmlUtils.htmlUnescape(reference);
        }
        int point = decimal == null ? Integer.parseInt(hexadecimal, HEXADECIMAL) : Integer.parseInt(decimal);
        boolean character = point > 0 && Character.isValidCodePoint(point)
                && (point < Character.MIN_SURROGATE || point > Character.MAX_SURROGATE);
        return Character.toString(character ? point : REPLACEMENT);
    }
}
