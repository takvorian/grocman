package de.tiktak.grocman.stock.persistence;

import de.tiktak.grocman.common.domain.BookingType;
import de.tiktak.grocman.stock.domain.JournalFilter;
import de.tiktak.grocman.stock.domain.JournalPart;
import de.tiktak.grocman.stock.domain.JournalSum;
import de.tiktak.grocman.stock.domain.StockBooking;
import de.tiktak.grocman.stock.domain.StockTransaction;
import jakarta.persistence.EntityManager;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.Order;
import jakarta.persistence.criteria.Path;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import org.springframework.data.domain.Sort;

/** Criteria queries of {@link StockJournal}. The indexes they use are described in {@code stock/004-journal.yaml}. */
class StockJournalImpl implements StockJournal {

    private static final String REVERSED_BY = "reversedByTransactionId";
    private static final String BOOKING_TYPE = "bookingType";
    private static final String AFTER = "after";
    private static final String NORMALIZED_NAME = "normalizedName";

    private final EntityManager entityManager;

    StockJournalImpl(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    /** A query over the rows and their transactions. */
    private record Source(CriteriaBuilder builder, Root<StockBooking> row,
            Join<StockBooking, StockTransaction> booked) {

        static Source of(CriteriaBuilder builder, CriteriaQuery<?> query) {
            Root<StockBooking> row = query.from(StockBooking.class);
            return new Source(builder, row, row.join("transaction"));
        }
    }

    @Override
    public List<Long> findRowIds(JournalFilter filter, Sort sort, long offset, int limit) {
        CriteriaBuilder builder = entityManager.getCriteriaBuilder();
        CriteriaQuery<Long> query = builder.createQuery(Long.class);
        Source source = Source.of(builder, query);
        query.select(source.row().get(ID)).where(matching(source, filter)).orderBy(orders(source, sort));
        return entityManager.createQuery(query).setFirstResult(Math.toIntExact(offset)).setMaxResults(limit)
                .getResultList();
    }

    @Override
    public long countRows(JournalFilter filter) {
        CriteriaBuilder builder = entityManager.getCriteriaBuilder();
        CriteriaQuery<Long> query = builder.createQuery(Long.class);
        Source source = Source.of(builder, query);
        query.select(builder.count(source.row())).where(matching(source, filter));
        return entityManager.createQuery(query).getSingleResult();
    }

    /**
     * The value of a row is what {@code EntryPrice.valueChange} says: amount times price, because no booking type that
     * counts changes the price per unit. Those that do (merge, state change) only move value and count nowhere.
     */
    @Override
    public List<JournalSum> sumRows(JournalFilter filter) {
        CriteriaBuilder builder = entityManager.getCriteriaBuilder();
        CriteriaQuery<JournalSum> query = builder.createQuery(JournalSum.class);
        Source source = Source.of(builder, query);
        Root<StockBooking> row = source.row();
        Path<BookingType> type = source.booked().get(BOOKING_TYPE);
        Path<Boolean> created = row.get("entryCreated");
        Expression<Long> unit = row.get("unit").get(ID);
        Path<Long> barcode = row.get(AFTER).get("productBarcodeId");
        Expression<BigDecimal> amount = row.get(AMOUNT);
        Expression<Integer> sign = builder.sign(amount);
        Expression<BigDecimal> price = row.get(AFTER).get("pricePerUnit");
        List<Predicate> predicates = new ArrayList<>(List.of(matching(source, filter)));
        predicates.add(builder.isNull(source.booked().get(REVERSED_BY)));
        predicates.add(type.in(JournalPart.countedTypes()));
        predicates.add(source.booked().get(SOURCE).in(JournalPart.countedSources()));
        query.select(builder.construct(JournalSum.class, type, created, sign, unit, barcode, builder.sum(amount),
                        builder.sum(builder.prod(amount, price)), builder.count(row), builder.count(price)))
                .where(predicates.toArray(Predicate[]::new)).groupBy(type, created, sign, unit, barcode);
        return entityManager.createQuery(query).getResultList();
    }

    private static Predicate[] matching(Source source, JournalFilter filter) {
        CriteriaBuilder builder = source.builder();
        Join<StockBooking, StockTransaction> booked = source.booked();
        List<Predicate> predicates = new ArrayList<>();
        if (filter.from() != null) {
            predicates.add(builder.greaterThanOrEqualTo(booked.get(OCCURRED_AT), filter.from()));
        }
        if (filter.before() != null) {
            predicates.add(builder.lessThan(booked.get(OCCURRED_AT), filter.before()));
        }
        if (!filter.types().isEmpty()) {
            predicates.add(booked.get(BOOKING_TYPE).in(filter.types()));
        }
        addEqual(predicates, builder, booked.get(ID), filter.transactionId());
        addEqual(predicates, builder, booked.get("keyId"), filter.keyId());
        addEqual(predicates, builder, booked.get("userId"), filter.userId());
        addEqual(predicates, builder, booked.get(SOURCE), filter.source());
        addEqual(predicates, builder, source.row().get(PRODUCT).get(ID), filter.productId());
        if (filter.locationId() != null) {
            predicates.add(builder.or(
                    builder.equal(source.row().get("before").get(LOCATION).get(ID), filter.locationId()),
                    builder.equal(source.row().get(AFTER).get(LOCATION).get(ID), filter.locationId())));
        }
        addPresence(predicates, booked.get(REVERSED_BY), filter.reversed());
        addPresence(predicates, booked.get("reversesTransactionId"), filter.reversal());
        return predicates.toArray(Predicate[]::new);
    }

    private static void addEqual(List<Predicate> predicates, CriteriaBuilder builder, Path<?> path, Object value) {
        if (value != null) {
            predicates.add(builder.equal(path, value));
        }
    }

    private static void addPresence(List<Predicate> predicates, Path<?> path, Boolean present) {
        if (present != null) {
            predicates.add(present ? path.isNotNull() : path.isNull());
        }
    }

    /** Every property has a value in every row, so that no database has to be told where to put missing ones. */
    private static List<Order> orders(Source source, Sort sort) {
        return sort.stream().map(order -> {
            Expression<?> property = property(source, order.getProperty());
            return order.isAscending() ? source.builder().asc(property) : source.builder().desc(property);
        }).toList();
    }

    private static Expression<?> property(Source source, String name) {
        return switch (name) {
            case OCCURRED_AT, CREATED_AT, SOURCE -> source.booked().get(name);
            case TYPE -> source.booked().get(BOOKING_TYPE);
            case PRODUCT -> source.row().get(PRODUCT).get(NORMALIZED_NAME);
            case LOCATION -> source.row().get(AFTER).get(LOCATION).get(NORMALIZED_NAME);
            case AMOUNT, ID -> source.row().get(name);
            default -> throw new IllegalArgumentException("The journal is not sorted by " + name);
        };
    }
}
