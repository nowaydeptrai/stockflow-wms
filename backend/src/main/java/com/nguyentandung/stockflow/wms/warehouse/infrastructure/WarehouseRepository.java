package com.nguyentandung.stockflow.wms.warehouse.infrastructure;

import com.nguyentandung.stockflow.wms.shared.persistence.MasterStatus;
import com.nguyentandung.stockflow.wms.warehouse.domain.Warehouse;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface WarehouseRepository extends JpaRepository<Warehouse, Long> {
    String VISIBLE = """
            w.deletedAt is null and (:global = true or (w.status = :active and exists (
                select 1 from UserWarehouseAccess a where a.id.userId = :userId and a.id.warehouseId = w.id
            )))
            """;

    Optional<Warehouse> findByCodeAndDeletedAtIsNull(String code);

    @Query("select w from Warehouse w where w.id = :id and " + VISIBLE)
    Optional<Warehouse> findVisible(long id, long userId, boolean global, MasterStatus active);

    @Query("select count(w) > 0 from Warehouse w where w.id = :id and " + VISIBLE)
    boolean existsVisible(long id, long userId, boolean global, MasterStatus active);

    @Query("select w from Warehouse w where " + VISIBLE + """
            and (:status is null or w.status = :status)
            and (lower(w.code) like :pattern escape '!' or lower(w.name) like :pattern escape '!')
            """)
    Page<Warehouse> search(long userId, boolean global, MasterStatus active, MasterStatus status,
            String pattern, Pageable pageable);

    @Query(value = "select * from warehouses where id = :id and deleted_at is null for update", nativeQuery = true)
    Optional<Warehouse> findForUpdate(long id);

    @Query(value = """
            select exists (
                select 1 from stock_balances
                where warehouse_id = :id and (quantity_on_hand > 0 or quantity_reserved > 0)
                union all
                select 1 from stock_reservations r join stock_balances b on b.id = r.stock_balance_id
                where b.warehouse_id = :id and r.status = 'ACTIVE'
                union all
                select 1 from purchase_orders where warehouse_id = :id
                  and status in ('DRAFT', 'PENDING_APPROVAL', 'CONFIRMED')
                union all
                select 1 from sales_orders o where o.warehouse_id = :id and o.currency is not null
                  and o.status in ('DRAFT', 'PENDING_APPROVAL', 'CONFIRMED')
                  and not exists (select 1 from sales_order_items i where i.sales_order_id=o.id and i.order_unit_id is null)
                union all
                select 1 from goods_receipts where warehouse_id = :id
                  and status in ('DRAFT', 'PENDING_APPROVAL', 'CONFIRMED')
                union all
                select 1 from goods_issues where warehouse_id = :id
                  and status in ('DRAFT', 'PENDING_APPROVAL', 'CONFIRMED')
                union all
                select 1 from stock_adjustments where warehouse_id = :id
                  and status in ('DRAFT', 'PENDING_APPROVAL', 'CONFIRMED')
                union all
                select 1 from stock_transfers where (source_warehouse_id = :id or destination_warehouse_id = :id)
                  and status in ('DRAFT', 'PENDING_APPROVAL', 'CONFIRMED')
            )
            """, nativeQuery = true)
    boolean hasDeactivationBlockers(long id);
}
