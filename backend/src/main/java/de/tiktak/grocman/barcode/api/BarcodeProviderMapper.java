package de.tiktak.grocman.barcode.api;

import de.tiktak.grocman.barcode.domain.LookupField;
import de.tiktak.grocman.barcode.domain.ProviderDraft;
import de.tiktak.grocman.barcode.domain.ProviderRegistry;
import de.tiktak.grocman.barcode.domain.ProviderTestView;
import de.tiktak.grocman.barcode.domain.ProviderView;
import de.tiktak.grocman.barcode.domain.RawAnswer;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.BiFunction;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/** Maps the administration of the barcode services. */
@Component
public class BarcodeProviderMapper {

    private final LookupMapper lookups;

    public BarcodeProviderMapper(LookupMapper lookups) {
        this.lookups = lookups;
    }

    BarcodeProviderResponse toResponse(ProviderView view) {
        return new BarcodeProviderResponse(view.id(), view.version(), view.name(), view.service(), view.active(),
                view.sortOrder(), view.timeoutSeconds(), view.contact(),
                Optional.ofNullable(view.contact()).orElse(ProviderRegistry.PROJECT_ADDRESS), view.address(),
                view.needsKey(), view.keyStored(), view.headers().stream()
                        .map(header -> new ProviderHeaderResponse(header.name(), header.valueStored())).toList(),
                inFieldOrder(view.paths(), ProviderPathResponse::new), lookups.toResponse(view.dataLicence()),
                lookups.toResponse(view.pictureLicence()));
    }

    ProviderDraft toDraft(BarcodeProviderCreateRequest request) {
        return new ProviderDraft(request.name(), request.active(), request.timeoutSeconds(), text(request.contact()),
                text(request.address()), request.key(), headers(request.headers()), paths(request.paths()));
    }

    ProviderDraft toDraft(BarcodeProviderUpdateRequest request) {
        return new ProviderDraft(request.name(), request.active(), request.timeoutSeconds(), text(request.contact()),
                text(request.address()), request.key(), headers(request.headers()), paths(request.paths()));
    }

    ProviderTestResponse toResponse(ProviderTestView view) {
        return new ProviderTestResponse(view.result(), view.failure(), toResponse(view.raw()),
                inFieldOrder(view.values(), LookupValueResponse::new), lookups.toResponse(view.suggestion()));
    }

    private static @Nullable RawAnswerResponse toResponse(@Nullable RawAnswer raw) {
        return raw == null ? null : new RawAnswerResponse(raw.status(), raw.body(), raw.truncated());
    }

    /** Without the white space around it; nothing but white space is no value. */
    private static @Nullable String text(@Nullable String entered) {
        return entered == null || entered.isBlank() ? null : entered.strip();
    }

    private static List<ProviderDraft.Header> headers(@Nullable List<ProviderHeaderRequest> headers) {
        return headers == null ? List.of() : headers.stream()
                .map(header -> new ProviderDraft.Header(header.name(), header.value())).toList();
    }

    private static List<ProviderDraft.Path> paths(@Nullable List<ProviderPathRequest> paths) {
        return paths == null ? List.of() : paths.stream()
                .map(path -> new ProviderDraft.Path(path.lookupField(), path.path())).toList();
    }

    private static <T> List<T> inFieldOrder(Map<LookupField, String> values, BiFunction<LookupField, String, T> map) {
        return values.entrySet().stream().sorted(Map.Entry.comparingByKey(Comparator.naturalOrder()))
                .map(entry -> map.apply(entry.getKey(), entry.getValue())).toList();
    }
}
