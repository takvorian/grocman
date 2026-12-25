package de.tiktak.grocman.label.domain;

import de.tiktak.grocman.common.domain.OptimisticLocking;
import de.tiktak.grocman.common.domain.UniqueViolations;
import de.tiktak.grocman.common.error.ConflictException;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.common.error.NotFoundException;
import de.tiktak.grocman.common.error.ValidationException;
import de.tiktak.grocman.label.persistence.PrintListEntryRepository;
import de.tiktak.grocman.masterdata.domain.ProductLabel;
import de.tiktak.grocman.masterdata.domain.ProductLookup;
import de.tiktak.grocman.masterdata.domain.ReferenceDeletions;
import de.tiktak.grocman.security.domain.CurrentUser;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The print list of the signed-in user (W27.1, W27.6): products with their number of labels, kept until it is emptied.
 * Printing does not change it.
 */
@Service
public class PrintListService {

    static final String PRODUCT_CONSTRAINT = "uk_print_list_entry_user_product";
    static final String PRODUCT_FOREIGN_KEY = "fk_print_list_entry_product";
    private static final String ITEMS_FIELD = "items";

    private final PrintListEntryRepository entries;
    private final ProductLookup products;
    private final CurrentUser currentUser;

    PrintListService(PrintListEntryRepository entries, ProductLookup products, CurrentUser currentUser) {
        this.entries = entries;
        this.products = products;
        this.currentUser = currentUser;
    }

    /** The whole list, in the order the products were added. */
    @Transactional(readOnly = true)
    public List<PrintListEntryView> get() {
        return views(entries.findByUserIdOrderById(userId()));
    }

    /**
     * Adds products at the end; one that is in the list already gets the copies in addition.
     *
     * @return the whole list
     * @throws ValidationException 400 {@code UNKNOWN_ID} on a product, {@code MAX} on copies that would exceed
     *     {@link PrintItem#MAX_COPIES} together with those in the list, {@code PRINT_LIST_FULL}
     * @throws ConflictException 409 {@code CONCURRENT_MODIFICATION} when a product was added or deleted, or its
     *     copies changed, meanwhile
     */
    @Transactional
    public List<PrintListEntryView> add(List<PrintItem> items) {
        List<FieldViolation> violations = new ArrayList<>(UnknownProducts.violations(items,
                products.findLabels(items.stream().map(PrintItem::productId).toList())));
        List<PrintListEntry> list = new ArrayList<>(entries.findByUserIdOrderById(userId()));
        Map<Long, PrintListEntry> byProduct = list.stream()
                .collect(Collectors.toMap(PrintListEntry::getProductId, Function.identity()));
        for (int index = 0; index < items.size(); index++) {
            PrintItem item = items.get(index);
            PrintListEntry entry = byProduct.computeIfAbsent(item.productId(), id -> {
                PrintListEntry added = new PrintListEntry(userId(), id, 0);
                list.add(added);
                return added;
            });
            entry.setCopies(entry.getCopies() + item.copies());
            if (entry.getCopies() > PrintItem.MAX_COPIES) {
                violations.add(new FieldViolation(ITEMS_FIELD + "[" + index + "].copies", ErrorCodes.FIELD_MAX,
                        PrintItem.MAX_COPIES));
            }
        }
        if (list.size() > PrintItem.MAX_ITEMS) {
            violations.add(new FieldViolation(ITEMS_FIELD, ErrorCodes.FIELD_PRINT_LIST_FULL, PrintItem.MAX_ITEMS));
        }
        if (!violations.isEmpty()) {
            throw new ValidationException(violations);
        }
        return views(save(list));
    }

    /**
     * Sets the number of labels of an entry.
     *
     * @throws NotFoundException 404 when the user's list has no such entry (any more)
     * @throws ConflictException 409 {@code CONCURRENT_MODIFICATION}
     */
    @Transactional
    public PrintListEntryView changeCopies(long id, long version, int copies) {
        PrintListEntry entry = find(id);
        OptimisticLocking.verify(version, entry);
        entry.setCopies(copies);
        return views(List.of(entries.saveAndFlush(entry))).stream().findFirst()
                .orElseThrow(PrintListService::notFound);
    }

    /**
     * Takes a product off the list.
     *
     * @throws NotFoundException 404 when the user's list has no such entry (any more)
     * @throws ConflictException 409 {@code CONCURRENT_MODIFICATION}
     */
    @Transactional
    public void remove(long id, long version) {
        PrintListEntry entry = find(id);
        OptimisticLocking.verify(version, entry);
        entries.delete(entry);
        entries.flush();
    }

    /** Empties the list; also when it is empty already or is changed or emptied elsewhere at the same moment. */
    @Transactional
    public void clear() {
        entries.deleteByUserId(userId());
    }

    private List<PrintListEntry> save(List<PrintListEntry> list) {
        return UniqueViolations.translate(() -> ReferenceDeletions.translate(() -> entries.saveAllAndFlush(list),
                List.of(PRODUCT_FOREIGN_KEY)), PRODUCT_CONSTRAINT,
                () -> new ConflictException(ErrorCodes.CONCURRENT_MODIFICATION));
    }

    /** An entry whose product is deleted at this moment is left out; the database deletes it with the product. */
    private List<PrintListEntryView> views(List<PrintListEntry> list) {
        Map<Long, ProductLabel> labels = products.findLabels(list.stream().map(PrintListEntry::getProductId)
                .toList());
        return list.stream().filter(entry -> labels.containsKey(entry.getProductId()))
                .map(entry -> new PrintListEntryView(entry.getId(), entry.getVersion(),
                        labels.get(entry.getProductId()), entry.getCopies()))
                .toList();
    }

    private PrintListEntry find(long id) {
        return entries.findByIdAndUserId(id, userId()).orElseThrow(PrintListService::notFound);
    }

    private static NotFoundException notFound() {
        return new NotFoundException(ErrorCodes.NOT_FOUND);
    }

    private long userId() {
        return currentUser.require().id();
    }
}
