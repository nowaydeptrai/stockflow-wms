package com.nguyentandung.stockflow.wms.warehouse.infrastructure;

import com.nguyentandung.stockflow.wms.shared.persistence.MasterStatus;
import com.nguyentandung.stockflow.wms.warehouse.domain.Location;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface LocationRepository extends JpaRepository<Location, Long> {
    String SCOPED = "l.deletedAt is null and w.id = :warehouseId and " + WarehouseRepository.VISIBLE;

    Optional<Location> findByWarehouse_IdAndCodeAndDeletedAtIsNullAndWarehouse_DeletedAtIsNull(long warehouseId, String code);

    @Query("select l from Location l join l.warehouse w where l.id = :id and " + SCOPED)
    Optional<Location> findVisible(long warehouseId, long id, long userId, boolean global, MasterStatus active);

    @Query("select l from Location l join l.warehouse w where " + SCOPED + """
            and (:status is null or l.status = :status)
            and (lower(l.code) like :pattern escape '!' or lower(l.name) like :pattern escape '!')
            """)
    Page<Location> search(long warehouseId, long userId, boolean global, MasterStatus active,
            MasterStatus status, String pattern, Pageable pageable);

    @Query(value = """
            select * from locations where id = :id and warehouse_id = :warehouseId and deleted_at is null for update
            """, nativeQuery = true)
    Optional<Location> findForUpdate(long warehouseId, long id);

    @Query(value = """
            select exists (
                select 1 from stock_balances
                where location_id = :id and (quantity_on_hand > 0 or quantity_reserved > 0)
                union all
                select 1 from stock_reservations r join stock_balances b on b.id = r.stock_balance_id
                where b.location_id = :id and r.status = 'ACTIVE'
                union all
                select 1 from goods_receipt_items i join goods_receipts d on d.id = i.goods_receipt_id
                where i.location_id = :id and d.status in ('DRAFT', 'PENDING_APPROVAL', 'CONFIRMED')
                union all
                select 1 from goods_issue_items i join goods_issues d on d.id = i.goods_issue_id
                where i.location_id = :id and d.status in ('DRAFT', 'PENDING_APPROVAL', 'CONFIRMED')
                union all
                select 1 from stock_adjustment_items i join stock_adjustments d on d.id = i.stock_adjustment_id
                where i.location_id = :id and d.status in ('DRAFT', 'PENDING_APPROVAL', 'CONFIRMED')
                union all
                select 1 from stock_transfer_items i join stock_transfers d on d.id = i.stock_transfer_id
                where (i.source_location_id = :id or i.destination_location_id = :id)
                  and d.status in ('DRAFT', 'PENDING_APPROVAL', 'CONFIRMED')
            )
            """, nativeQuery = true)
    boolean hasDeactivationBlockers(long id);
}
