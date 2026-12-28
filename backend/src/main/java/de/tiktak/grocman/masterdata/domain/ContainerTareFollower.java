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
     * <p>Afterwards the caller writes the type and looks once more with {@link #count}, so that no entry committed by
     * then is left out. One can still be missed: a booking under way that has read the old tare and commits after that
     * look keeps it. On MariaDB only until it writes its entry, which locks the type it refers to; on PostgreSQL until
     * it commits, because the lock of a foreign key does not conflict with a change of the tare there. Closing this
     * would take a lock of the container type in every booking.
     *
     * @param type not yet changed
     */
    void follow(ContainerType type, BigDecimal newTareWeight);
}
