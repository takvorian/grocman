package de.tiktak.grocman.key.api;

import de.tiktak.grocman.common.api.Ref;
import de.tiktak.grocman.key.domain.KeyDraft;
import de.tiktak.grocman.key.domain.KeyVersion;
import de.tiktak.grocman.key.domain.KeyView;
import java.util.List;
import org.springframework.stereotype.Component;

/** Maps key requests and views. */
@Component
public class KeyMapper {

    public KeyResponse toResponse(KeyView view) {
        return new KeyResponse(view.id(), view.version(), new Ref(view.keyType().id(), view.keyType().name()),
                view.name(), view.color(), view.sortOrder(), view.defaultKey(), view.active(), view.usageCount());
    }

    public KeyDraft toDraft(KeyCreateRequest request) {
        return new KeyDraft(request.name(), request.color(), request.isDefault(), request.active());
    }

    public KeyDraft toDraft(KeyUpdateRequest request) {
        return new KeyDraft(request.name(), request.color(), request.isDefault(), request.active());
    }

    public List<KeyVersion> toOrder(KeyOrderRequest request) {
        return request.keys().stream().map(entry -> new KeyVersion(entry.id(), entry.version())).toList();
    }
}
