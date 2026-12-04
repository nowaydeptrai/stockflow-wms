package com.nguyentandung.stockflow.wms;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest(properties = {"spring.application.name=stockflow-sales-tests", "stockflow.auth.login-per-minute=100"})
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class SalesOrderIntegrationTests {
    private static final String PATH = "/api/v1/sales-orders";
    private static final String FIXTURE_PASSWORD = "isolated-sales-fixture";

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired JsonMapper json;
    @Autowired PasswordEncoder passwords;
    @Autowired org.springframework.transaction.support.TransactionTemplate transactions;

    private String admin;
    private long warehouse;
    private long customer;
    private long unit;
    private long product;

    @BeforeEach
    void fixtures() throws Exception {
        admin = login(account("ADMIN"));
        warehouse = id("insert into warehouses(code,name) values (?, 'Warehouse') returning id", code());
        customer = id("insert into customers(code,name) values (?, 'Customer') returning id", code());
        unit = id("insert into units(code,name) values (?, 'Each') returning id", code());
        product = id("insert into products(sku,name,base_unit_id) values (?, 'Product', ?) returning id", code(), unit);
    }

    @Test
    void createsIndependentLinesAndPreservesHistoricalConversionAndStock() throws Exception {
        var before = inventory();
        long carton = id("insert into units(code,name) values (?, 'Carton') returning id", code());
        long conversion = id("""
                insert into unit_conversions(product_id,from_unit_id,to_unit_id,factor)
                values (?,?,?,12) returning id
                """, product, carton, unit);
        var created = call(post(PATH), admin, Map.of("warehouseId", warehouse, "customerId", customer,
                "lines", List.of(line(carton, 3, 100), line(unit, 2, 7))), 201);
        long order = created.path("order").path("id").asLong();
        long line = created.path("lines").get(0).path("id").asLong();
        assertThat(created.path("order").path("code").asText()).matches("SO-[0-9]{4}-[0-9]{6,}");
        assertThat(created.path("lines").size()).isEqualTo(2);
        assertThat(created.path("lines").get(0).path("baseQuantity").asInt()).isEqualTo(36);
        assertThat(created.path("lines").get(0).path("conversionId").asLong()).isEqualTo(conversion);
        assertThat(jdbc.queryForObject("select quantity from sales_order_items where id=?", BigDecimal.class, line))
                .isEqualByComparingTo("36");
        var update = call(patch(PATH + "/{id}", order), admin,
                Map.of("version", 0, "lines", List.of(Map.of("id", line, "quantity", 4))), 200);
        assertThat(update.path("order").path("version").asInt()).isEqualTo(1);
        assertThat(update.path("lines").get(0).path("id").asLong()).isEqualTo(line);
        assertThat(update.path("lines").get(0).path("baseQuantity").asInt()).isEqualTo(48);
        jdbc.update("update unit_conversions set factor=13,version=version+1 where id=?", conversion);
        assertThat(call(get(PATH + "/{id}", order), admin, null, 200).path("lines").get(0)
                .path("conversionFactor").decimalValue()).isEqualByComparingTo("12");
        call(patch(PATH + "/{id}", order), admin, Map.of("version", 1,
                "lines", List.of(Map.of("id", line, "quantity", 5))), 409);
        assertThat(inventory()).isEqualTo(before);
    }

    @Test
    void scopesDraftsAndRequiresBothWarehouseGrantsAndIndependentPriceWrite() throws Exception {
        long order = create().path("order").path("id").asLong();
        long other = id("insert into warehouses(code,name) values (?, 'Other') returning id", code());
        long user = account("VIEWER");
        jdbc.update("insert into user_warehouse_access(user_id,warehouse_id,assigned_by) values (?,?,?)",
                user, warehouse, user);
        grant(user, "SALES_ORDER_READ", "SALES_ORDER_CREATE", "SALES_ORDER_UPDATE", "UNIT_READ", "PRODUCT_READ",
                "PURCHASE_COST_READ", "PURCHASE_PRICE_WRITE");
        String token = login(user);
        var detail = call(get(PATH + "/{id}", order), token, null, 200);
        long line = detail.path("lines").get(0).path("id").asLong();
        assertThat(detail.path("lines").get(0).has("unitPrice")).isFalse();
        assertThat(detail.path("order").has("currency")).isFalse();
        call(patch(PATH + "/{id}", order), token, Map.of("version", 0, "warehouseId", other), 403);
        call(get(PATH).param("warehouseId", Long.toString(other)), token, null, 403);
        call(post(PATH), token, Map.of("warehouseId", warehouse, "customerId", customer,
                "lines", List.of(line(unit, 5, 120))), 403);
        for (var term : List.of(Map.of("unitPrice", 9), Map.of("orderUnitId", unit), Map.of("productId", product))) {
            var edit = new java.util.HashMap<String, Object>(term);
            edit.put("id", line);
            call(patch(PATH + "/{id}", order), token, Map.of("version", 0, "lines", List.of(edit)), 403);
        }
        var changed = call(patch(PATH + "/{id}", order), token, Map.of("version", 0,
                "lines", List.of(Map.of("id", line, "quantity", 7))), 200);
        assertThat(changed.path("lines").get(0).has("unitPrice")).isFalse();
        call(patch(PATH + "/{id}", order), admin, Map.of("version", 1, "warehouseId", other), 200);
        call(get(PATH + "/{id}", order), token, null, 404);
        assertThat(call(get(PATH), token, null, 200).path("totalElements").asInt()).isZero();
    }

    @Test
    void rejectsFractionalStaleAndInvalidDraftChangesWithoutAuditOrStockEffects() throws Exception {
        long order = create().path("order").path("id").asLong();
        var before = inventory();
        long audit = auditCount(order);
        call(patch(PATH + "/{id}", order), admin, Map.of("version", new BigDecimal("0.9"), "note", "invalid"), 400);
        call(patch(PATH + "/{id}", order), admin, Map.of("version", 0, "baseQuantity", 3), 400);
        call(patch(PATH + "/{id}", order), admin, Map.of("version", 0, "note", "bad", "clearNote", true), 422);
        call(post(PATH), admin, Map.of("warehouseId", warehouse, "customerId", customer,
                "lines", List.of(line(unit, 5, 0))), 400);
        assertThat(auditCount(order)).isEqualTo(audit);
        call(patch(PATH + "/{id}", order), admin, Map.of("version", 0, "note", "valid"), 200);
        call(patch(PATH + "/{id}", order), admin, Map.of("version", 0, "note", "stale"), 409);
        jdbc.update("update sales_orders set status='PENDING_APPROVAL' where id=?", order);
        call(patch(PATH + "/{id}", order), admin, Map.of("version", 1, "note", "frozen"), 409);
        assertThat(auditCount(order)).isEqualTo(audit + 1);
        assertThat(inventory()).isEqualTo(before);
    }

    @Test
    void submitApproveAndCancelFreezeTermsAndPreserveInventory() throws Exception {
        var draft = create();
        long order = draft.path("order").path("id").asLong();
        long item = draft.path("lines").get(0).path("id").asLong();
        long otherOrder = create().path("order").path("id").asLong();
        var before = inventory();
        long clerk = account("VIEWER");
        grant(clerk, "SALES_ORDER_READ");
        call(post(PATH + "/{id}/submit", order), login(clerk), Map.of("version", 0), 403);
        step(order, "approve", 0, 409);
        call(post(PATH + "/{id}/submit", order), admin, Map.of("version", new BigDecimal("0.9")), 400);
        step(order, "submit", 0, 200);
        step(order, "approve", 0, 409);
        call(patch("/api/v1/warehouses/{id}/status", warehouse), admin,
                Map.of("version", 0, "status", "INACTIVE"), 409);
        assertThatThrownBy(() -> jdbc.update("update sales_orders set note='changed' where id=?", order))
                .isInstanceOf(org.springframework.dao.DataAccessException.class);
        assertThatThrownBy(() -> jdbc.update("update sales_order_items set sales_order_id=? where id=?", otherOrder, item))
                .isInstanceOf(org.springframework.dao.DataAccessException.class);
        assertThatThrownBy(() -> jdbc.update("delete from sales_order_items where id=?", item))
                .isInstanceOf(org.springframework.dao.DataAccessException.class);
        var approved = step(order, "approve", 1, 200);
        assertThat(approved.path("order").path("version").asInt()).isEqualTo(2);
        assertThat(approved.path("lines")).isEqualTo(draft.path("lines"));
        jdbc.update("update products set status='INACTIVE' where id=?", product);
        jdbc.update("update customers set status='INACTIVE' where id=?", customer);
        assertThat(cancel(order, 2, admin, 200).path("order").path("status").asText()).isEqualTo("CANCELLED");
        assertThat(auditCount(order)).isEqualTo(4);
        assertThat(inventory()).isEqualTo(before);
    }

    @Test
    void driftBlocksSubmissionAndApprovalRechecksEligibility() throws Exception {
        long carton = id("insert into units(code,name) values (?, 'Carton') returning id", code());
        long conversion = id("""
                insert into unit_conversions(product_id,from_unit_id,to_unit_id,factor)
                values (?,?,?,12) returning id
                """, product, carton, unit);
        var draft = call(post(PATH), admin, Map.of("warehouseId", warehouse, "customerId", customer,
                "lines", List.of(line(carton, 2, 100))), 201);
        long order = draft.path("order").path("id").asLong();
        jdbc.update("update unit_conversions set factor=13,version=version+1 where id=?", conversion);
        step(order, "submit", 0, 409);
        long item = draft.path("lines").get(0).path("id").asLong();
        call(patch(PATH + "/{id}", order), admin,
                Map.of("version", 0, "lines", List.of(Map.of("id", item, "unitPrice", 100))), 200);
        step(order, "submit", 1, 200);
        jdbc.update("update customers set status='INACTIVE' where id=?", customer);
        step(order, "approve", 2, 422);
        jdbc.update("update customers set status='ACTIVE' where id=?", customer);
        jdbc.update("update products set status='INACTIVE' where id=?", product);
        step(order, "approve", 2, 422);
        jdbc.update("update products set status='ACTIVE' where id=?", product);
        jdbc.update("update unit_conversions set factor=14,version=version+1 where id=?", conversion);
        assertThat(step(order, "approve", 2, 200).path("lines").get(0).path("baseQuantity").asInt())
                .isEqualTo(26);
    }

    @Test
    void openIssueAndHistoricalMovementPreventCancellation() throws Exception {
        long order = create().path("order").path("id").asLong();
        step(order, "submit", 0, 200);
        step(order, "approve", 1, 200);
        long issue = id("insert into goods_issues(code,sales_order_id,customer_id,warehouse_id) values (?,?,?,?) returning id",
                code(), order, customer, warehouse);
        cancel(order, 2, admin, 409);
        jdbc.update("update goods_issues set status='CANCELLED' where id=?", issue);
        long location = location();
        jdbc.update("""
                insert into stock_movements(warehouse_id,location_id,product_id,posting_key,ref_type,ref_id,
                                            ref_line_id,movement_type,quantity,unit_cost,created_by)
                select ?,?,?,?,'GOODS_ISSUE',?,1,'ISSUE',-1,1,id from users order by id limit 1
                """, warehouse, location, product, code(), issue);
        cancel(order, 2, admin, 409);
        assertThat(auditCount(order)).isEqualTo(3);
    }

    @Test
    void cancellationReleasesOnlyOwnedSupportedWholeRowsAndRollsBackWithCaller() throws Exception {
        var draft = create();
        long order = draft.path("order").path("id").asLong();
        long item = draft.path("lines").get(0).path("id").asLong();
        step(order, "submit", 0, 200);
        step(order, "approve", 1, 200);
        long balance = id("""
                insert into stock_balances(warehouse_id,location_id,product_id,quantity_on_hand,quantity_reserved)
                values (?,?,?,10,3) returning id
                """, warehouse, location(), product);
        long reservation = id("""
                insert into stock_reservations(stock_balance_id,sales_order_item_id,product_id,quantity)
                values (?,?,?,3) returning id
                """, balance, item, product);
        cancel(order, 2, admin, 409);
        long clerk = account("VIEWER");
        jdbc.update("insert into user_warehouse_access(user_id,warehouse_id,assigned_by) values (?,?,?)",
                clerk, warehouse, clerk);
        grant(clerk, "SALES_ORDER_READ", "SALES_ORDER_CANCEL");
        String token = login(clerk);
        jdbc.update("""
                insert into stock_reservation_operations(operation_id,reservation_id,action,actor_id)
                values (?,?,'CREATE',?)
                """, UUID.randomUUID(), reservation, clerk);
        cancel(order, 2, token, 403);
        var before = inventory();
        transactions.executeWithoutResult(tx -> {
            try {
                cancel(order, 2, admin, 200);
            } catch (Exception error) {
                throw new IllegalStateException(error);
            }
            tx.setRollbackOnly();
        });
        assertThat(inventory()).isEqualTo(before);
        assertThat(auditCount(order)).isEqualTo(3);
        cancel(order, 2, admin, 200);
        assertThat(jdbc.queryForObject("select status from stock_reservations where id=?", String.class, reservation))
                .isEqualTo("RELEASED");
        assertThat(jdbc.queryForObject("select quantity_on_hand from stock_balances where id=?", BigDecimal.class, balance))
                .isEqualByComparingTo("10");
        assertThat(jdbc.queryForObject("select quantity_reserved from stock_balances where id=?", BigDecimal.class, balance))
                .isZero();
        assertThat(jdbc.queryForObject("select count(*) from stock_reservation_operations where reservation_id=?",
                Long.class, reservation)).isEqualTo(2);
        assertThat(inventory().get(1)).isEqualTo(before.get(1));
        assertThat(inventory().subList(3, 6)).isEqualTo(before.subList(3, 6));
    }

    private long location() {
        return id("insert into locations(code,name,warehouse_id) values (?, 'Location', ?) returning id", code(), warehouse);
    }

    @Test
    void wholeAllocationAndReplayRespectDemandAndKeepPhysicalValue() throws Exception {
        long balance = valuedBalance();
        long order = confirmedOrder(60);
        long line = firstLine(order);
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        var before = inventory();
        var twenty = allocate(order, line, balance, 20, first, 200);
        assertBalance(balance, "20");
        var forty = allocate(order, line, balance, 40, second, 200);
        assertBalance(balance, "60");
        allocate(order, line, balance, 1, UUID.randomUUID(), 422);
        assertThat(allocate(order, line, balance, 20, first, 200)).isEqualTo(twenty);
        assertThat(allocate(order, line, balance, 40, second, 200)).isEqualTo(forty);
        allocate(order, line, balance, 21, first, 409);
        long reservation = twenty.path("reservation").path("id").asLong();
        var page = call(get(PATH + "/{id}/reservations", order).param("salesOrderLineId", Long.toString(line))
                .param("size", "1"), admin, null, 200);
        assertThat(page.path("totalElements").asInt()).isEqualTo(2);
        assertThat(page.path("content").get(0).path("id").asLong()).isEqualTo(reservation);
        assertThat(page.path("content").get(0).has("unitPrice")).isFalse();
        UUID release = UUID.randomUUID();
        releaseAllocation(order, reservation, first, admin, 409);
        var released = releaseAllocation(order, reservation, release, admin, 200);
        assertBalance(balance, "40");
        assertThat(releaseAllocation(order, reservation, release, admin, 200)).isEqualTo(released);
        assertThat(allocate(order, line, balance, 20, first, 200)).isEqualTo(twenty);
        allocate(order, line, balance, 20, UUID.randomUUID(), 200);
        assertBalance(balance, "60");
        assertThat(jdbc.queryForObject("""
                select count(*) from stock_reservation_operations op join stock_reservations r on r.id=op.reservation_id
                where r.sales_order_item_id=?
                """, Long.class, line)).isEqualTo(4);
        assertThat(inventory().get(1)).isEqualTo(before.get(1));
        assertThat(inventory().subList(3, 6)).isEqualTo(before.subList(3, 6));
    }

    @Test
    void allocationAuthorizationAndOpenIssueProtectionAreOrderScoped() throws Exception {
        long balance = valuedBalance();
        long order = confirmedOrder(60);
        long other = confirmedOrder(60);
        long line = firstLine(order);
        long otherLine = firstLine(other);
        UUID key = UUID.randomUUID();
        allocate(order, otherLine, balance, 20, key, 404);
        var created = allocate(order, line, balance, 20, key, 200);
        long reservation = created.path("reservation").path("id").asLong();
        allocate(other, otherLine, balance, 20, key, 409);
        releaseAllocation(other, reservation, UUID.randomUUID(), admin, 404);
        call(get(PATH + "/{id}/reservations", order).param("salesOrderLineId", Long.toString(otherLine)),
                admin, null, 404);
        long staff = account("WAREHOUSE_STAFF");
        jdbc.update("insert into user_warehouse_access(user_id,warehouse_id,assigned_by) values (?,?,?)",
                staff, warehouse, staff);
        call(get(PATH + "/{id}/reservations", order), login(staff), null, 403);
        long keeper = account("STOREKEEPER");
        call(get(PATH + "/{id}/reservations", order), login(keeper), null, 404);
        call(post(PATH + "/{id}/reservations", order), admin,
                Map.of("salesOrderLineId", line, "balanceId", balance, "baseQuantity", 1), 400);
        allocate(order, line, balance, 0, UUID.randomUUID(), 400);
        long issue = id("insert into goods_issues(code,sales_order_id,customer_id,warehouse_id) values (?,?,?,?) returning id",
                code(), order, customer, warehouse);
        UUID release = UUID.randomUUID();
        releaseAllocation(order, reservation, release, admin, 409);
        assertBalance(balance, "20");
        jdbc.update("update goods_issues set status='CANCELLED' where id=?", issue);
        releaseAllocation(order, reservation, release, admin, 200);
        assertBalance(balance, "0");
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(ints = {70, 50, 40})
    void allocationRaceSerializesInventoryAndLineCapacity(int winning) throws Exception {
        boolean sameLine = winning == 40;
        long balance = valuedBalance();
        long first = confirmedOrder(sameLine ? 60 : 100);
        long second = sameLine ? first : confirmedOrder(100);
        long firstLine = firstLine(first);
        long secondLine = firstLine(second);
        int losing = sameLine ? 40 : 120 - winning;
        whileProductWaits(() -> allocate(first, firstLine, balance, winning, UUID.randomUUID(), 200),
                () -> allocate(second, secondLine, balance, losing, UUID.randomUUID(), 422));
        assertBalance(balance, Integer.toString(winning));
        assertThat(jdbc.queryForObject("""
                select count(*) from stock_reservation_operations op join stock_reservations r on r.id=op.reservation_id
                where r.stock_balance_id=?
                """, Long.class, balance)).isEqualTo(1);
    }

    @Test
    void allocationReplayAndCancellationUseOneEconomicEffectAndRollbackLeavesUuidReusable() throws Exception {
        long balance = valuedBalance();
        long order = confirmedOrder(60);
        long line = firstLine(order);
        UUID key = UUID.randomUUID();
        var before = inventory();
        transactions.executeWithoutResult(tx -> {
            try {
                allocate(order, line, balance, 20, key, 200);
            } catch (Exception error) {
                throw new IllegalStateException(error);
            }
            tx.setRollbackOnly();
        });
        assertThat(inventory()).isEqualTo(before);
        whileProductWaits(() -> allocate(order, line, balance, 20, key, 200),
                () -> allocate(order, line, balance, 20, key, 200));
        assertBalance(balance, "20");
        UUID second = UUID.randomUUID();
        allocate(order, line, balance, 40, second, 200);
        cancel(order, 2, admin, 200);
        assertBalance(balance, "0");
        allocate(order, line, balance, 20, key, 200);
        allocate(order, line, balance, 20, UUID.randomUUID(), 409);
        assertThat(jdbc.queryForObject("""
                select count(*) from stock_reservation_operations op join stock_reservations r on r.id=op.reservation_id
                where r.stock_balance_id=?
                """, Long.class, balance)).isEqualTo(4);
    }

    @Test
    void cancellationWaitsForStandaloneReleaseAndRechecksItsPlan() throws Exception {
        long balance = valuedBalance();
        long order = confirmedOrder(60);
        var created = allocate(order, firstLine(order), balance, 20, UUID.randomUUID(), 200);
        long reservation = created.path("reservation").path("id").asLong();
        UUID key = UUID.randomUUID();
        whileProductWaits(() -> releaseAllocation(order, reservation, key, admin, 200),
                () -> cancel(order, 2, admin, 409));
        cancel(order, 2, admin, 200);
        releaseAllocation(order, reservation, key, admin, 200);
        assertBalance(balance, "0");
    }

    @Test
    void allocationWaitingBehindCancellationCannotCreate() throws Exception {
        long balance = valuedBalance();
        long order = confirmedOrder(60);
        long line = firstLine(order);
        allocate(order, line, balance, 20, UUID.randomUUID(), 200);
        whileProductWaits(() -> cancel(order, 2, admin, 200),
                () -> allocate(order, line, balance, 20, UUID.randomUUID(), 409));
        assertBalance(balance, "0");
    }

    @Test
    void distinctLinesShareInventoryAndAuditFailureRollsBackAllocation() throws Exception {
        long balance = valuedBalance();
        var draft = call(post(PATH), admin, Map.of("warehouseId", warehouse, "customerId", customer,
                "lines", List.of(line(unit, 20, 120), line(unit, 40, 125))), 201);
        long order = draft.path("order").path("id").asLong();
        long first = draft.path("lines").get(0).path("id").asLong();
        long second = draft.path("lines").get(1).path("id").asLong();
        step(order, "submit", 0, 200);
        step(order, "approve", 1, 200);
        allocate(order, first, balance, 20, UUID.randomUUID(), 200);
        allocate(order, first, balance, 1, UUID.randomUUID(), 422);
        UUID key = UUID.randomUUID();
        var before = inventory();
        assertThatThrownBy(() -> transactions.executeWithoutResult(tx -> {
            jdbc.execute("""
                    create function reject_sales_allocation_audit() returns trigger language plpgsql as $$
                    begin
                        if new.action='RESERVATION_CREATE' then
                            raise exception 'isolated reservation audit failure';
                        end if;
                        return new;
                    end; $$
                    """);
            jdbc.execute("""
                    create trigger reject_sales_allocation_audit before insert on audit_logs
                    for each row execute function reject_sales_allocation_audit()
                    """);
            try {
                allocate(order, second, balance, 40, key, 200);
            } catch (Exception error) {
                throw new IllegalStateException(error);
            }
        })).hasStackTraceContaining("isolated reservation audit failure");
        assertThat(inventory()).isEqualTo(before);
        allocate(order, second, balance, 40, key, 200);
        assertBalance(balance, "60");
    }

    private void whileProductWaits(java.util.concurrent.Callable<JsonNode> winner,
                                   java.util.concurrent.Callable<JsonNode> contender) throws Exception {
        whileLockWaits(winner, contender, "%from products%for update%");
    }

    @Test
    void disjointAllocationUuidRaceRollsBackTheLosingBalance() throws Exception {
        long firstBalance = valuedBalance();
        long firstOrder = confirmedOrder(60);
        long firstLine = firstLine(firstOrder);
        warehouse = id("insert into warehouses(code,name) values (?, 'Other') returning id", code());
        product = id("insert into products(sku,name,base_unit_id) values (?, 'Other', ?) returning id", code(), unit);
        long secondBalance = valuedBalance();
        long secondOrder = confirmedOrder(60);
        long secondLine = firstLine(secondOrder);
        UUID key = UUID.randomUUID();
        whileLockWaits(() -> allocate(firstOrder, firstLine, firstBalance, 20, key, 200),
                () -> allocate(secondOrder, secondLine, secondBalance, 20, key, 409),
                "%insert into stock_reservation_operations%");
        assertThat(jdbc.queryForObject("select quantity_reserved from stock_balances where id=?",
                BigDecimal.class, firstBalance)).isEqualByComparingTo("20");
        assertBalance(secondBalance, "0");
        assertThat(jdbc.queryForObject("select count(*) from stock_reservations where stock_balance_id=?",
                Long.class, secondBalance)).isZero();
    }

    private void whileLockWaits(java.util.concurrent.Callable<JsonNode> winner,
                                java.util.concurrent.Callable<JsonNode> contender, String waitingSql) throws Exception {
        try (var executor = java.util.concurrent.Executors.newSingleThreadExecutor()) {
            var request = transactions.execute(tx -> {
                try {
                    winner.call();
                } catch (Exception error) {
                    throw new IllegalStateException(error);
                }
                var future = executor.submit(contender);
                long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(8);
                while (System.nanoTime() < deadline) {
                    jdbc.execute("select pg_stat_clear_snapshot()");
                    if (Boolean.TRUE.equals(jdbc.queryForObject("""
                            select exists(select 1 from pg_stat_activity where pid <> pg_backend_pid()
                            and pg_backend_pid()=any(pg_blocking_pids(pid)) and query ilike ?)
                            """, Boolean.class, waitingSql))) {
                        return future;
                    }
                    java.util.concurrent.locks.LockSupport.parkNanos(10_000_000);
                }
                throw new IllegalStateException("No observed PostgreSQL wait for " + waitingSql);
            });
            request.get(15, java.util.concurrent.TimeUnit.SECONDS);
        }
    }

    private long valuedBalance() {
        jdbc.update("insert into inventory_valuation_currency(currency) values ('VND') on conflict do nothing");
        jdbc.update("""
                insert into inventory_valuations(warehouse_id,product_id,physical_quantity,inventory_value,currency)
                values (?,?,100,5000000,'VND')
                """, warehouse, product);
        return id("""
                insert into stock_balances(warehouse_id,location_id,product_id,quantity_on_hand,average_unit_cost)
                values (?,?,?,100,50000) returning id
                """, warehouse, location(), product);
    }

    private void assertBalance(long balance, String reserved) {
        assertThat(jdbc.queryForObject("select quantity_on_hand from stock_balances where id=?", BigDecimal.class, balance))
                .isEqualByComparingTo("100");
        assertThat(jdbc.queryForObject("select quantity_reserved from stock_balances where id=?", BigDecimal.class, balance))
                .isEqualByComparingTo(reserved);
        assertThat(jdbc.queryForObject("""
                select inventory_value from inventory_valuations where warehouse_id=? and product_id=?
                """, BigDecimal.class, warehouse, product)).isEqualByComparingTo("5000000");
    }

    private long confirmedOrder(int quantity) throws Exception {
        var order = call(post(PATH), admin, Map.of("warehouseId", warehouse, "customerId", customer,
                "lines", List.of(line(unit, quantity, 120))), 201).path("order").path("id").asLong();
        step(order, "submit", 0, 200);
        step(order, "approve", 1, 200);
        return order;
    }

    private long firstLine(long order) throws Exception {
        return call(get(PATH + "/{id}", order), admin, null, 200).path("lines").get(0).path("id").asLong();
    }

    private JsonNode allocate(long order, long line, long balance, int quantity, UUID key, int expected) throws Exception {
        return call(post(PATH + "/{id}/reservations", order).header("Idempotency-Key", key.toString()), admin,
                Map.of("salesOrderLineId", line, "balanceId", balance, "baseQuantity", quantity), expected);
    }

    private JsonNode releaseAllocation(long order, long reservation, UUID key, String token, int expected) throws Exception {
        return call(post(PATH + "/{id}/reservations/{reservationId}/release", order, reservation)
                .header("Idempotency-Key", key.toString()), token, null, expected);
    }

    @Test
    void competingSubmissionsObserveProductLockAndCommitOneAudit() throws Exception {
        long order = create().path("order").path("id").asLong();
        try (var executor = java.util.concurrent.Executors.newSingleThreadExecutor()) {
            var waiting = transactions.execute(tx -> {
                try {
                    step(order, "submit", 0, 200);
                } catch (Exception error) {
                    throw new IllegalStateException(error);
                }
                var contender = executor.submit(() -> step(order, "submit", 0, 409));
                long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(8);
                while (System.nanoTime() < deadline) {
                    jdbc.execute("select pg_stat_clear_snapshot()");
                    if (Boolean.TRUE.equals(jdbc.queryForObject("""
                            select exists(select 1 from pg_stat_activity where pid <> pg_backend_pid()
                            and pg_backend_pid()=any(pg_blocking_pids(pid)) and query ilike '%from products%for update%')
                            """, Boolean.class))) {
                        return contender;
                    }
                    java.util.concurrent.locks.LockSupport.parkNanos(10_000_000);
                }
                throw new IllegalStateException("No observed PostgreSQL wait for the competing submission");
            });
            waiting.get(15, java.util.concurrent.TimeUnit.SECONDS);
        }
        assertThat(auditCount(order)).isEqualTo(2);
    }

    @Test
    void warehouseDeactivationWaitsForSubmissionAndRejectsTheOpenOrder() throws Exception {
        long order = create().path("order").path("id").asLong();
        try (var executor = java.util.concurrent.Executors.newSingleThreadExecutor()) {
            var waiting = transactions.execute(tx -> {
                try {
                    step(order, "submit", 0, 200);
                } catch (Exception error) {
                    throw new IllegalStateException(error);
                }
                var contender = executor.submit(() -> call(patch("/api/v1/warehouses/{id}/status", warehouse),
                        admin, Map.of("version", 0, "status", "INACTIVE"), 409));
                long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(8);
                while (System.nanoTime() < deadline) {
                    jdbc.execute("select pg_stat_clear_snapshot()");
                    if (Boolean.TRUE.equals(jdbc.queryForObject("""
                            select exists(select 1 from pg_stat_activity where pid <> pg_backend_pid()
                            and pg_backend_pid()=any(pg_blocking_pids(pid)) and query ilike '%from warehouses%for update%')
                            """, Boolean.class))) {
                        return contender;
                    }
                    java.util.concurrent.locks.LockSupport.parkNanos(10_000_000);
                }
                throw new IllegalStateException("No observed PostgreSQL wait for warehouse deactivation");
            });
            waiting.get(15, java.util.concurrent.TimeUnit.SECONDS);
        }
        assertThat(jdbc.queryForObject("select status from warehouses where id=?", String.class, warehouse))
                .isEqualTo("ACTIVE");
        assertThat(auditCount(order)).isEqualTo(2);
    }

    @Test
    void failedLifecycleAuditRollsBackStatusAndVersion() throws Exception {
        long order = create().path("order").path("id").asLong();
        var before = inventory();
        assertThatThrownBy(() -> transactions.executeWithoutResult(tx -> {
            jdbc.execute("""
                    create function reject_sales_submission_audit() returns trigger language plpgsql as $$
                    begin
                        if new.action='SALES_ORDER_SUBMITTED' then
                            raise exception 'isolated sales audit failure';
                        end if;
                        return new;
                    end; $$
                    """);
            jdbc.execute("""
                    create trigger reject_sales_submission_audit before insert on audit_logs
                    for each row execute function reject_sales_submission_audit()
                    """);
            try {
                step(order, "submit", 0, 200);
            } catch (Exception error) {
                throw new IllegalStateException(error);
            }
        })).hasStackTraceContaining("isolated sales audit failure");
        var current = call(get(PATH + "/{id}", order), admin, null, 200).path("order");
        assertThat(current.path("status").asText()).isEqualTo("DRAFT");
        assertThat(current.path("version").asInt()).isZero();
        assertThat(auditCount(order)).isEqualTo(1);
        assertThat(inventory()).isEqualTo(before);
    }

    private JsonNode step(long id, String action, long version, int expected) throws Exception {
        return call(post(PATH + "/{id}/" + action, id), admin, Map.of("version", version), expected);
    }

    private JsonNode cancel(long id, long version, String token, int expected) throws Exception {
        return call(post(PATH + "/{id}/cancel", id), token, Map.of("version", version, "reason", "Cancelled"), expected);
    }

    private long auditCount(long order) {
        return jdbc.queryForObject("select count(*) from audit_logs where entity_type='SALES_ORDER' and entity_id=?",
                Long.class, Long.toString(order));
    }

    private JsonNode create() throws Exception {
        return call(post(PATH), admin, Map.of("warehouseId", warehouse, "customerId", customer,
                "lines", List.of(line(unit, 5, 120))), 201);
    }

    private Map<String, Object> line(long orderUnit, int quantity, int price) {
        return Map.of("productId", product, "orderUnitId", orderUnit, "quantity", quantity, "unitPrice", price);
    }

    private JsonNode call(MockHttpServletRequestBuilder request, String token, Object body, int expected) throws Exception {
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));
        }
        var response = mvc.perform(request).andExpect(status().is(expected)).andReturn().getResponse();
        return json.readTree(response.getContentAsString()).path("data");
    }

    private String login(long user) throws Exception {
        String name = jdbc.queryForObject("select username from users where id=?", String.class, user);
        return call(post("/api/v1/auth/login"), null, Map.of("username", name, "password", FIXTURE_PASSWORD), 200)
                .path("accessToken").asText();
    }

    private long account(String role) {
        long user = id("insert into users(username,password_hash) values (?,?) returning id",
                code().toLowerCase(java.util.Locale.ROOT), passwords.encode(FIXTURE_PASSWORD));
        jdbc.update("insert into user_roles(user_id,role_id) select ?,id from roles where code=?", user, role);
        return user;
    }

    private void grant(long user, String... permissions) {
        long role = id("insert into roles(code,name) values (?, 'Sales test role') returning id", code());
        for (String permission : permissions) {
            jdbc.update("insert into role_permissions(role_id,permission_id) select ?,id from permissions where code=?",
                    role, permission);
        }
        jdbc.update("insert into user_roles(user_id,role_id) values (?,?)", user, role);
    }

    private List<String> inventory() {
        return java.util.stream.Stream.of("stock_balances", "stock_movements", "stock_reservations",
                "inventory_valuations", "stock_posting_evidence", "inventory_valuation_currency",
                "stock_reservation_operations", "batches")
                .map(table -> jdbc.queryForObject("select md5(coalesce(string_agg(row_text, '' order by row_text),'')) "
                        + "from (select to_jsonb(t)::text row_text from " + table + " t) s", String.class))
                .toList();
    }

    private long id(String sql, Object... args) {
        return jdbc.queryForObject(sql, Long.class, args);
    }

    private String code() {
        return "SO-" + UUID.randomUUID().toString().substring(0, 10);
    }
}
