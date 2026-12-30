package de.tiktak.grocman.masterdata.persistence;

import de.tiktak.grocman.masterdata.domain.Product;
import de.tiktak.grocman.masterdata.domain.ProductLabel;
import de.tiktak.grocman.masterdata.domain.ProductNameKey;
import de.tiktak.grocman.masterdata.domain.ProductPicture;
import de.tiktak.grocman.masterdata.domain.ProductVersion;
import de.tiktak.grocman.masterdata.domain.UsageCount;
import jakarta.persistence.LockModeType;
import jakarta.persistence.QueryHint;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.hibernate.jpa.SpecHints;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.QueryHints;
import org.springframework.data.repository.query.Param;

public interface ProductRepository extends NamedRecordRepository<Product> {

    /** With every referenced record (all to-one), so that a page needs no query per product. */
    @Override
    @EntityGraph(attributePaths = {"productGroup", "parentProduct", "stockUnit", "purchaseUnit", "consumeUnit",
        "defaultContainerType", "defaultLocation", "consumeLocation", "defaultStore", "nutritionRefUnit"})
    Page<Product> findAll(Specification<Product> specification, Pageable pageable);

    boolean existsByParentProductId(long parentProductId);

    /** The products locked for update, in the order of their ids (so that concurrent callers cannot deadlock). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @QueryHints(@QueryHint(name = SpecHints.HINT_SPEC_LOCK_TIMEOUT, value = "" + StoreRepository.LOCK_TIMEOUT_MILLIS))
    @Query("select p from Product p where p.id in :ids order by p.id")
    List<Product> findLockedByIdIn(@Param("ids") Collection<Long> ids);

    /** The versions of these products as they are committed, or changed in this transaction. */
    @Query("select new de.tiktak.grocman.masterdata.domain.ProductVersion(p.id, p.version) from Product p "
            + "where p.id in :ids")
    List<ProductVersion> findVersions(@Param("ids") Collection<Long> ids);

    /** The pictures of all products, also of those without one. */
    @Query("select new de.tiktak.grocman.masterdata.domain.ProductPicture(p.id, p.version, p.name, p.pictureFileId) "
            + "from Product p")
    List<ProductPicture> findPictures();

    /** The picture of one product. */
    @Query("select new de.tiktak.grocman.masterdata.domain.ProductPicture(p.id, p.version, p.name, p.pictureFileId) "
            + "from Product p where p.id = :id")
    Optional<ProductPicture> findPicture(@Param("id") long id);

    /** The names of all products. */
    @Query("select new de.tiktak.grocman.masterdata.domain.ProductNameKey(p.id, p.name, p.normalizedName) "
            + "from Product p")
    List<ProductNameKey> findNames();

    /** The products with these comparison keys. */
    @Query("select new de.tiktak.grocman.masterdata.domain.ProductNameKey(p.id, p.name, p.normalizedName) "
            + "from Product p where p.normalizedName in :keys")
    List<ProductNameKey> findNameKeys(@Param("keys") Collection<String> keys);

    /** The products among {@code ids} that are the parent of a product not among them (FM-P-2). */
    @Query("select distinct p.parentProduct.id from Product p where p.parentProduct.id in :ids and p.id not in :ids")
    List<Long> findParentsOfOthers(@Param("ids") Collection<Long> ids);

    /** Children per parent product (FM-P-2). */
    @Query("select new de.tiktak.grocman.masterdata.domain.UsageCount(p.parentProduct.id, count(p)) from Product p "
            + "where p.parentProduct.id in :ids group by p.parentProduct.id")
    List<UsageCount> countByParents(@Param("ids") Collection<Long> ids);

    /** Products per product group. */
    @Query("select new de.tiktak.grocman.masterdata.domain.UsageCount(p.productGroup.id, count(p)) from Product p "
            + "where p.productGroup.id in :ids group by p.productGroup.id")
    List<UsageCount> countByProductGroups(@Param("ids") Collection<Long> ids);

    /** Products per default location. */
    @Query("select new de.tiktak.grocman.masterdata.domain.UsageCount(p.defaultLocation.id, count(p)) from Product p "
            + "where p.defaultLocation.id in :ids group by p.defaultLocation.id")
    List<UsageCount> countByDefaultLocations(@Param("ids") Collection<Long> ids);

    /** Products per consume location. */
    @Query("select new de.tiktak.grocman.masterdata.domain.UsageCount(p.consumeLocation.id, count(p)) from Product p "
            + "where p.consumeLocation.id in :ids group by p.consumeLocation.id")
    List<UsageCount> countByConsumeLocations(@Param("ids") Collection<Long> ids);

    /** Products per default store. */
    @Query("select new de.tiktak.grocman.masterdata.domain.UsageCount(p.defaultStore.id, count(p)) from Product p "
            + "where p.defaultStore.id in :ids group by p.defaultStore.id")
    List<UsageCount> countByDefaultStores(@Param("ids") Collection<Long> ids);

    /** Products per proposed container type. */
    @Query("select new de.tiktak.grocman.masterdata.domain.UsageCount(p.defaultContainerType.id, count(p)) "
            + "from Product p where p.defaultContainerType.id in :ids group by p.defaultContainerType.id")
    List<UsageCount> countByContainerTypes(@Param("ids") Collection<Long> ids);

    /** Products per unit, in whatever role; a product using a unit in several roles counts once. */
    @Query("select new de.tiktak.grocman.masterdata.domain.UsageCount(u.id, count(p)) from Unit u, Product p "
            + "where u.id in :ids and (p.stockUnit.id = u.id or p.purchaseUnit.id = u.id or p.consumeUnit.id = u.id "
            + "or p.nutritionRefUnit.id = u.id) group by u.id")
    List<UsageCount> countByUnits(@Param("ids") Collection<Long> ids);

    /** Products per tag (FM-K-4). */
    @Query("select new de.tiktak.grocman.masterdata.domain.UsageCount(k, count(p)) from Product p join p.keyIds k "
            + "where k in :ids group by k")
    List<UsageCount> countByKeys(@Param("ids") Collection<Long> ids);

    /** What labels show of the products (FM-QR-3). */
    @Query("select new de.tiktak.grocman.masterdata.domain.ProductLabel(p.id, p.version, p.name, p.labelText, "
            + "p.active) from Product p where p.id in :ids")
    List<ProductLabel> findLabelsByIdIn(@Param("ids") Collection<Long> ids);
}
