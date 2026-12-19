package de.tiktak.grocman.security.persistence;

import de.tiktak.grocman.common.text.UniqueNames;
import de.tiktak.grocman.security.domain.LoginState;
import de.tiktak.grocman.security.domain.UserAccount;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Tuple;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.JoinType;
import jakarta.persistence.criteria.Nulls;
import jakarta.persistence.criteria.Order;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.support.PageableExecutionUtils;

/**
 * Criteria query of {@link UserAccountSearch}: the login state is joined as an entity (it has no association to the
 * user), so that the list can be sorted by the last sign-in. The filter compares with {@code LIKE} and the escape
 * character {@value #ESCAPE}, which no database treats specially in a string literal.
 */
class UserAccountSearchImpl implements UserAccountSearch {

    private static final char ESCAPE = '!';
    private static final String WILDCARD = "%";
    private static final String ID = "id";
    private static final String NORMALIZED_USERNAME = "normalizedUsername";
    private static final String DISPLAY_NAME = "displayName";
    private static final String EMAIL = "email";
    private static final String ACTIVE = "active";
    private static final String USER_ACCOUNT_ID = "userAccountId";

    private final EntityManager entityManager;

    UserAccountSearchImpl(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    @Override
    public Page<UserAccountRow> search(@Nullable String text, @Nullable Boolean active, Pageable pageable) {
        CriteriaBuilder builder = entityManager.getCriteriaBuilder();
        CriteriaQuery<Tuple> query = builder.createTupleQuery();
        Root<UserAccount> user = query.from(UserAccount.class);
        Join<UserAccount, LoginState> state = user.join(LoginState.class, JoinType.LEFT);
        state.on(builder.equal(state.get(USER_ACCOUNT_ID), user.get(ID)));
        Expression<Instant> lastLoginAt = state.get(LAST_LOGIN_AT);
        query.select(builder.tuple(user, lastLoginAt))
                .where(filter(builder, user, text, active))
                .orderBy(orders(builder, user, lastLoginAt, pageable.getSort()));
        List<UserAccountRow> rows = entityManager.createQuery(query)
                .setFirstResult(Math.toIntExact(pageable.getOffset()))
                .setMaxResults(pageable.getPageSize())
                .getResultList().stream()
                .map(row -> new UserAccountRow(row.get(0, UserAccount.class), row.get(1, Instant.class)))
                .toList();
        return PageableExecutionUtils.getPage(rows, pageable, () -> count(text, active));
    }

    private long count(@Nullable String text, @Nullable Boolean active) {
        CriteriaBuilder builder = entityManager.getCriteriaBuilder();
        CriteriaQuery<Long> query = builder.createQuery(Long.class);
        Root<UserAccount> user = query.from(UserAccount.class);
        query.select(builder.count(user)).where(filter(builder, user, text, active));
        return entityManager.createQuery(query).getSingleResult();
    }

    private static Predicate[] filter(CriteriaBuilder builder, Root<UserAccount> user, @Nullable String text,
            @Nullable Boolean active) {
        List<Predicate> predicates = new ArrayList<>();
        if (active != null) {
            predicates.add(builder.equal(user.get(ACTIVE), active));
        }
        if (text != null && !text.isBlank()) {
            String lowerCase = containing(text.strip().toLowerCase(Locale.ROOT));
            predicates.add(builder.or(
                    builder.like(user.get(NORMALIZED_USERNAME), containing(UniqueNames.comparisonKey(text)), ESCAPE),
                    builder.like(builder.lower(user.get(DISPLAY_NAME)), lowerCase, ESCAPE),
                    builder.like(builder.lower(user.get(EMAIL)), lowerCase, ESCAPE)));
        }
        return predicates.toArray(Predicate[]::new);
    }

    /** A {@code LIKE} pattern matching every text that contains {@code part} literally. */
    private static String containing(String part) {
        String escaped = part.replace(String.valueOf(ESCAPE), ESCAPE + String.valueOf(ESCAPE))
                .replace(WILDCARD, ESCAPE + WILDCARD)
                .replace("_", ESCAPE + "_");
        return WILDCARD + escaped + WILDCARD;
    }

    private static List<Order> orders(CriteriaBuilder builder, Root<UserAccount> user, Expression<Instant> lastLoginAt,
            Sort sort) {
        return sort.stream().map(order -> {
            Expression<?> property = switch (order.getProperty()) {
                case LAST_LOGIN_AT -> lastLoginAt;
                case USERNAME -> user.get(NORMALIZED_USERNAME);
                default -> user.get(order.getProperty());
            };
            // Never signed in counts as the earliest sign-in, the same on every database.
            return order.isAscending() ? builder.asc(property, Nulls.FIRST) : builder.desc(property, Nulls.LAST);
        }).toList();
    }
}
