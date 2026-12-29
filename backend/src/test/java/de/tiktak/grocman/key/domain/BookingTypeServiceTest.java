package de.tiktak.grocman.key.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import de.tiktak.grocman.common.domain.BookingType;
import de.tiktak.grocman.key.domain.InitialStockKey.State;
import de.tiktak.grocman.key.persistence.BookingKeyRepository;
import de.tiktak.grocman.key.persistence.KeyTypeRepository;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * FM-P-6, FM-BK-4: what became of the key that initial stock gets by itself. Mocked, because no test changes the
 * shipped keys of the shared database.
 */
class BookingTypeServiceTest {

    private static final long REASONS = 5;
    private static final long OTHER_TYPE = 6;
    private static final long KEY_ID = 7;
    private static final ShippedKey SHIPPED = ShippedKey.INVENTORY_REASON_INITIAL_STOCK;

    private final KeyTypeRepository keyTypes = mock(KeyTypeRepository.class);
    private final BookingKeyRepository keys = mock(BookingKeyRepository.class);
    private final BookingTypeService service = new BookingTypeService(keyTypes, keys);
    private final KeyType reasons = mock(KeyType.class);

    @BeforeEach
    void inventoryHasItsReasons() {
        assign(reasons, REASONS);
    }

    private void assign(KeyType type, long id) {
        when(type.getId()).thenReturn(id);
        when(type.getName()).thenReturn("Reasons");
        when(type.getBookingTypes()).thenReturn(Set.of(BookingType.INVENTORY));
        when(keyTypes.findAllWithBookingTypes()).thenReturn(List.of(type));
    }

    private void keep(boolean active) {
        BookingKey key = BookingKey.shipped(reasons, SHIPPED, "Was there before", 1);
        ReflectionTestUtils.setField(key, "id", KEY_ID);
        ReflectionTestUtils.setField(key, "active", active);
        when(keys.findByKeyTypeShippedKeyAndShippedKey(SHIPPED.keyType(), SHIPPED.code()))
                .thenReturn(Optional.of(key));
        when(keys.findActiveByKeyTypes(anyCollection())).thenReturn(active ? List.of(key) : List.of());
    }

    private InitialStockKey shown() {
        return service.listed().get(BookingType.INVENTORY.ordinal()).initialStockKey();
    }

    private static InitialStockKey renamed(State state) {
        return new InitialStockKey(SHIPPED, state, new InitialStockKey.KeyRef(KEY_ID, "Was there before"));
    }

    @Test // FM-P-6: by its origin, whatever it is called
    void renamedKey_isOffered() {
        keep(true);
        assertThat(shown()).isEqualTo(renamed(State.OFFERED));
    }

    @Test // FM-P-6, W22.2
    void inactiveKey_isNamedAsSuch() {
        keep(false);
        assertThat(shown()).isEqualTo(renamed(State.INACTIVE));
    }

    @Test // FM-P-6, W22.3: the booking type got another key type, or none
    void keyOfAnotherBookingType_isNoneOfThisOne() {
        keep(true);
        assign(mock(KeyType.class), OTHER_TYPE);
        assertThat(shown()).isEqualTo(renamed(State.OTHER_BOOKING_TYPE));
        when(keyTypes.findAllWithBookingTypes()).thenReturn(List.of());
        assertThat(shown()).isEqualTo(renamed(State.OTHER_BOOKING_TYPE));
    }

    @Test // FM-P-6, Q-I18N-7: a deleted one never comes back
    void deletedKey_hasNoName() {
        assertThat(shown()).isEqualTo(new InitialStockKey(SHIPPED, State.DELETED, null));
    }
}
