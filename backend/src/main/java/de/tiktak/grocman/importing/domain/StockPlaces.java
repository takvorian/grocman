package de.tiktak.grocman.importing.domain;

import de.tiktak.grocman.importing.domain.StockReferences.Place;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;

/**
 * Where stock of Grocy is (FM-IMP-3): at its location, or, when that is gone, at the default location of its product,
 * or where the user says, who is asked once for all of it.
 */
final class StockPlaces {

    /** The question is about all stock without location, not about one row. */
    private static final long NO_ROW = 0;

    private final StageContext context;
    private final StockReferences references;
    private final StockFields fields;

    StockPlaces(StageContext context, StockReferences references, StockFields fields) {
        this.context = context;
        this.references = references;
        this.fields = fields;
    }

    /**
     * The locations by item; {@code null} in a preview that has no answer yet. Those for which there is no location at
     * all are missing.
     */
    Map<StockPlan.Item, @Nullable Long> of(List<StockPlan.Item> items) {
        Map<StockPlan.Item, @Nullable Long> places = new LinkedHashMap<>();
        List<StockPlan.Item> without = new ArrayList<>();
        for (StockPlan.Item item : items) {
            if (item.entry() != null && item.row().location() == 0) { // Grocy does not say that it was moved
                fields.sayLocationKept(item);
                places.put(item, item.entry().locationId());
                continue;
            }
            Place place = placeOf(item);
            if (place == null) {
                without.add(item);
            } else {
                places.put(item, place.id());
            }
        }
        if (!without.isEmpty() && references.choices().isEmpty()) {
            context.report().say(ImportEntity.STOCK_ENTRY, ImportMessageCode.STOCK_WITHOUT_LOCATION,
                    ImportArgument.number(without.size()));
        } else if (!without.isEmpty()) {
            Long asked = ask(without);
            without.forEach(item -> places.put(item, asked));
        }
        return places;
    }

    private @Nullable Place placeOf(StockPlan.Item item) {
        long number = item.row().location();
        Place place = references.location(number);
        if (place != null) {
            return place;
        }
        Place other = references.defaultLocation(item.product());
        if (other != null && number == 0) {
            context.report().say(item.ref(), ImportMessageCode.STOCK_LOCATION_DEFAULT,
                    ImportArgument.text(other.name()));
        } else if (other != null) {
            context.report().say(item.ref(), ImportMessageCode.STOCK_LOCATION_REPLACED, ImportArgument.number(number),
                    ImportArgument.text(other.name()));
        }
        return other;
    }

    /** The answer is the name of the location as names are compared: a new one has no number in a preview. */
    private @Nullable Long ask(List<StockPlan.Item> without) {
        List<Place> choices = references.choices();
        String names = without.stream().map(item -> item.product().name()).distinct()
                .collect(Collectors.joining(", "));
        String answer = context.answers().ask(ImportQuestion.openChoice(
                SourceRef.of(ImportEntity.STOCK_ENTRY, NO_ROW, names), ImportQuestionCode.STOCK_LOCATION.name(),
                ImportQuestionCode.STOCK_LOCATION, choices.stream()
                        .map(place -> new ImportChoice(place.key(), ImportArgument.text(place.name()))).toList(),
                ImportArgument.number(without.size())), context.report());
        return choices.stream().filter(place -> place.key().equals(answer)).map(Place::id).findFirst().orElse(null);
    }
}
