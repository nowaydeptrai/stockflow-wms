package com.nguyentandung.stockflow.wms.inventory.infrastructure;

import static com.nguyentandung.stockflow.wms.inventory.application.InventoryQueryModels.*;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class InventoryQueryRepository {
    private static final String AVAILABLE = "(b.quantity_on_hand - b.quantity_reserved)";
    private static final String BALANCE_SELECT = """
            select b.id, b.product_id, p.base_unit_id, b.warehouse_id, b.location_id, b.batch_id,
                   b.quantity_on_hand as physical_quantity, b.quantity_reserved as reserved_quantity,
                   b.quantity_on_hand - b.quantity_reserved as available_quantity
            from stock_balances b join products p on p.id = b.product_id
            """;
    private static final String COORDINATE_ORDER =
            "b.warehouse_id, b.location_id, b.product_id, b.batch_id nulls first, b.id";
    private static final String PAGE_WINDOW = " limit :limit offset :offset";
    private static final String BATCH_FROM = " from batches lot";
    private static final String BATCH_SELECT =
            "select lot.id, lot.product_id, lot.batch_number, lot.manufactured_on, lot.expires_on" + BATCH_FROM;
    private final JdbcClient jdbc;

    InventoryQueryRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public record ProductUnit(long id, long baseUnitId) {}

    public enum OrderBy {
        WAREHOUSE("warehouse_id"), PHYSICAL("physical_quantity"),
        RESERVED("reserved_quantity"), AVAILABLE("available_quantity"),
        BATCH_NUMBER("lot.batch_number"), EXPIRY("lot.expires_on");

        private final String column;

        OrderBy(String column) {
            this.column = column;
        }
    }

    public record Order(OrderBy field, boolean descending) {
        private String sql(String defaultOrder, String tieBreaker) {
            if (field == null) {
                return defaultOrder;
            }
            return field.column + (descending ? " desc" : " asc")
                    + (field == OrderBy.EXPIRY ? " nulls last" : "") + tieBreaker;
        }
    }

    public Optional<ProductUnit> product(long id) {
        return jdbc.sql("select id, base_unit_id from products where id = :id")
                .param("id", id).query(ProductUnit.class).optional();
    }

    public Optional<ProductUnit> product(String sku) {
        return jdbc.sql("select id, base_unit_id from products where sku = :sku")
                .param("sku", sku).query(ProductUnit.class).optional();
    }

    public Optional<Long> locationWarehouse(long locationId, List<Long> warehouseIds) {
        var criteria = new Criteria("l", warehouseIds);
        criteria.add("l.id = :id", "id", locationId);
        return jdbc.sql("select l.warehouse_id from locations l" + criteria.sql())
                .params(criteria.parameters).query(Long.class).optional();
    }

    public Optional<Long> visibleBatchProduct(long batchId, List<Long> warehouseIds) {
        var criteria = new Criteria("b", warehouseIds);
        criteria.add("b.batch_id = :id", "id", batchId);
        return jdbc.sql("select b.product_id from stock_balances b" + criteria.sql() + " limit 1")
                .params(criteria.parameters).query(Long.class).optional();
    }

    public Optional<BalanceView> balance(long id, List<Long> warehouseIds) {
        var criteria = new Criteria("b", warehouseIds);
        criteria.add("b.id = :id", "id", id);
        return jdbc.sql(BALANCE_SELECT + criteria.sql()).params(criteria.parameters)
                .query(BalanceView.class).optional();
    }

    public Optional<BatchView> batch(long id, List<Long> warehouseIds) {
        var criteria = batchCriteria(warehouseIds);
        criteria.add("lot.id = :id", "id", id);
        return jdbc.sql(BATCH_SELECT + criteria.sql()).params(criteria.parameters)
                .query(BatchView.class).optional();
    }

    public InventoryPage<BatchView> batches(List<Long> warehouseIds, Long productId, String number,
                                           Paging paging, Order order) {
        var criteria = batchCriteria(warehouseIds);
        criteria.add("lot.product_id = :productId", "productId", productId);
        criteria.add("lot.batch_number = :batchNumber", "batchNumber", number);
        long total = count("select count(*)" + BATCH_FROM, criteria);
        return page(BATCH_SELECT, criteria, order.sql("lot.batch_number, lot.id", ", lot.id"),
                paging, total, BatchView.class);
    }

    private static Criteria batchCriteria(List<Long> warehouseIds) {
        var scope = new Criteria("b", warehouseIds);
        return new Criteria("exists (select 1 from stock_balances b" + scope.sql()
                + " and b.batch_id = lot.id)", scope.parameters);
    }

    public InventoryPage<BalanceView> balances(List<Long> warehouseIds, Long productId, Coordinates coordinates,
            BigDecimal minPhysical, BigDecimal minAvailable, Paging paging, Order order) {
        var criteria = balanceCriteria(warehouseIds, productId, coordinates);
        criteria.add("b.quantity_on_hand >= :minPhysical", "minPhysical", minPhysical);
        criteria.add(AVAILABLE + " >= :minAvailable", "minAvailable", minAvailable);
        long total = count("select count(*) from stock_balances b", criteria);
        return page(BALANCE_SELECT, criteria, order.sql(COORDINATE_ORDER, ", b.id"),
                paging, total, BalanceView.class);
    }

    public InventoryPage<AvailabilityView> availability(List<Long> warehouseIds, ProductUnit product,
            Coordinates coordinates, Paging paging, Order order) {
        var criteria = balanceCriteria(warehouseIds, product.id(), coordinates);
        long total = count("select count(distinct b.warehouse_id) from stock_balances b", criteria);
        criteria.parameters.put("baseUnitId", product.baseUnitId());
        String select = """
                select b.product_id, cast(:baseUnitId as bigint) as base_unit_id, b.warehouse_id,
                       sum(b.quantity_on_hand) as physical_quantity,
                       sum(b.quantity_reserved) as reserved_quantity,
                       sum(b.quantity_on_hand) - sum(b.quantity_reserved) as available_quantity
                from stock_balances b
                """;
        return page(select, criteria, "b.product_id, b.warehouse_id", order.sql("b.warehouse_id", ", b.warehouse_id"),
                paging, total, AvailabilityView.class);
    }

    private static Criteria balanceCriteria(List<Long> warehouseIds, Long productId, Coordinates coordinates) {
        var criteria = new Criteria("b", warehouseIds);
        criteria.add("b.product_id = :productId", "productId", productId);
        criteria.add("b.warehouse_id = :warehouseId", "warehouseId", coordinates.warehouseId());
        criteria.add("b.location_id = :locationId", "locationId", coordinates.locationId());
        criteria.add("b.batch_id = :batchId", "batchId", coordinates.batchId());
        return criteria;
    }

    private long count(String select, Criteria criteria) {
        return jdbc.sql(select + criteria.sql()).params(criteria.parameters).query(Long.class).single();
    }

    private <T> InventoryPage<T> page(String select, Criteria criteria, String order,
                                      Paging paging, long total, Class<T> type) {
        return page(select, criteria, "", order, paging, total, type);
    }

    private <T> InventoryPage<T> page(String select, Criteria criteria, String group, String order,
                                      Paging paging, long total, Class<T> type) {
        long offset = (long) paging.page() * paging.size();
        if (offset >= total) {
            return new InventoryPage<>(List.of(), paging, total);
        }
        String grouping = group.isEmpty() ? "" : " group by " + group;
        var content = jdbc.sql(select + criteria.sql() + grouping + " order by " + order + PAGE_WINDOW)
                .params(criteria.parameters).param("offset", offset).param("limit", paging.size())
                .query(type).list();
        return new InventoryPage<>(content, paging, total);
    }

    private static final class Criteria {
        private final Map<String, Object> parameters = new HashMap<>();
        private final StringBuilder predicates;

        private Criteria(String alias, List<Long> warehouseIds) {
            predicates = new StringBuilder(" where ");
            if (warehouseIds.isEmpty()) {
                predicates.append("false");
            } else {
                predicates.append(alias).append(".warehouse_id in (:scope)");
                parameters.put("scope", warehouseIds);
            }
        }

        private Criteria(String predicate, Map<String, Object> parameters) {
            predicates = new StringBuilder(" where ").append(predicate);
            this.parameters.putAll(parameters);
        }

        private void add(String predicate, String name, Object value) {
            if (value != null) {
                predicates.append(" and ").append(predicate);
                parameters.put(name, value);
            }
        }

        private String sql() {
            return predicates.toString();
        }
    }
}
