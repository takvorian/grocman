package de.tiktak.grocman.masterdata.domain;

import java.math.BigDecimal;

/**
 * Lets the stock follow a changed tare of a container type (W08.4, FM-CT-2). The one bean is in the module that keeps
 * the stock; this module knows nothing of its entries.
 *
 * <p>An entry follows when its tare is the present one of the type. No mark says who typed it: a dialog sends the
 * proposed tare back like a typed one. So a typed tare that equals that of the type follows, and an entry that was
 * left out of an earlier change keeps its tare from then on.
 */
public interface ContainerTareFollower {

    /** @param tareWeight the present tare of the type */
    ContainerTareUse count(long containerTypeId, BigDecimal tareWeight);

    /**
     * Gives the following entries the new tare. It locks their products, then the entries, as every booking does, and
     * a booking refers to container types last: so it must be called before the type is changed, in a
     * {@code READ_COMMITTED} transaction.
     *
     * @param type not yet changed
     */
    void follow(ContainerType type, BigDecimal newTareWeight);
}
