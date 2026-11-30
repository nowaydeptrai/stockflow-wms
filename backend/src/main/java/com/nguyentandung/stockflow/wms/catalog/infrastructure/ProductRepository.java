package com.nguyentandung.stockflow.wms.catalog.infrastructure;

import com.nguyentandung.stockflow.wms.catalog.domain.Product;
import java.util.Optional;
import com.nguyentandung.stockflow.wms.shared.persistence.MasterStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ProductRepository extends JpaRepository<Product, Long> {

    @EntityGraph(attributePaths = {"category", "baseUnit"})
    Optional<Product> findBySkuAndDeletedAtIsNull(String sku);

    @EntityGraph(attributePaths = {"category", "baseUnit"})
    Optional<Product> findByIdAndDeletedAtIsNull(long id);

    @Query(value = "select * from products where id = :id and deleted_at is null for update", nativeQuery = true)
    Optional<Product> findForUpdate(@Param("id") long id);

    @EntityGraph(attributePaths = {"category", "baseUnit"})
    @Query("""
            select p from Product p where p.deletedAt is null and (:status is null or p.status = :status)
              and (:categoryId is null or p.category.id = :categoryId)
              and (:unitId is null or p.baseUnit.id = :unitId)
              and (:batch is null or p.trackBatch = :batch)
              and (:expiry is null or p.trackExpiry = :expiry)
              and (lower(p.sku) like :pattern escape '!' or lower(p.name) like :pattern escape '!')
            """)
    Page<Product> search(@Param("status") MasterStatus status, @Param("categoryId") Long categoryId,
            @Param("unitId") Long unitId, @Param("batch") Boolean batch, @Param("expiry") Boolean expiry,
            @Param("pattern") String pattern, Pageable pageable);

    @Query(value = """
            select exists (
                select 1 from batches where product_id=:id
                union all select 1 from stock_balances where product_id=:id
                union all select 1 from stock_movements where product_id=:id
                union all select 1 from stock_reservations where product_id=:id
                union all select 1 from purchase_order_items where product_id=:id
                union all select 1 from goods_receipt_items where product_id=:id
                union all select 1 from sales_order_items where product_id=:id
                union all select 1 from goods_issue_items where product_id=:id
                union all select 1 from stock_transfer_items where product_id=:id
                union all select 1 from stock_adjustment_items where product_id=:id
            )
            """, nativeQuery = true)
    boolean hasOperationalHistory(@Param("id") long id);
}
