package de.tiktak.grocman.importing.domain;

import java.util.List;
import org.springframework.stereotype.Component;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/** The arguments of a message as they are stored: a JSON list. */
@Component
class MessageArguments {

    private static final TypeReference<List<ImportArgument>> LIST = new TypeReference<>() {
    };

    private final JsonMapper json;

    MessageArguments(JsonMapper json) {
        this.json = json;
    }

    String write(List<ImportArgument> arguments) {
        return json.writeValueAsString(arguments);
    }

    List<ImportArgument> read(String stored) {
        return json.readValue(stored, LIST);
    }
}
