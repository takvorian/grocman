package de.tiktak.grocman.masterdata.domain;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/**
 * What an import changes of a product, as text (W06.5).
 *
 * @param before the names of the records before the import
 * @param after those after it, which differ for products that the file creates or renames
 */
record ProductImportChanges(ProductNames before, ProductNames after) {

    /** The changed fields in the order of the columns; for a new product every field that has a value. */
    List<ImportedProduct.Change> of(ProductBatch.Checked checked) {
        Product current = checked.row().current();
        ProductValues oldValues = current == null ? null : new ProductValues(current.toDraft());
        ProductValues newValues = valuesAfter(checked);
        List<ImportedProduct.Change> changes = new ArrayList<>();
        for (ProductColumn column : ProductColumn.FIELDS) {
            Object oldValue = oldValues == null ? null : oldValues.get(column);
            Object newValue = newValues.get(column);
            if (differ(column, oldValue, newValue)) {
                changes.add(new ImportedProduct.Change(column.header(), before.text(column, oldValue),
                        after.text(column, newValue)));
            }
        }
        return changes;
    }

    /** Whether the parent is another product, whatever it is called; every other value by its text. */
    private boolean differ(ProductColumn column, @Nullable Object oldValue, @Nullable Object newValue) {
        return column == ProductColumn.PARENT_PRODUCT ? !Objects.equals(oldValue, newValue)
                : !Objects.equals(before.text(column, oldValue), after.text(column, newValue));
    }

    /** The values as they will be stored: a nutrition table without reference gets the default one (FM-NU-2). */
    private static ProductValues valuesAfter(ProductBatch.Checked checked) {
        ProductBatch.Row row = checked.row();
        ProductValues values = new ProductValues(row.draft());
        if (row.newParent() != null) {
            values.set(ProductColumn.PARENT_PRODUCT, ProductImportRow.provisionalId(row.newParent()));
        }
        if (row.draft().nutrition() != null) {
            Unit refUnit = checked.references().nutritionRefUnit();
            values.set(ProductColumn.NUTRITION_REF_AMOUNT, ProductDefaults.nutritionRefAmount(row.draft().nutrition()));
            values.set(ProductColumn.NUTRITION_REF_UNIT, refUnit == null ? null : refUnit.getId());
        }
        return values;
    }
}
