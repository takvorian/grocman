package de.tiktak.grocman.common.domain;

import static org.assertj.core.api.Assertions.assertThat;

import de.tiktak.grocman.testsupport.TestItem;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

/** Identity of entities: equal by class and id, stable hash code. */
class BaseEntityTest {

    @Test
    void entitiesWithSameId_areEqual() {
        TestItem first = item(1L);
        TestItem second = item(1L);

        assertThat(first).isEqualTo(second).hasSameHashCodeAs(second).isEqualTo(first);
    }

    @Test
    void entitiesWithoutIdOrDifferentId_areNotEqual() {
        assertThat(item(null)).isNotEqualTo(item(null));
        assertThat(item(1L)).isNotEqualTo(item(2L));
        assertThat(item(1L)).isNotEqualTo(new OtherEntity(1L));
        assertThat(item(1L)).isNotEqualTo("1");
    }

    @Test
    void hashCode_doesNotChangeWhenIdIsAssigned() {
        TestItem item = item(null);
        int before = item.hashCode();
        ReflectionTestUtils.setField(item, "id", 5L);

        assertThat(item.hashCode()).isEqualTo(before);
    }

    private static TestItem item(Long id) {
        TestItem item = new TestItem("name", null, null, null);
        ReflectionTestUtils.setField(item, "id", id);
        return item;
    }

    private static final class OtherEntity extends BaseEntity {
        OtherEntity(Long id) {
            ReflectionTestUtils.setField(this, "id", id);
        }
    }
}
