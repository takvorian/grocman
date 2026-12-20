package de.tiktak.grocman.settings.api;

import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ValueDeserializer;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;
import tools.jackson.databind.util.AccessPattern;

/**
 * Reads a free JSON value exactly: every number as {@code BigInteger} or {@code BigDecimal} from its text (never
 * through {@code double}, so {@code 1e400} stays {@code 1E+400} and {@code 0.10000000000000000000001} keeps its digits).
 * A repeated property name never gets here: the API mapper's parser refuses it (400 {@code MALFORMED_REQUEST}). JSON
 * {@code null} becomes a {@code NullNode}, a missing property {@code null}, so that callers can tell the two apart.
 */
class ExactJsonDeserializer extends ValueDeserializer<JsonNode> {

    @Override
    public JsonNode deserialize(JsonParser parser, DeserializationContext context) {
        return read(parser, context, context.getNodeFactory());
    }

    private JsonNode read(JsonParser parser, DeserializationContext context, JsonNodeFactory nodes) {
        JsonToken token = parser.currentToken();
        return switch (token) {
            case START_OBJECT -> readObject(parser, context, nodes);
            case START_ARRAY -> readArray(parser, context, nodes);
            case VALUE_STRING -> nodes.stringNode(parser.getString());
            case VALUE_NUMBER_INT -> nodes.numberNode(parser.getBigIntegerValue());
            case VALUE_NUMBER_FLOAT -> nodes.numberNode(parser.getDecimalValue());
            case VALUE_TRUE -> nodes.booleanNode(true);
            case VALUE_FALSE -> nodes.booleanNode(false);
            case VALUE_NULL -> nodes.nullNode();
            default -> context.reportInputMismatch(this, "Unexpected JSON token %s", token);
        };
    }

    private ObjectNode readObject(JsonParser parser, DeserializationContext context, JsonNodeFactory nodes) {
        ObjectNode object = nodes.objectNode();
        while (parser.nextToken() == JsonToken.PROPERTY_NAME) {
            String name = parser.currentName();
            parser.nextToken();
            object.set(name, read(parser, context, nodes));
        }
        return object;
    }

    private ArrayNode readArray(JsonParser parser, DeserializationContext context, JsonNodeFactory nodes) {
        ArrayNode array = nodes.arrayNode();
        while (parser.nextToken() != JsonToken.END_ARRAY) {
            array.add(read(parser, context, nodes));
        }
        return array;
    }

    /** JSON {@code null}: a {@code NullNode}, not Java {@code null}. */
    @Override
    public JsonNode getNullValue(DeserializationContext context) {
        return context.getNodeFactory().nullNode();
    }

    /** Property missing: Java {@code null}. */
    @Override
    public Object getAbsentValue(DeserializationContext context) {
        return null;
    }

    @Override
    public AccessPattern getNullAccessPattern() {
        return AccessPattern.CONSTANT;
    }
}
