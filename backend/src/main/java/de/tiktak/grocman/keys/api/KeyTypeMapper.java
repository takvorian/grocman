package de.tiktak.grocman.keys.api;

import de.tiktak.grocman.keys.domain.KeyTypeChange;
import de.tiktak.grocman.keys.domain.KeyTypeDraft;
import de.tiktak.grocman.keys.domain.KeyTypeView;
import org.springframework.stereotype.Component;

/** Maps key type requests and views; booking types in their declaration order. */
@Component
public class KeyTypeMapper {

    public KeyTypeResponse toResponse(KeyTypeView view) {
        return new KeyTypeResponse(view.id(), view.version(), view.name(), view.usage(), view.system(),
                view.required(), view.bookingTypes().stream().sorted().toList(), view.keyCount());
    }

    public KeyTypeDraft toDraft(KeyTypeCreateRequest request) {
        return new KeyTypeDraft(request.name(), request.usage(), request.required(), request.bookingTypes());
    }

    public KeyTypeChange toChange(KeyTypeUpdateRequest request) {
        return new KeyTypeChange(request.name(), request.required(), request.bookingTypes());
    }
}
