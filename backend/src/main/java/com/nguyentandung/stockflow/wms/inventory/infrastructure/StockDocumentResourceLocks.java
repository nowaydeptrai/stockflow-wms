package com.nguyentandung.stockflow.wms.inventory.infrastructure;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class StockDocumentResourceLocks {
    private final JdbcClient jdbc;

    StockDocumentResourceLocks(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public record Product(long id, long baseUnitId, boolean trackBatch, boolean trackExpiry) {}
    public record Batch(long id, long productId, LocalDate expiresOn) {}
    public record Location(long id, long warehouseId) {}

    public List<Product> lockProducts(Collection<Long> ids) {
        return ids.isEmpty() ? List.of() : jdbc.sql("""
                SELECT id, base_unit_id, track_batch, track_expiry FROM products
                WHERE id IN (:ids) AND deleted_at IS NULL AND status='ACTIVE' ORDER BY id FOR UPDATE
                """).param("ids", ids).query(Product.class).list();
    }

    public List<Batch> lockBatches(Collection<Long> ids) {
        return ids.isEmpty() ? List.of() : jdbc.sql("""
                SELECT id, product_id, expires_on FROM batches WHERE id IN (:ids) ORDER BY product_id, id FOR SHARE
                """).param("ids", ids).query(Batch.class).list();
    }

    public List<Long> lockWarehouses(Collection<Long> ids) {
        return jdbc.sql("""
                SELECT id FROM warehouses WHERE id IN (:ids) AND deleted_at IS NULL AND status='ACTIVE'
                ORDER BY id FOR UPDATE
                """).param("ids", ids).query(Long.class).list();
    }

    public List<Location> lockLocations(Collection<Long> ids, Collection<Long> warehouses) {
        return ids.isEmpty() ? List.of() : jdbc.sql("""
                SELECT id, warehouse_id FROM locations WHERE id IN (:ids) AND warehouse_id IN (:warehouses)
                AND deleted_at IS NULL AND status='ACTIVE' ORDER BY warehouse_id, id FOR UPDATE
                """).param("ids", ids).param("warehouses", warehouses).query(Location.class).list();
    }

}
