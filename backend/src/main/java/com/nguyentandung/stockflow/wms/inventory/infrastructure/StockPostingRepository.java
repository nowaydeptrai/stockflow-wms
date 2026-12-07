package com.nguyentandung.stockflow.wms.inventory.infrastructure;

import com.nguyentandung.stockflow.wms.catalog.application.UnitModels.QuantityView;
import com.nguyentandung.stockflow.wms.inventory.domain.MovingAverage.Change;
import java.math.BigDecimal;
import java.sql.Types;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class StockPostingRepository {
    private final JdbcClient jdbc;

    StockPostingRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public record Source(long productId, long locationId, Long batchId, Long partnerId, BigDecimal quantity,
                         BigDecimal unitCost, String status, long documentVersion, Long salesOrderId,
                         Long salesOrderItemId) {}
    public record Pool(String currency, BigDecimal physicalQuantity, BigDecimal inventoryValue) {}
    public record Balance(long id, BigDecimal quantityOnHand, BigDecimal quantityReserved) {}
    public record Replay(long movementId, long warehouseId, long productId, long locationId, Long batchId,
                         BigDecimal quantity, BigDecimal unitCost, BigDecimal originalQuantity, Long originalUnitId,
                         String refType, long refId, long refLineId, String movementType) {}

    public Optional<Source> source(boolean receipt, long document, long line, long warehouse, boolean lock) {
        String stem = receipt ? "goods_receipt" : "goods_issue";
        String partner = receipt ? "supplier_id" : "customer_id";
        String sales = receipt ? "null::bigint as sales_order_id,null::bigint as sales_order_item_id"
                : "h.sales_order_id,i.sales_order_item_id";
        if (lock && jdbc.sql("select id from " + stem + "s where id=:document and warehouse_id=:warehouse for update")
                .param("document", document).param("warehouse", warehouse).query(Long.class).optional().isEmpty()) {
            return Optional.empty();
        }
        return jdbc.sql("""
                select i.product_id,i.location_id,i.batch_id,h.%s as partner_id,i.quantity,i.unit_cost,
                    h.status,h.version as document_version,%s
                from %s_items i join %ss h on h.id=i.%s_id
                where h.id=:document and i.id=:line and h.warehouse_id=:warehouse
                """.formatted(partner, sales, stem, stem, stem) + (lock ? " for update of i" : ""))
                .param("document", document).param("line", line).param("warehouse", warehouse)
                .query(Source.class).optional();
    }

    public boolean activePartner(boolean receipt, long id) {
        String table = receipt ? "suppliers" : "customers";
        return jdbc.sql("select id from " + table + " where id=:id and deleted_at is null and status='ACTIVE' for share")
                .param("id", id).query(Long.class).optional().isPresent();
    }

    public void lockActor(long id) {
        jdbc.sql("select id from users where id=:id for share").param("id", id).query(Long.class).single();
    }

    public boolean isReadCommitted() {
        return "read committed".equals(jdbc.sql("show transaction_isolation").query(String.class).single());
    }

    public void lockUnits() {
        jdbc.sql("select 1 from pg_advisory_xact_lock_shared(941401, 2)").query(Integer.class).single();
    }

    public void lockBatch(long id) {
        jdbc.sql("select id from batches where id=:id for share").param("id", id).query(Long.class).single();
    }

    public BigDecimal physical(long warehouse, long product) {
        return jdbc.sql("""
                select coalesce(sum(quantity_on_hand),0) from stock_balances
                where warehouse_id=:warehouse and product_id=:product
                """).param("warehouse", warehouse).param("product", product).query(BigDecimal.class).single();
    }

    public Optional<Pool> pool(long warehouse, long product) {
        return jdbc.sql("""
                select currency,physical_quantity,inventory_value from inventory_valuations
                where warehouse_id=:warehouse and product_id=:product for update
                """).param("warehouse", warehouse).param("product", product).query(Pool.class).optional();
    }

    public void initializePool(long warehouse, long product, String currency) {
        jdbc.sql("""
                insert into inventory_valuations(warehouse_id,product_id,currency,physical_quantity,inventory_value)
                values (:warehouse,:product,:currency,0,0) on conflict (warehouse_id,product_id) do nothing
                """).param("warehouse", warehouse).param("product", product).param("currency", currency).update();
    }

    public String pinCurrency(String configured) {
        var existing = jdbc.sql("select currency from inventory_valuation_currency where singleton")
                .query(String.class).optional();
        if (existing.isPresent()) {
            return existing.get();
        }
        jdbc.sql("insert into inventory_valuation_currency(currency) values (:currency) on conflict do nothing")
                .param("currency", configured).update();
        return jdbc.sql("select currency from inventory_valuation_currency where singleton").query(String.class).single();
    }

    public Optional<Balance> balance(long warehouse, long location, long product, Long batch) {
        return coordinate("""
                select id,quantity_on_hand,quantity_reserved from stock_balances
                where warehouse_id=:warehouse and location_id=:location and product_id=:product
                    and batch_id is not distinct from cast(:batch as bigint) for update
                """, warehouse, location, product, batch).query(Balance.class).optional();
    }

    public void initializeBalance(long warehouse, long location, long product, Long batch, long actor) {
        coordinate("""
                insert into stock_balances(warehouse_id,location_id,product_id,batch_id,created_by,updated_by)
                values (:warehouse,:location,:product,:batch,:actor,:actor)
                on conflict on constraint uq_stock_balances_1 do nothing
                """, warehouse, location, product, batch).param("actor", actor).update();
    }

    public BigDecimal activeReserved(long balance) {
        return jdbc.sql("""
                select coalesce(sum(quantity),0) from stock_reservations
                where stock_balance_id=:balance and status='ACTIVE'
                """).param("balance", balance).query(BigDecimal.class).single();
    }

    public void writeBalance(long id, BigDecimal quantity, BigDecimal reserved, BigDecimal average, long actor) {
        jdbc.sql("""
                update stock_balances set quantity_on_hand=:quantity,quantity_reserved=:reserved,average_unit_cost=:average,
                    updated_by=:actor,updated_at=now(),version=version+1 where id=:id
                """).param("quantity", quantity).param("reserved", reserved)
                .param("average", average).param("actor", actor).param("id", id).update();
    }

    public void writeReserved(long id, BigDecimal reserved, long actor) {
        jdbc.sql("""
                update stock_balances set quantity_reserved=:reserved,updated_by=:actor,updated_at=now(),
                    version=version+1 where id=:id
                """).param("reserved", reserved).param("actor", actor).param("id", id).update();
    }

    public void writePool(long warehouse, long product, Change change) {
        jdbc.sql("""
                update inventory_valuations set physical_quantity=:quantity, inventory_value=:value
                where warehouse_id=:warehouse and product_id=:product
                """).param("quantity", change.quantity()).param("value", change.value())
                .param("warehouse", warehouse).param("product", product).update();
    }

    public Optional<Replay> replay(String key, String refType, long document, long line, String movement) {
        return jdbc.sql("""
                select m.id as movement_id,m.warehouse_id,m.product_id,m.location_id,m.batch_id,m.quantity,m.unit_cost,
                    e.original_quantity,e.original_unit_id,m.ref_type,m.ref_id,m.ref_line_id,m.movement_type
                from stock_movements m left join stock_posting_evidence e on e.movement_id=m.id
                where m.posting_key=:key or
                    (m.ref_type=:refType and m.ref_id=:document and m.ref_line_id=:line and m.movement_type=:movement)
                """).param("key", key).param("refType", refType).param("document", document)
                .param("line", line).param("movement", movement).query(Replay.class).optional();
    }

    public long append(long warehouse, Source source, String key, String refType, long document, long line,
                       String movement, BigDecimal quantity, BigDecimal cost, long actor) {
        return append(warehouse, source.locationId(), source.productId(), source.batchId(), key, refType,
                document, line, movement, quantity, cost, actor);
    }

    public long append(long warehouse, long location, long product, Long batch, String key, String refType,
                       long document, long line, String movement, BigDecimal quantity, BigDecimal cost, long actor) {
        return coordinate("""
                insert into stock_movements(warehouse_id,location_id,product_id,batch_id,posting_key,ref_type,
                    ref_id,ref_line_id,movement_type,quantity,unit_cost,created_by)
                values (:warehouse,:location,:product,:batch,:key,:refType,:document,:line,:movement,:quantity,:cost,:actor)
                returning id
                """, warehouse, location, product, batch)
                .param("key", key).param("refType", refType).param("document", document).param("line", line)
                .param("movement", movement).param("quantity", quantity).param("cost", cost).param("actor", actor)
                .query(Long.class).single();
    }

    public void appendEvidence(long movement, QuantityView conversion, String currency, BigDecimal delta) {
        jdbc.sql("""
                insert into stock_posting_evidence(movement_id,original_quantity,original_unit_id,base_unit_id,
                    conversion_id,conversion_version,factor,direction,currency,value_delta)
                values (:movement,:quantity,:unit,:base,:conversion,:version,:factor,:direction,:currency,:delta)
                """).param("movement", movement).param("quantity", conversion.sourceQuantity())
                .param("unit", conversion.fromUnitId()).param("base", conversion.toUnitId())
                .param("conversion", conversion.conversionId(), Types.BIGINT)
                .param("version", conversion.conversionVersion(), Types.BIGINT)
                .param("factor", conversion.factor()).param("direction", conversion.direction().name())
                .param("currency", currency).param("delta", delta).update();
    }

    private JdbcClient.StatementSpec coordinate(String sql, long warehouse, long location, long product, Long batch) {
        return jdbc.sql(sql).param("warehouse", warehouse).param("location", location).param("product", product)
                .param("batch", batch, Types.BIGINT);
    }
}
