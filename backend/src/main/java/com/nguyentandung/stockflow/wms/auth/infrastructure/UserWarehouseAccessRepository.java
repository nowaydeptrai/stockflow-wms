package com.nguyentandung.stockflow.wms.auth.infrastructure;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import com.nguyentandung.stockflow.wms.auth.domain.UserWarehouseAccess;
import com.nguyentandung.stockflow.wms.auth.domain.UserWarehouseAccessId;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

public interface UserWarehouseAccessRepository extends Repository<UserWarehouseAccess, UserWarehouseAccessId> {
    Optional<UserWarehouseAccess> findById(UserWarehouseAccessId id);

    @Query("select a from UserWarehouseAccess a where a.id.userId = :userId order by a.id.warehouseId")
    List<UserWarehouseAccess> findAssignments(long userId);

    @Query(value = """
            select w.id from warehouses w
            where w.status = 'ACTIVE' and w.deleted_at is null
              and (:globalAccess or exists (select 1 from user_warehouse_access a
                  where a.user_id = :userId and a.warehouse_id = w.id))
            order by w.id
            """, nativeQuery = true)
    List<Long> findActiveWarehouseIds(long userId, boolean globalAccess);

    @Query(value = """
            select exists(select 1 from warehouses w
                where w.id = :warehouseId and w.status = 'ACTIVE' and w.deleted_at is null)
            """, nativeQuery = true)
    boolean isActiveWarehouse(long warehouseId);

    @Query(value = "select id from warehouses where id in (:ids) order by id for update", nativeQuery = true)
    List<Long> lockWarehouses(Collection<Long> ids);

    @Query(value = """
            select id from warehouses where id in (:ids) and status = 'ACTIVE' and deleted_at is null
            """, nativeQuery = true)
    List<Long> findActiveWarehouseIdsIn(Collection<Long> ids);

    @Modifying
    @Query(value = """
            insert into user_warehouse_access (user_id, warehouse_id, assigned_by)
            values (:userId, :warehouseId, :assignedBy)
            on conflict (user_id, warehouse_id) do nothing
            """, nativeQuery = true)
    int assign(long userId, long warehouseId, long assignedBy);

    @Modifying
    @Query("delete from UserWarehouseAccess a where a.id = :id")
    int remove(UserWarehouseAccessId id);
}
