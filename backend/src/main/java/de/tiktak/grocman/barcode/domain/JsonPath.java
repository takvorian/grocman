package de.tiktak.grocman.barcode.domain;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JsonNode;

/**
 * The part of JSONPath a field of a lookup answer needs (FM-BC-6), leading to one value:
 * <ul>
 *   <li>{@code $.product.name} or {@code $['product']['name']}: a property;</li>
 *   <li>{@code $.items[0]}: an element by position;</li>
 *   <li>{@code $.values[?(@.number=='208')].value}: the first element whose property has this value.</li>
 * </ul>
 * Without wildcards, recursive descent, scripts and regular expressions of the full language: they lead to several
 * values, and an expression typed by a user must not be able to keep the server busy.
 */
final class JsonPath {

    static final int MAX_LENGTH = 300;
    private static final String NAME = "[\\p{L}\\p{N}_$-]+";
    private static final Pattern STEP = Pattern.compile("\\.(?<name>" + NAME + ")"
            + "|\\['(?<quoted>[^']+)'\\]"
            + "|\\[(?<index>\\d{1,6})\\]"
            + "|\\[\\?\\(@\\.(?<property>" + NAME + ")\\s*==\\s*"
            + "(?:'(?<text>[^']*)'|(?<number>-?\\d+(?:\\.\\d+)?))\\)\\]");

    private final List<Function<JsonNode, @Nullable JsonNode>> steps;

    private JsonPath(List<Function<JsonNode, @Nullable JsonNode>> steps) {
        this.steps = steps;
    }

    /** The path, or empty when {@code text} is none. */
    static Optional<JsonPath> parse(String text) {
        String path = text.strip();
        if (!path.startsWith("$") || path.length() > MAX_LENGTH) {
            return Optional.empty();
        }
        List<Function<JsonNode, @Nullable JsonNode>> steps = new ArrayList<>();
        Matcher step = STEP.matcher(path);
        int position = 1;
        while (position < path.length()) {
            if (!step.region(position, path.length()).lookingAt()) {
                return Optional.empty();
            }
            steps.add(step(step));
            position = step.end();
        }
        return Optional.of(new JsonPath(steps));
    }

    private static Function<JsonNode, @Nullable JsonNode> step(Matcher step) {
        String name = step.group("name") != null ? step.group("name") : step.group("quoted");
        if (name != null) {
            return node -> node.get(name);
        }
        if (step.group("index") != null) {
            int index = Integer.parseInt(step.group("index"));
            return node -> node.get(index);
        }
        String property = step.group("property");
        String expected = step.group("text") != null ? step.group("text") : step.group("number");
        return node -> firstWith(node, property, expected);
    }

    private static @Nullable JsonNode firstWith(JsonNode array, String property, String expected) {
        for (JsonNode element : array) {
            JsonNode value = element.get(property);
            if (value != null && value.isValueNode() && value.asString().equals(expected)) {
                return element;
            }
        }
        return null;
    }

    /** The node the path leads to; empty when a step leads nowhere or to {@code null}. */
    Optional<JsonNode> find(JsonNode root) {
        JsonNode current = root;
        for (Function<JsonNode, @Nullable JsonNode> step : steps) {
            current = step.apply(current);
            if (current == null) {
                return Optional.empty();
            }
        }
        return current.isNull() ? Optional.empty() : Optional.of(current);
    }
}
