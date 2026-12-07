package com.nguyentandung.stockflow.wms.inventory.infrastructure;

import static com.nguyentandung.stockflow.wms.inventory.application.InventoryQueryModels.*;
import static com.nguyentandung.stockflow.wms.inventory.application.StockMovementQueryModels.*;

import com.nguyentandung.stockflow.wms.inventory.domain.MovementType;
import com.nguyentandung.stockflow.wms.shared.persistence.DocumentType;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class StockMovementQueryRepository {
    private static final String SOURCE_VISIBLE = """
            m.ref_type in (:sourceTypes) and (m.ref_type<>'STOCK_TRANSFER' or exists (
                select 1 from stock_transfers h where h.id=m.ref_id
                    and h.source_warehouse_id in (:warehouses) and h.destination_warehouse_id in (:warehouses)
            )) and (m.ref_type<>'STOCK_ADJUSTMENT' or exists (
                select 1 from stock_adjustments h where h.id=m.ref_id
                    and h.warehouse_id=m.warehouse_id and h.warehouse_id in (:warehouses)
            ))
            """;
    private static final String PROJECTION = """
            select m.id,m.product_id,m.warehouse_id,m.location_id,m.batch_id,m.movement_type,m.quantity,m.created_at,
                case when %1$s then m.ref_type end as source_type,
                case when %1$s then m.ref_id end as source_id,
                case when %1$s then m.ref_line_id end as source_line_id,
                case when %1$s then m.posting_key end as posting_key,
                e.movement_id as conversion_movement,e.original_quantity,e.original_unit_id,e.base_unit_id,
                e.conversion_id,e.conversion_version,e.factor,e.direction as conversion_direction,
                case when :reservationVisible and %1$s and m.movement_type='ISSUE' and e.movement_id is not null
                     then r.movement_id is not null end as reservation_backed
            from %2$s m
            left join stock_posting_evidence e on e.movement_id=m.id
            left join stock_reservation_operations r on r.movement_id=m.id
            """;

    private final JdbcClient jdbc;

    StockMovementQueryRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public InventoryPage<View> list(List<Long> warehouses, List<String> sources, boolean reservationVisible,
                                    Filter filter, Paging paging, boolean ascending) {
        var criteria = new Criteria(warehouses);
        criteria.add("m.product_id = :product", "product", filter.productId());
        criteria.add("m.warehouse_id = :warehouse", "warehouse", filter.warehouseId());
        criteria.add("m.location_id = :location", "location", filter.locationId());
        criteria.add("m.batch_id = :batch", "batch", filter.batchId());
        criteria.add("m.movement_type = :movementType", "movementType", enumName(filter.movementType()));
        criteria.add("m.created_at >= :postedFrom", "postedFrom", filter.postedFrom());
        criteria.add("m.created_at < :postedBefore", "postedBefore", filter.postedBefore());
        criteria.add("m.ref_type = :sourceType", "sourceType", enumName(filter.sourceType()));
        criteria.add("m.ref_id = :sourceId", "sourceId", filter.sourceId());
        criteria.add("m.ref_line_id = :sourceLineId", "sourceLineId", filter.sourceLineId());
        criteria.add("m.posting_key = :postingKey", "postingKey", filter.postingKey());
        if (filter.postingKey() != null || filter.sourceType() == DocumentType.STOCK_TRANSFER
                || filter.sourceType() == DocumentType.STOCK_ADJUSTMENT) {
            criteria.add(SOURCE_VISIBLE, "sourceTypes", sources);
        }
        if (filter.direction() != null) {
            criteria.sql.append(filter.direction() == Direction.IN ? " and m.quantity > 0" : " and m.quantity < 0");
        }
        long total = jdbc.sql("select count(*) from stock_movements m" + criteria.sql).params(criteria.params)
                .query(Long.class).single();
        long offset = (long) paging.page() * paging.size();
        if (offset >= total) {
            return new InventoryPage<>(List.of(), paging, total);
        }
        String sort = ascending ? "m.created_at asc,m.id asc" : "m.created_at desc,m.id desc";
        String pageRows = """
                (select m.id,m.product_id,m.warehouse_id,m.location_id,m.batch_id,m.movement_type,m.quantity,
                    m.created_at,m.ref_type,m.ref_id,m.ref_line_id,m.posting_key from stock_movements m
                """ + criteria.sql + " order by " + sort + " limit :limit offset :offset)";
        var rows = query(PROJECTION.formatted(SOURCE_VISIBLE, pageRows) + " order by " + sort,
                criteria, sources, reservationVisible).param("limit", paging.size()).param("offset", offset)
                .query(StockMovementQueryRepository::view).list();
        return new InventoryPage<>(rows, paging, total);
    }

    public Optional<View> detail(long id, List<Long> scope, List<String> sources, boolean reservationVisible) {
        var criteria = new Criteria(scope);
        criteria.add("m.id=:id", "id", id);
        return query(PROJECTION.formatted(SOURCE_VISIBLE, "stock_movements") + criteria.sql, criteria, sources, reservationVisible)
                .query(StockMovementQueryRepository::view).optional();
    }

    public Optional<Long> historicalBatchProduct(long batch, List<Long> scope) {
        var criteria = new Criteria(scope);
        criteria.add("m.batch_id=:batch", "batch", batch);
        return jdbc.sql("select m.product_id from stock_movements m" + criteria.sql + " limit 1")
                .params(criteria.params).query(Long.class).optional();
    }

    public record Totals(BigDecimal physical, BigDecimal ledgerNet, BigDecimal reserved, BigDecimal activeReservations,
                         BigDecimal valuationQuantity, long inconsistentReservationBalances, long movementsWithoutEvidence) {}

    public Totals totals(long warehouse, long product) {
        return jdbc.sql("""
                with balances as (
                    select b.quantity_on_hand,b.quantity_reserved,coalesce(r.quantity,0) as active
                    from stock_balances b
                    left join lateral (
                        select sum(quantity) as quantity from stock_reservations
                        where stock_balance_id=b.id and status='ACTIVE'
                    ) r on true
                    where b.warehouse_id=:warehouse and b.product_id=:product
                ), ledger as (
                    select coalesce(sum(m.quantity),0) as ledger_net,
                        count(*) filter (where e.movement_id is null) as movements_without_evidence
                    from stock_movements m left join stock_posting_evidence e on e.movement_id=m.id
                    where m.warehouse_id=:warehouse and m.product_id=:product
                )
                select (select coalesce(sum(quantity_on_hand),0) from balances) as physical,
                    (select coalesce(sum(quantity_reserved),0) from balances) as reserved,
                    (select coalesce(sum(active),0) from balances) as active_reservations,
                    (select count(*) from balances where quantity_reserved <> active) as inconsistent_reservation_balances,
                    (select physical_quantity from inventory_valuations
                        where warehouse_id=:warehouse and product_id=:product) as valuation_quantity,
                    ledger_net,movements_without_evidence from ledger
                """).param("warehouse", warehouse).param("product", product).query(Totals.class).single();
    }

    private JdbcClient.StatementSpec query(String sql, Criteria criteria, List<String> sources, boolean reservations) {
        return jdbc.sql(sql).params(criteria.params).param("sourceTypes", sources).param("reservationVisible", reservations);
    }

    private static View view(ResultSet rs, int row) throws SQLException {
        BigDecimal quantity = rs.getBigDecimal("quantity");
        String source = rs.getString("source_type");
        Conversion conversion = rs.getObject("conversion_movement", Long.class) == null ? null
                : new Conversion(rs.getBigDecimal("original_quantity"), rs.getLong("original_unit_id"),
                    rs.getLong("base_unit_id"), rs.getObject("conversion_id", Long.class),
                    rs.getObject("conversion_version", Long.class), rs.getBigDecimal("factor"),
                    rs.getString("conversion_direction"));
        return new View(rs.getLong("id"), rs.getLong("product_id"), rs.getLong("warehouse_id"),
                rs.getLong("location_id"), rs.getObject("batch_id", Long.class),
                MovementType.valueOf(rs.getString("movement_type")), quantity.signum() > 0 ? Direction.IN : Direction.OUT,
                quantity, rs.getObject("created_at", OffsetDateTime.class),
                source == null ? null : DocumentType.valueOf(source), rs.getObject("source_id", Long.class),
                rs.getObject("source_line_id", Long.class), rs.getString("posting_key"), conversion,
                rs.getObject("reservation_backed", Boolean.class));
    }

    private static String enumName(Enum<?> value) {
        return value == null ? null : value.name();
    }

    private static final class Criteria {
        final StringBuilder sql;
        final Map<String, Object> params = new HashMap<>();

        Criteria(List<Long> warehouses) {
            sql = new StringBuilder(" where m.warehouse_id in (:warehouses)");
            if (warehouses.isEmpty()) {
                sql.append(" and false");
            }
            params.put("warehouses", warehouses.isEmpty() ? List.of(0L) : warehouses);
        }

        void add(String predicate, String name, Object value) {
            if (value != null) {
                sql.append(" and ").append(predicate);
                params.put(name, value);
            }
        }
    }
}
