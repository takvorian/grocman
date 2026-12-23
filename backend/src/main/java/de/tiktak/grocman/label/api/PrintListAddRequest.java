package de.tiktak.grocman.label.api;

import de.tiktak.grocman.label.domain.PrintItem;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/** Body of {@code POST /api/v1/labels/print-list/entries} (W27.1, W27.6). */
public record PrintListAddRequest(
        @NotEmpty @Size(max = PrintItem.MAX_ITEMS) List<@NotNull @Valid LabelItemRequest> items) {
}
