package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.common.domain.UnitKind;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import de.tiktak.grocman.common.error.ConflictException;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.masterdata.persistence.ContainerTypeRepository;
import de.tiktak.grocman.masterdata.persistence.ProductRepository;
import de.tiktak.grocman.masterdata.persistence.UnitConversionRepository;
import de.tiktak.grocman.masterdata.persistence.UnitRepository;
import de.tiktak.grocman.security.domain.CurrentUser;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.Optional;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.dao.DataIntegrityViolationException;

/**
 * FM-U-1, FM-CT-1, D11: when only the database catches a race (the check before saving passed in both requests), the
 * losing request gets the same code as from the check; a use added while a record is deleted is refused like a known
 * use. The races themselves are exercised in {@code UnitsIT} and {@code UnitConversionsIT}.
 */
class UnitRacesTest {

    private final UnitRepository units = mock(UnitRepository.class);
    private final UnitConversionRepository conversions = mock(UnitConversionRepository.class);
    private final ContainerTypeRepository containerTypes = mock(ContainerTypeRepository.class);
    private final DefaultListableBeanFactory noCounters = new DefaultListableBeanFactory();
    private final RecordUses unused = new RecordUses(noCounters.getBeanProvider(RecordUseCounter.class));
    private final UnitService unitService = new UnitService(units, unused);
    private final UnitConversionService conversionService = new UnitConversionService(conversions, units,
            mock(ProductRepository.class));
    private final ContainerTypeService containerTypeService = new ContainerTypeService(containerTypes, units,
            unused, mock(ContainerTareFollower.class), mock(CurrentUser.class));

    @Test // D11
    void unitNameRace_isNameNotUnique() {
        when(units.saveAndFlush(any())).thenThrow(rejected("UK_UNIT_NORMALIZED_NAME"));

        assertFieldConflict(() -> unitService.create(unitDraft()), "name",
                ErrorCodes.NAME_NOT_UNIQUE);
    }

    @Test // D11
    void unitAbbreviationRace_isAbbreviationNotUnique() {
        when(units.saveAndFlush(any())).thenThrow(rejected("uk_unit_normalized_abbreviation"));

        assertFieldConflict(() -> unitService.create(unitDraft()), "abbreviation",
                ErrorCodes.ABBREVIATION_NOT_UNIQUE);
    }

    @Test // W07.4: a use added while the unit is deleted is refused by a foreign key
    void unitUsedWhileDeleted_isUnitInUse() {
        Unit unit = mock(Unit.class);
        when(unit.getVersion()).thenReturn(3L);
        when(units.findById(5L)).thenReturn(Optional.of(unit));
        doThrow(rejected("fk_unit_conversion_from_unit")).when(units).flush();

        assertConflict(() -> unitService.delete(5L, 3L), ErrorCodes.UNIT_IN_USE);
    }

    @Test // FM-U-1
    void conversionPairRace_isConversionExists() {
        givenUnits();
        when(conversions.saveAndFlush(any())).thenThrow(rejected("uk_unit_conversion_pair"));

        assertConflict(() -> conversionService.createGlobal(conversionDraft()), ErrorCodes.CONVERSION_EXISTS);
    }

    @Test // FM-U-1: a unit deleted while a conversion to it is saved
    void unitDeletedWhileConversionIsSaved_isAConcurrentModification() {
        givenUnits();
        when(conversions.saveAndFlush(any())).thenThrow(rejected("fk_unit_conversion_to_unit"));

        assertConflict(() -> conversionService.createGlobal(conversionDraft()), ErrorCodes.CONCURRENT_MODIFICATION);
    }

    @Test // D11
    void containerTypeNameRace_isNameNotUnique() {
        when(containerTypes.saveAndFlush(any())).thenThrow(rejected("uk_container_type_normalized_name"));

        assertFieldConflict(() -> containerTypeService.create(containerTypeDraft()), "name",
                ErrorCodes.NAME_NOT_UNIQUE);
    }

    @Test // FM-CT-1: a use added while the container type is deleted is refused by a foreign key
    void containerTypeUsedWhileDeleted_isContainerTypeInUse() {
        ContainerType type = mock(ContainerType.class);
        when(type.getVersion()).thenReturn(1L);
        when(containerTypes.findById(9L)).thenReturn(Optional.of(type));
        doThrow(rejected("fk_stock_entry_container_type")).when(containerTypes).flush();

        assertConflict(() -> containerTypeService.delete(9L, 1L), ErrorCodes.CONTAINER_TYPE_IN_USE);
    }

    @Test
    void otherRejections_arePassedOn() {
        givenUnits();
        when(units.saveAndFlush(any())).thenThrow(rejected("fk_other"));
        when(conversions.saveAndFlush(any())).thenThrow(rejected("fk_other"));
        when(containerTypes.saveAndFlush(any())).thenThrow(rejected("fk_other"));

        assertThatThrownBy(() -> unitService.create(unitDraft()))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> conversionService.createGlobal(conversionDraft()))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> containerTypeService.create(containerTypeDraft()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    private void givenUnits() {
        Unit from = mock(Unit.class);
        when(from.getId()).thenReturn(1L);
        Unit to = mock(Unit.class);
        when(to.getId()).thenReturn(2L);
        when(units.findById(1L)).thenReturn(Optional.of(from));
        when(units.findById(2L)).thenReturn(Optional.of(to));
    }

    private static UnitDraft unitDraft() {
        return new UnitDraft("Race", "Races", "rc", UnitKind.COUNT, 0, null, true);
    }

    private static ConversionDraft conversionDraft() {
        return new ConversionDraft(1L, 2L, BigDecimal.TEN, null);
    }

    private static ContainerTypeDraft containerTypeDraft() {
        return new ContainerTypeDraft("Race", BigDecimal.ONE, null, null, null, true);
    }

    private static void assertFieldConflict(Runnable action, String field, String code) {
        assertThatThrownBy(action::run).isInstanceOfSatisfying(ConflictException.class, conflict -> {
            assertThat(conflict.getCode()).isEqualTo(code);
            assertThat(conflict.getFieldViolations()).containsExactly(new FieldViolation(field, code)); // M1-B0 (4)
        });
    }

    private static DataIntegrityViolationException rejected(String constraintName) {
        return new DataIntegrityViolationException("rejected", new ConstraintViolationException("duplicate",
                new SQLException("duplicate", "23505"), constraintName));
    }

    private static void assertConflict(Runnable action, String code) {
        assertThatThrownBy(action::run).isInstanceOfSatisfying(ConflictException.class,
                conflict -> assertThat(conflict.getCode()).isEqualTo(code));
    }
}
