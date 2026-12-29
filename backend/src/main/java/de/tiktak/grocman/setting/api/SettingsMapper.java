package de.tiktak.grocman.setting.api;

import de.tiktak.grocman.setting.domain.SettingChange;
import de.tiktak.grocman.setting.domain.SettingState;
import de.tiktak.grocman.setting.domain.ViewState;
import java.util.List;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

/**
 * Maps settings between API and domain. JSON values become their Java form without any coercion: strings, booleans,
 * integers ({@code BigInteger}), other numbers ({@code BigDecimal}), arrays (lists); an object stays a
 * {@code JsonNode}, which no setting accepts.
 */
@Component
public class SettingsMapper {

    public SettingResponse toResponse(SettingState state) {
        return new SettingResponse(state.key(), state.type(), state.value(), state.defaultValue(),
                state.allowedValues().isEmpty() ? null : state.allowedValues(), state.enumName(), state.secret(),
                state.stored(), state.version(), state.changeable(),
                state.destinationKeys().isEmpty() ? null : state.destinationKeys());
    }

    public ViewStateResponse toViewResponse(ViewState state) {
        return new ViewStateResponse(state.viewKey(), state.content(), state.version());
    }

    public List<SettingResponse> toResponses(List<SettingState> states) {
        return states.stream().map(this::toResponse).toList();
    }

    public List<SettingChange> toChanges(SettingsUpdateRequest request) {
        return request.settings().stream().map(SettingsMapper::toChange).toList();
    }

    private static SettingChange toChange(SettingChangeRequest request) {
        JsonNode value = request.value();
        return new SettingChange(request.key(), value != null, value == null ? null : javaValue(value),
                request.version());
    }

    private static Object javaValue(JsonNode node) {
        if (node.isNull()) {
            return null;
        }
        if (node.isString()) {
            return node.stringValue();
        }
        if (node.isBoolean()) {
            return node.booleanValue();
        }
        if (node.isIntegralNumber()) {
            return node.bigIntegerValue();
        }
        if (node.isNumber()) {
            return node.decimalValue();
        }
        if (node.isArray()) {
            return node.values().stream().map(SettingsMapper::javaValue).toList();
        }
        return node;
    }
}
