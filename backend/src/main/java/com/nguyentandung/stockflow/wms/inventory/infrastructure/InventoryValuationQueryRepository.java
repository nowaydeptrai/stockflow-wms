package com.nguyentandung.stockflow.wms.inventory.infrastructure;

import com.nguyentandung.stockflow.wms.inventory.application.InventoryQueryModels.InventoryPage;
import com.nguyentandung.stockflow.wms.inventory.application.InventoryQueryModels.Paging;
import com.nguyentandung.stockflow.wms.inventory.application.InventoryValuationQueryService.View;
import com.nguyentandung.stockflow.wms.inventory.domain.MovingAverage;
import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class InventoryValuationQueryRepository {
    private final JdbcClient jdbc;

    InventoryValuationQueryRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public InventoryPage<View> list(List<Long> scope, Long warehouse, Long product, Paging paging) {
        var params = new HashMap<String, Object>();
        params.put("scope", scope);
        String criteria = " where warehouse_id in (:scope)";
        if (warehouse != null) {
            criteria += " and warehouse_id=:warehouse";
            params.put("warehouse", warehouse);
        }
        if (product != null) {
            criteria += " and product_id=:product";
            params.put("product", product);
        }
        long count = jdbc.sql("select count(*) from inventory_valuations" + criteria)
                .params(params).query(Long.class).single();
        var rows = jdbc.sql("""
                select warehouse_id,product_id,physical_quantity,inventory_value,currency
                from inventory_valuations
                """ + criteria + " order by warehouse_id,product_id limit :size offset :offset")
                .params(params).param("size", paging.size()).param("offset", (long) paging.page() * paging.size())
                .query((rs, row) -> {
                    var quantity = rs.getBigDecimal("physical_quantity");
                    var value = rs.getBigDecimal("inventory_value");
                    return new View(rs.getLong("warehouse_id"), rs.getLong("product_id"), quantity, value,
                            MovingAverage.average(quantity, value), rs.getString("currency"));
                }).list();
        return new InventoryPage<>(rows, paging, count);
    }

    public record Totals(BigDecimal physicalQuantity, BigDecimal valuationQuantity, BigDecimal inventoryValue,
                         BigDecimal ledgerQuantity, BigDecimal ledgerValue, long movementsWithoutEvidence) {}

    public Totals totals(long warehouse, long product) {
        return jdbc.sql("""
                with ledger as (
                    select coalesce(sum(m.quantity),0) as ledger_quantity,
                        coalesce(sum(e.value_delta),0) as ledger_value,
                        count(*) filter (where e.movement_id is null) as movements_without_evidence
                    from stock_movements m left join stock_posting_evidence e on e.movement_id=m.id
                    where m.warehouse_id=:warehouse and m.product_id=:product
                )
                select (select coalesce(sum(quantity_on_hand),0) from stock_balances
                        where warehouse_id=:warehouse and product_id=:product) as physical_quantity,
                    v.physical_quantity as valuation_quantity,v.inventory_value,
                    ledger_quantity,ledger_value,movements_without_evidence
                from ledger left join inventory_valuations v on v.warehouse_id=:warehouse and v.product_id=:product
                """).param("warehouse", warehouse).param("product", product).query(Totals.class).single();
    }
}
