package de.tiktak.grocman.notification.domain;

import de.tiktak.grocman.masterdata.domain.DueType;
import de.tiktak.grocman.stock.domain.LowStock;
import de.tiktak.grocman.stock.domain.StockEntryView;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/** What a mail about notifications says (FM-N-2): one paragraph per event, one line per notification. */
@Component
class NotificationMailTexts {

    private static final String TEXTS = "server.mail.notifications.";
    private static final String TYPE_LABELS = "common.enum.NotificationType.";
    /** What is most urgent comes first. */
    private static final Comparator<NotificationView> BY_DATE = Comparator
            .comparing(NotificationMailTexts::date, Comparator.nullsLast(Comparator.naturalOrder()))
            .thenComparing(view -> view.product().name())
            .thenComparing(NotificationMailTexts::entryId, Comparator.nullsFirst(Comparator.naturalOrder()));

    private final NotificationViews views;

    NotificationMailTexts(NotificationViews views) {
        this.views = views;
    }

    /** Empty when nothing of it is so any more. */
    Optional<MailContent> of(Collection<Notification> notifications, boolean collected) {
        Map<NotificationType, List<NotificationView>> byType = views.of(notifications).stream()
                .filter(NotificationMailTexts::isStillSo)
                .collect(Collectors.groupingBy(NotificationView::type, TreeMap::new, Collectors.toList()));
        if (byType.isEmpty()) {
            return Optional.empty();
        }
        List<List<MailText>> paragraphs = new ArrayList<>();
        byType.forEach((type, ofType) -> paragraphs.add(Stream.concat(
                Stream.of(MailText.of(TEXTS + "heading", MailText.of(TYPE_LABELS + type))),
                ofType.stream().sorted(BY_DATE).map(NotificationMailTexts::line)).toList()));
        paragraphs.add(List.of(MailText.of(TEXTS + "reason")));
        return Optional.of(new MailContent(MailText.of(TEXTS + (collected ? "subject" : "subjectToChill")),
                paragraphs));
    }

    /** A booking of this moment may be ahead of its run. */
    private static boolean isStillSo(NotificationView view) {
        return view.entry() == null ? view.lowStock() != null : view.entry().closedAt() == null;
    }

    private static MailText line(NotificationView view) {
        return view.entry() == null ? lowStock(view.lowStock()) : entry(view, view.entry());
    }

    private static MailText entry(NotificationView view, StockEntryView entry) {
        MailText stock = MailText.of(TEXTS + "stock", name(entry), shown(entry.amount().amount()),
                entry.amount().unit().abbreviation(), entry.location().name());
        LocalDate date = date(view);
        if (date == null) {
            return stock;
        }
        if (view.type() != NotificationType.TO_CHILL) {
            return MailText.of(TEXTS + (view.dueType() == DueType.USE_BY ? "useBy" : "bestBefore"), stock, date);
        }
        return view.chillLocation() == null ? MailText.of(TEXTS + "toChill", stock, date)
                : MailText.of(TEXTS + "toChillAt", stock, date, view.chillLocation().name());
    }

    /** The product, with the state of the entry and whether it is opened in brackets. */
    private static Object name(StockEntryView entry) {
        String product = entry.product().name();
        MailText opened = MailText.of(TEXTS + "opened");
        if (entry.state() == null) {
            return entry.opened() ? MailText.of(TEXTS + "described", product, opened) : product;
        }
        return entry.opened() ? MailText.of(TEXTS + "describedTwice", product, entry.state().name(), opened)
                : MailText.of(TEXTS + "described", product, entry.state().name());
    }

    private static MailText lowStock(LowStock low) {
        MailText line = MailText.of(TEXTS + "belowMinimum", low.product().name(), shown(low.minimum().available()),
                low.unit().abbreviation(), shown(low.minimum().amount()), shown(low.minimum().missing()));
        return low.minimum().incomplete() ? MailText.of(TEXTS + "incomplete", line) : line;
    }

    /** Exact, but without the zeros with which it is stored. */
    private static BigDecimal shown(BigDecimal amount) {
        return amount.stripTrailingZeros();
    }

    private static @Nullable Long entryId(NotificationView view) {
        return view.entry() == null ? null : view.entry().id();
    }

    private static @Nullable LocalDate date(NotificationView view) {
        if (view.entry() == null) {
            return null;
        }
        return view.type() == NotificationType.TO_CHILL ? view.entry().chillFrom() : view.entry().dueDate();
    }
}
