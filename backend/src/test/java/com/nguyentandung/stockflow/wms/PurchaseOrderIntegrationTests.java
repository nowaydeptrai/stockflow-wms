package com.nguyentandung.stockflow.wms;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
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
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest(properties = {"spring.application.name=stockflow-purchasing-tests", "stockflow.auth.login-per-minute=100"})
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class PurchaseOrderIntegrationTests {
    private static final String PATH = "/api/v1/purchase-orders";
    private static final String RECEIPTS = "/api/v1/goods-receipts";
    private static final String BATCHES = "/api/v1/inventory/batches";
    private static final String FIXTURE_PASSWORD = "isolated-purchasing-fixture";

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired JsonMapper json;
    @Autowired PasswordEncoder passwords;
    @Autowired TransactionTemplate transactions;
    @Autowired com.nguyentandung.stockflow.wms.inventory.application.StockPostingService stockPosting;

    private long adminId;
    private String admin;
    private long warehouse;
    private long supplier;
    private long unit;
    private long product;

    @BeforeEach
    void fixtures() throws Exception {
        adminId = account("ADMIN");
        admin = login(adminId);
        warehouse = id("insert into warehouses(code,name) values (?, 'Warehouse') returning id", code());
        supplier = id("insert into suppliers(code,name) values (?, 'Supplier') returning id", code());
        unit = id("insert into units(code,name) values (?, 'Each') returning id", code());
        product = id("insert into products(sku,name,base_unit_id) values (?, 'Product', ?) returning id", code(), unit);
    }

    @Test
    void createsNumberedDraftWithStableIndependentLinesAndNoInventoryEffects() throws Exception {
        var before = inventory();
        var draft = call(post(PATH), admin, Map.of("warehouseId", warehouse, "supplierId", supplier,
                "lines", List.of(line(unit, 5, 120), line(unit, 2, 150))), 201);
        var order = draft.path("order");
        long orderId = order.path("id").asLong();
        assertThat(order.path("code").asText()).matches("DH-[0-9]{4}-[0-9]{6,}");
        assertThat(order.path("version").asLong()).isZero();
        assertThat(order.path("currency").asText()).isEqualTo("VND");
        assertThat(draft.path("lines").size()).isEqualTo(2);
        long lineId = draft.path("lines").get(0).path("id").asLong();
        var updated = call(patch(PATH + "/{id}", orderId), admin,
                Map.of("version", 0, "lines", List.of(Map.of("id", lineId, "quantity", 8))), 200);
        assertThat(updated.path("order").path("version").asLong()).isEqualTo(1);
        assertThat(updated.path("lines").get(0).path("id").asLong()).isEqualTo(lineId);
        assertThat(updated.path("lines").get(0).path("baseQuantity").decimalValue()).isEqualByComparingTo("8");
        assertThat(updated.path("lines").get(0).path("unitPrice").decimalValue()).isEqualByComparingTo("120");
        call(patch(PATH + "/{id}", orderId), admin, Map.of("version", 0, "note", "stale"), 409);
        assertThat(inventory()).isEqualTo(before);
        assertThat(jdbc.queryForObject("""
                select count(*) from audit_logs where entity_type='PURCHASE_ORDER' and entity_id=?
                and coalesce(after_values::text,'') not like '%unitPrice%'
                """, Long.class, Long.toString(orderId))).isEqualTo(2);
    }

    @Test
    void scopesRowsAndProtectsCommercialTermsEvenWithDocumentUpdateAuthority() throws Exception {
        var draft = create();
        long orderId = draft.path("order").path("id").asLong();
        long lineId = draft.path("lines").get(0).path("id").asLong();
        long user = account("STOREKEEPER");
        grant(user, "PURCHASE_ORDER_UPDATE", "PURCHASE_ORDER_CREATE");
        String token = login(user);
        call(get(PATH + "/{id}", orderId), token, null, 404);
        assertThat(call(get(PATH), token, null, 200).path("totalElements").asInt()).isZero();
        jdbc.update("insert into user_warehouse_access(user_id,warehouse_id,assigned_by) values (?,?,?)", user, warehouse, adminId);
        var visible = call(get(PATH + "/{id}", orderId), token, null, 200);
        assertThat(visible.path("order").has("currency")).isFalse();
        assertThat(visible.path("lines").get(0).has("unitPrice")).isFalse();
        call(get(PATH).param("sort", "unitPrice,asc"), token, null, 400);
        call(get(PATH).param("unitPrice", "120"), token, null, 400);
        call(patch(PATH + "/{id}", orderId), token,
                Map.of("version", 0, "lines", List.of(Map.of("id", lineId, "orderUnitId", unit))), 403);
        call(patch(PATH + "/{id}", orderId), token,
                Map.of("version", 0, "lines", List.of(Map.of("id", lineId, "unitPrice", 50))), 403);
        call(post(PATH), token, Map.of("warehouseId", warehouse, "supplierId", supplier,
                "lines", List.of(line(unit, 5, 120))), 403);
        call(patch(PATH + "/{id}", orderId), token,
                Map.of("version", 0, "lines", List.of(Map.of("id", lineId, "quantity", 7))), 200);
        long other = id("insert into warehouses(code,name) values (?, 'Other') returning id", code());
        call(patch(PATH + "/{id}", orderId), token, Map.of("version", 1, "warehouseId", other), 403);
        jdbc.update("delete from user_warehouse_access where user_id=?", user);
        call(get(PATH + "/{id}", orderId), token, null, 404);
    }

    @Test
    void retainsHistoricalSnapshotAndRequiresAuthorityToRefreshDrift() throws Exception {
        long carton = id("insert into units(code,name) values (?, 'Carton') returning id", code());
        long conversion = id("""
                insert into unit_conversions(product_id,from_unit_id,to_unit_id,factor)
                values (?,?,?,12) returning id
                """, product, carton, unit);
        var draft = call(post(PATH), admin, Map.of("warehouseId", warehouse, "supplierId", supplier,
                "lines", List.of(line(carton, 2, 120))), 201);
        long orderId = draft.path("order").path("id").asLong();
        long lineId = draft.path("lines").get(0).path("id").asLong();
        jdbc.update("update unit_conversions set factor=10,version=version+1 where id=?", conversion);

        var snapshot = call(get(PATH + "/{id}", orderId), admin, null, 200).path("lines").get(0);
        assertThat(snapshot.path("conversionFactor").decimalValue()).isEqualByComparingTo("12");
        assertThat(snapshot.path("baseQuantity").decimalValue()).isEqualByComparingTo("24");
        call(patch(PATH + "/{id}", orderId), admin,
                Map.of("version", 0, "lines", List.of(Map.of("id", lineId, "quantity", 3))), 409);
        var reviewed = call(patch(PATH + "/{id}", orderId), admin,
                Map.of("version", 0, "lines", List.of(Map.of("id", lineId, "unitPrice", 120))), 200);
        assertThat(reviewed.path("lines").get(0).path("baseQuantity").decimalValue()).isEqualByComparingTo("20");
        assertThat(reviewed.path("lines").get(0).path("conversionVersion").asLong()).isEqualTo(1);
    }

    @Test
    void rejectsUnscopedLegacyOrdersForeignLinesAndNonDraftEdits() throws Exception {
        long legacy = id("insert into purchase_orders(code,supplier_id) values (?,?) returning id", code(), supplier);
        call(get(PATH + "/{id}", legacy), admin, null, 404);
        var first = create();
        var second = create();
        long firstId = first.path("order").path("id").asLong();
        long foreignLine = second.path("lines").get(0).path("id").asLong();
        call(patch(PATH + "/{id}", firstId), admin, Map.of("version", 0, "removeLineIds", List.of(foreignLine)), 404);
        jdbc.update("update purchase_orders set status='PENDING_APPROVAL' where id=?", firstId);
        call(patch(PATH + "/{id}", firstId), admin, Map.of("version", 0, "note", "blocked"), 409);
        call(post(PATH), admin, Map.of("warehouseId", warehouse, "supplierId", supplier,
                "lines", List.of(line(unit, 5, 0))), 400);
        call(post(PATH), admin, Map.of("warehouseId", warehouse, "supplierId", supplier, "currency", "USD"), 400);
    }

    @Test
    void validatesMasterDataAndAddsOrRemovesDraftLinesAtomically() throws Exception {
        var draft = create();
        long orderId = draft.path("order").path("id").asLong();
        long original = draft.path("lines").get(0).path("id").asLong();
        call(patch(PATH + "/{id}", orderId), admin, Map.of("version", 0, "removeLineIds", List.of(original),
                "lines", List.of(line(Long.MAX_VALUE, 2, 100))), 404);
        assertThat(call(get(PATH + "/{id}", orderId), admin, null, 200).path("lines").get(0)
                .path("id").asLong()).isEqualTo(original);
        var edited = call(patch(PATH + "/{id}", orderId), admin, Map.of("version", 0,
                "removeLineIds", List.of(original), "lines", List.of(line(unit, 2, 100))), 200);
        assertThat(edited.path("lines").size()).isEqualTo(1);
        assertThat(edited.path("lines").get(0).path("id").asLong()).isNotEqualTo(original);
        assertThat(edited.path("order").path("version").asLong()).isEqualTo(1);

        jdbc.update("update suppliers set status='INACTIVE' where id=?", supplier);
        call(post(PATH), admin, Map.of("warehouseId", warehouse, "supplierId", supplier), 422);
    }

    @Test
    void concurrentDraftCreationsReceiveDistinctCodes() throws Exception {
        var start = new CountDownLatch(1);
        try (var threads = Executors.newFixedThreadPool(2)) {
            var first = threads.submit(() -> {
                start.await();
                return create().path("order").path("code").asText();
            });
            var second = threads.submit(() -> {
                start.await();
                return create().path("order").path("code").asText();
            });
            start.countDown();
            assertThat(first.get(20, TimeUnit.SECONDS)).isNotEqualTo(second.get(20, TimeUnit.SECONDS));
        }
    }

    @Test
    void submitsApprovesAndFreezesTermsWithSeparateAuditsAndNoInventoryEffects() throws Exception {
        var before = inventory();
        var draft = create();
        long order = orderId(draft);
        long lineId = draft.path("lines").get(0).path("id").asLong();
        transition(order, "approve", 0, 409);
        var submitted = transition(order, "submit", 0, 200);
        assertState(submitted, "PENDING_APPROVAL", 1);
        call(patch(PATH + "/{id}", order), admin, Map.of("version", 1, "note", "frozen"), 409);
        assertThatThrownBy(() -> jdbc.update("UPDATE purchase_orders SET currency='USD' WHERE id=?", order))
                .hasMessageContaining("immutable");
        assertThatThrownBy(() -> jdbc.update("UPDATE purchase_order_items SET quantity=9 WHERE id=?", lineId))
                .hasMessageContaining("Only draft");
        assertThatThrownBy(() -> jdbc.update("DELETE FROM purchase_order_items WHERE id=?", lineId))
                .hasMessageContaining("Only draft");
        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO purchase_order_items(purchase_order_id,product_id,quantity,unit_cost) VALUES (?,?,1,1)
                """, order, product)).hasMessageContaining("Only draft");
        transition(order, "approve", 0, 409);
        var approved = transition(order, "approve", 1, 200);
        assertState(approved, "CONFIRMED", 2);
        assertThat(approved.path("lines")).isEqualTo(submitted.path("lines"));
        assertThat(auditCount(order, "PURCHASE_ORDER_SUBMITTED")).isEqualTo(1);
        assertThat(auditCount(order, "PURCHASE_ORDER_APPROVED")).isEqualTo(1);
        assertThat(inventory()).isEqualTo(before);
    }

    @Test
    void requiresSnapshotReviewAtSubmissionButPreservesFrozenTermsDuringApproval() throws Exception {
        long carton = id("insert into units(code,name) values (?, 'Carton') returning id", code());
        long definition = id("""
                insert into unit_conversions(product_id,from_unit_id,to_unit_id,factor)
                values (?,?,?,12) returning id
                """, product, carton, unit);
        var draft = call(post(PATH), admin, Map.of("warehouseId", warehouse, "supplierId", supplier,
                "lines", List.of(line(carton, 2, 120))), 201);
        long order = orderId(draft);
        long lineId = draft.path("lines").get(0).path("id").asLong();
        jdbc.update("update unit_conversions set factor=10,version=version+1 where id=?", definition);
        transition(order, "submit", 0, 409);
        assertState(call(get(PATH + "/{id}", order), admin, null, 200), "DRAFT", 0);
        call(patch(PATH + "/{id}", order), admin,
                Map.of("version", 0, "lines", List.of(Map.of("id", lineId, "unitPrice", 120))), 200);
        var submitted = transition(order, "submit", 1, 200);
        jdbc.update("update unit_conversions set factor=8,version=version+1 where id=?", definition);
        var approved = transition(order, "approve", 2, 200);
        assertThat(approved.path("lines")).isEqualTo(submitted.path("lines"));
        assertThat(approved.path("lines").get(0).path("baseQuantity").decimalValue()).isEqualByComparingTo("20");
    }

    @Test
    void appliesLifecycleAuthorityWarehouseScopeAndFinancialProjectionSeparately() throws Exception {
        long order = orderId(create());
        long user = account("STOREKEEPER");
        grant(user, "PURCHASE_ORDER_UPDATE");
        String token = login(user);
        call(post(PATH + "/{id}/submit", order), token, Map.of("version", 0), 404);
        jdbc.update("insert into user_warehouse_access(user_id,warehouse_id,assigned_by) values (?,?,?)",
                user, warehouse, adminId);
        var submitted = call(post(PATH + "/{id}/submit", order), token, Map.of("version", 0), 200);
        assertThat(submitted.path("order").has("currency")).isFalse();
        assertThat(submitted.path("lines").get(0).has("unitPrice")).isFalse();
        call(post(PATH + "/{id}/approve", order), token, Map.of("version", 1), 403);
        call(post(PATH + "/{id}/cancel", order), token, Map.of("version", 1, "reason", "No authority"), 403);
        grant(user, "PURCHASE_ORDER_APPROVE");
        var approved = call(post(PATH + "/{id}/approve", order), token, Map.of("version", 1), 200);
        assertState(approved, "CONFIRMED", 2);
        assertThat(approved.path("lines").get(0).has("unitPrice")).isFalse();
    }

    @Test
    void rejectsInvalidSubmissionButCancelsEachEligibleStateWithReason() throws Exception {
        long empty = orderId(call(post(PATH), admin, Map.of("warehouseId", warehouse, "supplierId", supplier), 201));
        transition(empty, "submit", 0, 422);
        call(post(PATH + "/{id}/cancel", empty), admin, Map.of("version", 0, "reason", "   "), 400);
        assertState(cancel(empty, 0, 200), "CANCELLED", 1);
        long pending = orderId(create());
        transition(pending, "submit", 0, 200);
        long confirmed = orderId(create());
        transition(confirmed, "submit", 0, 200);
        transition(confirmed, "approve", 1, 200);
        long draft = orderId(create());
        jdbc.update("update suppliers set status='INACTIVE' where id=?", supplier);
        transition(draft, "submit", 0, 422);
        transition(pending, "approve", 1, 422);
        jdbc.update("update products set status='INACTIVE' where id=?", product);
        assertState(cancel(draft, 0, 200), "CANCELLED", 1);
        assertState(cancel(pending, 1, 200), "CANCELLED", 2);
        assertState(cancel(confirmed, 2, 200), "CANCELLED", 3);
        cancel(confirmed, 3, 409);
        assertThat(auditCount(confirmed, "PURCHASE_ORDER_CANCELLED")).isEqualTo(1);
        assertThat(jdbc.queryForObject("""
                select after_values ->> 'reason' from audit_logs where entity_type='PURCHASE_ORDER' and entity_id=?
                and action='PURCHASE_ORDER_CANCELLED'
                """, String.class, Long.toString(confirmed))).isEqualTo("Supplier unavailable");
    }

    @Test
    void blocksCancellationForOpenReceiptsOrPostedHistory() throws Exception {
        long order = orderId(create());
        long receipt = id("""
                insert into goods_receipts(code,warehouse_id,supplier_id,purchase_order_id) values (?,?,?,?) returning id
                """, code(), warehouse, supplier, order);
        cancel(order, 0, 409);
        for (String state : List.of("PENDING_APPROVAL", "CONFIRMED", "COMPLETED")) {
            jdbc.update("update goods_receipts set status=? where id=?", state, receipt);
            cancel(order, 0, 409);
        }
        assertState(call(get(PATH + "/{id}", order), admin, null, 200), "DRAFT", 0);
        assertThat(auditCount(order, "PURCHASE_ORDER_CANCELLED")).isZero();
    }

    @Test
    void movementEvidenceBlocksCancellationEvenWhenReceiptStatusIsCancelled() throws Exception {
        var draft = create();
        long order = orderId(draft);
        long receipt = id("""
                insert into goods_receipts(code,warehouse_id,supplier_id,purchase_order_id) values (?,?,?,?) returning id
                """, code(), warehouse, supplier, order);
        jdbc.update("update goods_receipts set status='CANCELLED' where id=?", receipt);
        long location = id("insert into locations(code,name,warehouse_id) values (?, 'Location',?) returning id",
                code(), warehouse);
        jdbc.update("""
                insert into stock_movements(movement_type,product_id,warehouse_id,location_id,quantity,unit_cost,
                    ref_type,ref_id,ref_line_id,posting_key,created_by)
                values ('RECEIPT',?,?,?,1,1,'GOODS_RECEIPT',?,1,?,?)
                """, product, warehouse, location, receipt, code(), adminId);
        cancel(order, 0, 409);
        assertThat(auditCount(order, "PURCHASE_ORDER_CANCELLED")).isZero();
    }

    @Test
    void movesWarehouseDependencyWithReassignmentAndRemovesItOnCancellation() throws Exception {
        long order = orderId(create());
        long other = id("insert into warehouses(code,name) values (?, 'Target') returning id", code());
        deactivate(warehouse, 409);
        call(patch(PATH + "/{id}", order), admin, Map.of("version", 0, "warehouseId", other), 200);
        deactivate(warehouse, 200);
        deactivate(other, 409);
        transition(order, "submit", 1, 200);
        deactivate(other, 409);
        transition(order, "approve", 2, 200);
        deactivate(other, 409);
        assertState(cancel(order, 3, 200), "CANCELLED", 4);
        deactivate(other, 200);
        assertThat(jdbc.queryForObject("select status from purchase_orders where id=?", String.class, order))
                .isEqualTo("CANCELLED");
    }

    @Test
    void callerOrAuditFailureRollsBackLifecycleAndAudit() throws Exception {
        long order = orderId(create());
        transactions.executeWithoutResult(tx -> {
            try {
                transition(order, "submit", 0, 200);
            } catch (Exception error) {
                throw new IllegalStateException(error);
            }
            tx.setRollbackOnly();
        });
        assertState(call(get(PATH + "/{id}", order), admin, null, 200), "DRAFT", 0);
        assertThat(auditCount(order, "PURCHASE_ORDER_SUBMITTED")).isZero();

        assertThatThrownBy(() -> transactions.executeWithoutResult(tx -> {
            jdbc.execute("""
                    create function reject_test_submission_audit() returns trigger language plpgsql as $$
                    begin
                      if new.action='PURCHASE_ORDER_SUBMITTED' then raise exception 'isolated audit rejection'; end if;
                      return new;
                    end; $$
                    """);
            jdbc.execute("""
                    create trigger reject_test_submission_audit before insert on audit_logs
                    for each row execute function reject_test_submission_audit()
                    """);
            try {
                transition(order, "submit", 0, 200);
            } catch (Exception error) {
                throw new IllegalStateException(error);
            }
        })).hasStackTraceContaining("isolated audit rejection");
        assertState(call(get(PATH + "/{id}", order), admin, null, 200), "DRAFT", 0);
        assertThat(auditCount(order, "PURCHASE_ORDER_SUBMITTED")).isZero();
    }

    @Test
    void competingLifecycleRequestsCommitOnlyOneStateAndOneSuccessAudit() throws Exception {
        long order = orderId(create());
        assertThat(race(() -> transitionStatus(order, "submit", 0), () -> transitionStatus(order, "submit", 0)))
                .containsExactlyInAnyOrder(200, 409);
        assertThat(auditCount(order, "PURCHASE_ORDER_SUBMITTED")).isEqualTo(1);
        assertThat(race(() -> transitionStatus(order, "approve", 1), () -> transitionStatus(order, "approve", 1)))
                .containsExactlyInAnyOrder(200, 409);
        assertThat(auditCount(order, "PURCHASE_ORDER_APPROVED")).isEqualTo(1);

        long second = orderId(create());
        transition(second, "submit", 0, 200);
        assertThat(race(() -> transitionStatus(second, "approve", 1),
                () -> responseStatus(post(PATH + "/{id}/cancel", second), Map.of("version", 1, "reason", "Race"))))
                .containsExactlyInAnyOrder(200, 409);
        assertThat(auditCount(second, "PURCHASE_ORDER_CANCELLED") + auditCount(second, "PURCHASE_ORDER_APPROVED"))
                .isEqualTo(1);
        assertThat(call(get(PATH + "/{id}", second), admin, null, 200).path("order").path("version").asLong())
                .isEqualTo(2);
    }

    @Test
    void editSubmissionAndWarehouseDependencyRacesPreserveCommittedState() throws Exception {
        long order = orderId(create());
        long other = id("insert into warehouses(code,name) values (?, 'Target') returning id", code());
        assertThat(race(() -> transitionStatus(order, "submit", 0),
                () -> responseStatus(patch(PATH + "/{id}", order), Map.of("version", 0, "note", "Competing edit"))))
                .containsExactlyInAnyOrder(200, 409);
        var state = call(get(PATH + "/{id}", order), admin, null, 200);
        assertThat(state.path("order").path("version").asLong()).isEqualTo(1);
        long submissionOrder = orderId(create());
        assertThat(race(() -> transitionStatus(submissionOrder, "submit", 0),
                () -> responseStatus(patch("/api/v1/warehouses/{id}/status", warehouse),
                        Map.of("version", 0, "status", "INACTIVE")))).containsExactly(200, 409);
        long raceOrder = orderId(create());
        var outcomes = race(() -> responseStatus(patch(PATH + "/{id}", raceOrder), Map.of("version", 0, "warehouseId", other)),
                () -> responseStatus(patch("/api/v1/warehouses/{id}/status", other), Map.of("version", 0, "status", "INACTIVE")));
        assertThat(outcomes).contains(200);
        assertThat(outcomes.stream().filter(code -> code == 200)).hasSize(1);
        if (outcomes.get(0) == 200) {
            assertThat(outcomes.get(1)).isEqualTo(409);
            assertThat(call(get(PATH + "/{id}", raceOrder), admin, null, 200).path("order").path("warehouseId").asLong())
                    .isEqualTo(other);
        } else {
            assertThat(outcomes.get(0)).isIn(403, 422);
            assertThat(call(get(PATH + "/{id}", raceOrder), admin, null, 200).path("order").path("warehouseId").asLong())
                    .isEqualTo(warehouse);
        }
    }

    @Test
    void submissionRechecksConversionAfterWaitingForExclusiveUnitWriter() throws Exception {
        long carton = id("insert into units(code,name) values (?, 'Carton') returning id", code());
        long definition = id("""
                insert into unit_conversions(product_id,from_unit_id,to_unit_id,factor)
                values (?,?,?,12) returning id
                """, product, carton, unit);
        long order = orderId(call(post(PATH), admin, Map.of("warehouseId", warehouse, "supplierId", supplier,
                "lines", List.of(line(carton, 2, 120))), 201));
        assertThat(afterWriter(() -> {
            jdbc.execute("select pg_advisory_xact_lock(941401, 2)");
            jdbc.update("update unit_conversions set factor=10,version=version+1 where id=?", definition);
        }, "%pg_advisory_xact_lock_shared(941401, 2)%", () -> transitionStatus(order, "submit", 0))).isEqualTo(409);
        assertState(call(get(PATH + "/{id}", order), admin, null, 200), "DRAFT", 0);
        assertThat(auditCount(order, "PURCHASE_ORDER_SUBMITTED")).isZero();
    }

    @Test
    void approvalRechecksProductAfterWaitingForLifecycleWriter() throws Exception {
        long order = orderId(create());
        transition(order, "submit", 0, 200);
        assertThat(afterWriter(() -> jdbc.update("update products set status='INACTIVE' where id=?", product),
                "%SELECT base_unit_id FROM products%FOR UPDATE%", () -> transitionStatus(order, "approve", 1)))
                .isEqualTo(422);
        assertState(call(get(PATH + "/{id}", order), admin, null, 200), "PENDING_APPROVAL", 1);
        assertThat(auditCount(order, "PURCHASE_ORDER_APPROVED")).isZero();
    }

    private int afterWriter(Runnable change, String waitingSql, Callable<Integer> operation) throws Exception {
        try (var worker = Executors.newSingleThreadExecutor()) {
            var pending = transactions.execute(tx -> {
                change.run();
                var request = worker.submit(operation);
                long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
                while (System.nanoTime() < deadline) {
                    jdbc.execute("select pg_stat_clear_snapshot()");
                    boolean waiting = Boolean.TRUE.equals(jdbc.queryForObject("""
                            select exists(select 1 from pg_stat_activity where pid <> pg_backend_pid()
                                and datname=current_database() and wait_event_type='Lock' and query like ?)
                            """, Boolean.class, waitingSql));
                    if (waiting) {
                        return request;
                    }
                    java.util.concurrent.locks.LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(10));
                }
                throw new IllegalStateException("Lifecycle request did not wait on the expected PostgreSQL lock");
            });
            return pending.get(15, TimeUnit.SECONDS);
        }
    }

    private long orderId(JsonNode detail) {
        return detail.path("order").path("id").asLong();
    }

    private void assertState(JsonNode detail, String state, long version) {
        assertThat(detail.path("order").path("status").asText()).isEqualTo(state);
        assertThat(detail.path("order").path("version").asLong()).isEqualTo(version);
    }

    @Test
    void preRegistersExactProductBatchWithoutStockAndRemainsHiddenFromGeneralReads() throws Exception {
        jdbc.update("update products set track_batch=true where id=?", product);
        long manager = account("WAREHOUSE_MANAGER");
        String managerToken = login(manager);
        var before = inventory().subList(0, 7);
        var request = Map.of("warehouseId", warehouse, "productId", product, "batchNumber", " Lot-001 ");
        call(post(BATCHES), managerToken, request, 403);
        assign(manager);
        long batch = call(post(BATCHES), managerToken, request, 200).path("id").asLong();
        assertThat(call(post(BATCHES), managerToken, request, 200).path("id").asLong()).isEqualTo(batch);
        call(post(BATCHES), managerToken, Map.of("warehouseId", warehouse, "productId", product,
                "batchNumber", " Lot-001 ", "manufacturedOn", "2026-11-01"), 409);
        assertThat(call(post(BATCHES), managerToken, Map.of("warehouseId", warehouse, "productId", product,
                "batchNumber", " lot-001 "), 200).path("id").asLong()).isNotEqualTo(batch);
        long operator = account("STOREKEEPER");
        assign(operator);
        call(post(BATCHES), login(operator), request, 403);
        call(get(BATCHES + "/{id}", batch), admin, null, 404);
        assertThat(jdbc.queryForObject("""
                select count(*) from audit_logs where entity_type='BATCH' and entity_id=? and action='BATCH_REGISTERED'
                """, Long.class, Long.toString(batch))).isEqualTo(1);
        assertThat(inventory().subList(0, 7)).isEqualTo(before);
    }

    @Test
    void usesPreRegisteredBatchAndValidatesReceiptSourceLocationAndLineSplits() throws Exception {
        jdbc.update("update products set track_batch=true where id=?", product);
        var draft = create();
        long order = orderId(draft);
        long source = sourceLine(draft);
        long location = location(warehouse);
        long batch = register("LOT-Receipt", null);
        call(post(RECEIPTS), admin, receipt(order, receiptLine(source, location, batch, unit, 1)), 409);
        confirm(order);
        call(post(RECEIPTS), admin, receipt(order, receiptLine(source, location, null, unit, 1)), 422);
        long other = id("insert into warehouses(code,name) values (?, 'Other') returning id", code());
        call(post(RECEIPTS), admin, receipt(order, receiptLine(source, location(other), batch, unit, 1)), 422);
        call(post(RECEIPTS), admin, receipt(order, receiptLine(sourceLine(create()), location, batch, unit, 1)), 404);
        var before = inventory();
        call(post(RECEIPTS), admin, receipt(order, receiptLine(source, location, batch, unit, 3),
                receiptLine(source, location, batch, unit, 3)), 409);
        var created = call(post(RECEIPTS), admin, receipt(order, receiptLine(source, location, batch, unit, 2),
                receiptLine(source, location, batch, unit, 3)), 201);
        var header = created.path("receipt");
        assertThat(header.path("warehouseId").asLong()).isEqualTo(warehouse);
        assertThat(header.path("supplierId").asLong()).isEqualTo(supplier);
        assertThat(header.path("code").asText()).matches("PN-[0-9]{4}-[0-9]{6,}");
        assertThat(created.path("lines").size()).isEqualTo(2);
        long receipt = header.path("id").asLong();
        var first = new java.util.HashMap<>(receiptLine(source, location, batch, unit, 1));
        long stableLine = created.path("lines").get(0).path("id").asLong();
        first.put("id", stableLine);
        var edited = call(patch(RECEIPTS + "/{id}", receipt), admin, Map.of("version", 0, "lines", List.of(first)), 200);
        assertThat(edited.path("lines").get(0).path("id").asLong()).isEqualTo(stableLine);
        call(patch(RECEIPTS + "/{id}", receipt), admin, Map.of("version", 0, "note", "Stale"), 409);
        assertThat(inventory()).isEqualTo(before);
        assertThat(call(get(RECEIPTS).param("purchaseOrderId", Long.toString(order)), admin, null, 200)
                .path("totalElements").asLong()).isEqualTo(1);
    }

    @Test
    void expiryMetadataIsTruthfulAndBlocksSubmission() throws Exception {
        product = id("""
                insert into products(sku,name,base_unit_id,track_batch,track_expiry)
                values (?, 'Expiry tracked',?,true,true) returning id
                """, code(), unit);
        var order = create();
        confirm(orderId(order));
        long batch = register("LOT-Dated", "2030-12-01");
        var draft = call(post(RECEIPTS), admin,
                receipt(orderId(order), receiptLine(sourceLine(order), location(warehouse), batch, unit, 1)), 201);
        assertThat(draft.path("lines").get(0).path("postingBlockedByExpiry").asBoolean()).isTrue();
        call(post(RECEIPTS + "/{id}/submit", receiptId(draft)), admin, Map.of("version", 0), 422);
        assertThat(call(get(RECEIPTS + "/{id}", receiptId(draft)), admin, null, 200)
                .path("receipt").path("status").asText()).isEqualTo("DRAFT");
    }

    @Test
    void reviewsPackagingByVersionAndKeepsFrozenOrderCostAndSeparateReceiptSnapshot() throws Exception {
        long carton = id("insert into units(code,name) values (?, 'Carton') returning id", code());
        long definition = id("""
                insert into unit_conversions(product_id,from_unit_id,to_unit_id,factor)
                values (?,?,?,12) returning id
                """, product, carton, unit);
        var order = call(post(PATH), admin, Map.of("warehouseId", warehouse, "supplierId", supplier,
                "lines", List.of(line(carton, 10, 120000))), 201);
        confirm(orderId(order));
        jdbc.update("update unit_conversions set factor=24,version=version+1 where id=?", definition);
        long location = location(warehouse);
        var draft = call(post(RECEIPTS), admin,
                receipt(orderId(order), receiptLine(sourceLine(order), location, null, carton, 5)), 201);
        long receipt = receiptId(draft);
        var snapshot = draft.path("lines").get(0);
        long line = snapshot.path("id").asLong();
        assertThat(snapshot.path("conversion").path("baseQuantity").decimalValue()).isEqualByComparingTo("120");
        assertThat(snapshot.path("baseUnitCost").decimalValue()).isEqualByComparingTo("10000");
        assertThat(draft.path("packagingReviewRequired").get(0).path("orderFactor").decimalValue())
                .isEqualByComparingTo("12");
        call(post(RECEIPTS + "/{id}/submit", receipt), admin, Map.of("version", 0), 409);
        jdbc.update("update unit_conversions set factor=20,version=version+1 where id=?", definition);
        call(post(RECEIPTS + "/{id}/submit", receipt), admin, Map.of("version", 0, "reviewedPackagingLineIds", List.of(line)), 409);
        var refreshed = new java.util.HashMap<>(receiptLine(sourceLine(order), location, null, carton, 5));
        refreshed.put("id", line);
        call(patch(RECEIPTS + "/{id}", receipt), admin, Map.of("version", 0, "lines", List.of(refreshed)), 200);
        var submitted = call(post(RECEIPTS + "/{id}/submit", receipt), admin,
                Map.of("version", 1, "reviewedPackagingLineIds", List.of(line)), 200);
        jdbc.update("update unit_conversions set factor=18,version=version+1 where id=?", definition);
        var approved = call(post(RECEIPTS + "/{id}/approve", receipt), admin, Map.of("version", 2), 200);
        assertThat(approved.path("receipt").path("status").asText()).isEqualTo("CONFIRMED");
        assertThat(approved.path("lines")).isEqualTo(submitted.path("lines"));
        assertThat(approved.path("lines").get(0).path("conversion").path("factor").decimalValue()).isEqualByComparingTo("20");
        assertThatThrownBy(() -> jdbc.update("update goods_receipt_items set unit_cost=1 where id=?", line))
                .hasMessageContaining("Only draft");
        call(patch(RECEIPTS + "/{id}", receipt), admin, Map.of("version", 3, "note", "Frozen"), 409);
    }

    @Test
    void enforcesStateSpecificCancellationScopeAndFinancialProtection() throws Exception {
        var order = create();
        confirm(orderId(order));
        long location = location(warehouse);
        long staff = account("WAREHOUSE_STAFF");
        String token = login(staff);
        var body = receipt(orderId(order), receiptLine(sourceLine(order), location, null, unit, 1));
        call(post(RECEIPTS), token, body, 404);
        assign(staff);
        var draft = call(post(RECEIPTS), token, body, 201);
        assertThat(draft.path("receipt").has("currency")).isFalse();
        assertThat(draft.path("lines").get(0).has("baseUnitCost")).isFalse();
        call(get(RECEIPTS).param("sort", "baseUnitCost,desc"), token, null, 400);
        call(post(RECEIPTS), token, Map.of("purchaseOrderId", orderId(order), "unitCost", 999), 400);
        long id = receiptId(draft);
        call(post(RECEIPTS + "/{id}/cancel", id), token, Map.of("version", 0, "reason", " "), 400);
        call(post(RECEIPTS + "/{id}/submit", id), token, Map.of("version", 0), 200);
        call(post(RECEIPTS + "/{id}/cancel", id), token, Map.of("version", 1, "reason", "Stop"), 403);
        call(post(RECEIPTS + "/{id}/approve", id), token, Map.of("version", 1), 403);
        call(post(RECEIPTS + "/{id}/approve", id), admin, Map.of("version", 1), 200);
        call(post(RECEIPTS + "/{id}/cancel", id), token, Map.of("version", 2, "reason", "Stop"), 403);
        jdbc.update("update suppliers set status='INACTIVE' where id=?", supplier);
        jdbc.update("update products set status='INACTIVE' where id=?", product);
        call(post(RECEIPTS + "/{id}/cancel", id), admin, Map.of("version", 2, "reason", "Stop"), 200);
        cancel(orderId(order), 2, 200);
        long legacy = id("insert into goods_receipts(code,warehouse_id,supplier_id) values (?,?,?) returning id",
                code(), warehouse, supplier);
        call(get(RECEIPTS + "/{id}", legacy), admin, null, 404);
    }

    @Test
    void concurrentRegistrationCreatesOneBatchAndWarehouseRevocationRollsBackNewBatch() throws Exception {
        jdbc.update("update products set track_batch=true where id=?", product);
        var body = Map.of("warehouseId", warehouse, "productId", product, "batchNumber", "Concurrent");
        assertThat(race(() -> responseStatus(post(BATCHES), body), () -> responseStatus(post(BATCHES), body)))
                .containsExactly(200, 200);
        assertThat(jdbc.queryForObject("select count(*) from batches where product_id=? and batch_number='Concurrent'",
                Long.class, product)).isEqualTo(1);
        assertThat(afterWriter(() -> jdbc.update("update warehouses set status='INACTIVE' where id=?", warehouse),
                "%warehouses%for update%", () -> responseStatus(post(BATCHES),
                        Map.of("warehouseId", warehouse, "productId", product, "batchNumber", "Rolled back"))))
                .isEqualTo(403);
        assertThat(jdbc.queryForObject("select count(*) from batches where product_id=? and batch_number='Rolled back'",
                Long.class, product)).isZero();
    }

    @Test
    void serializesReceiptCreationAgainstOrderCancellationAndReceiptTransitions() throws Exception {
        var order = create();
        confirm(orderId(order));
        var batchless = receipt(orderId(order), receiptLine(sourceLine(order), location(warehouse), null, unit, 2));
        var results = race(() -> responseStatus(post(RECEIPTS), batchless), () ->
                responseStatus(post(PATH + "/{id}/cancel", orderId(order)), Map.of("version", 2, "reason", "Race")));
        if (results.get(0) == 201) {
            assertThat(results).containsExactly(201, 409);
        } else {
            assertThat(results).containsExactly(409, 200);
        }
        var another = create();
        confirm(orderId(another));
        long receipt = receiptId(call(post(RECEIPTS), admin,
                receipt(orderId(another), receiptLine(sourceLine(another), location(warehouse), null, unit, 1)), 201));
        assertThat(race(() -> receiptTransitionStatus(receipt, "submit", 0), () -> receiptTransitionStatus(receipt, "submit", 0)))
                .containsExactlyInAnyOrder(200, 409);
        assertThat(race(() -> receiptTransitionStatus(receipt, "approve", 1), () -> receiptTransitionStatus(receipt, "approve", 1)))
                .containsExactlyInAnyOrder(200, 409);
        assertThat(jdbc.queryForObject("""
                select count(*) from audit_logs where entity_type='GOODS_RECEIPT' and entity_id=?
                and action in ('GOODS_RECEIPT_SUBMITTED','GOODS_RECEIPT_APPROVED')
                """, Long.class, Long.toString(receipt))).isEqualTo(2);
    }

    @Test
    void receiptAndBatchRegistrationRollBackWithCallerTransaction() throws Exception {
        jdbc.update("update products set track_batch=true where id=?", product);
        var order = create();
        confirm(orderId(order));
        long location = location(warehouse);
        var before = inventory();
        transactions.executeWithoutResult(tx -> {
            try {
                long batch = register("RolledBackCaller", null);
                call(post(RECEIPTS), admin, receipt(orderId(order),
                        receiptLine(sourceLine(order), location, batch, unit, 2)), 201);
            } catch (Exception error) {
                throw new IllegalStateException(error);
            }
            tx.setRollbackOnly();
        });
        assertThat(inventory()).isEqualTo(before);
        assertThat(jdbc.queryForObject("select count(*) from goods_receipts where purchase_order_id=?",
                Long.class, orderId(order))).isZero();
    }

    @Test
    void receiptRacesRespectLocationConversionAndVersionCoordination() throws Exception {
        long carton = id("insert into units(code,name) values (?, 'Carton') returning id", code());
        long definition = id("""
                insert into unit_conversions(product_id,from_unit_id,to_unit_id,factor)
                values (?,?,?,2) returning id
                """, product, carton, unit);
        var order = call(post(PATH), admin, Map.of("warehouseId", warehouse, "supplierId", supplier,
                "lines", List.of(line(carton, 5, 120))), 201);
        confirm(orderId(order));
        long location = location(warehouse);
        var line = receiptLine(sourceLine(order), location, null, carton, 1);
        long receipt = receiptId(call(post(RECEIPTS), admin, receipt(orderId(order), line), 201));
        assertThat(race(() -> receiptTransitionStatus(receipt, "submit", 0),
                () -> responseStatus(patch("/api/v1/warehouses/{warehouse}/locations/{id}/status", warehouse, location),
                        Map.of("version", 0, "status", "INACTIVE")))).containsExactly(200, 409);
        assertThat(race(() -> receiptTransitionStatus(receipt, "approve", 1), () ->
                responseStatus(post(RECEIPTS + "/{id}/cancel", receipt), Map.of("version", 1, "reason", "Race"))))
                .containsExactlyInAnyOrder(200, 409);
        long second = receiptId(call(post(RECEIPTS), admin, receipt(orderId(order), line), 201));
        assertThat(race(() -> receiptTransitionStatus(second, "submit", 0), () ->
                responseStatus(patch(RECEIPTS + "/{id}", second), Map.of("version", 0, "note", "Race"))))
                .containsExactlyInAnyOrder(200, 409);
        long third = receiptId(call(post(RECEIPTS), admin, receipt(orderId(order), line), 201));
        assertThat(afterWriter(() -> {
            jdbc.execute("select pg_advisory_xact_lock(941401, 2)");
            jdbc.update("update unit_conversions set factor=3,version=version+1 where id=?", definition);
        }, "%pg_advisory_xact_lock_shared(941401, 2)%", () -> receiptTransitionStatus(third, "submit", 0)))
                .isEqualTo(409);
        assertThat(call(get(RECEIPTS + "/{id}", third), admin, null, 200).path("receipt").path("version").asLong())
                .isZero();
    }

    @Test
    void failedAuditLeavesNoReceiptBatchOrSequenceEffect() throws Exception {
        jdbc.update("update products set track_batch=true where id=?", product);
        var order = create();
        confirm(orderId(order));
        long location = location(warehouse);
        long batch = register("AuditFixture", null);
        var before = inventory();
        assertAuditRollback("BATCH_REGISTERED", () -> register("RejectedAudit", null));
        assertAuditRollback("GOODS_RECEIPT_CREATED", () -> call(post(RECEIPTS), admin,
                receipt(orderId(order), receiptLine(sourceLine(order), location, batch, unit, 1)), 201));
        assertThat(inventory()).isEqualTo(before);
        assertThat(jdbc.queryForObject("select count(*) from goods_receipts where purchase_order_id=?",
                Long.class, orderId(order))).isZero();
    }

    @Test
    void countsVerifiedPreviouslyPostedEvidenceButDoesNotReserveOutstandingForDrafts() throws Exception {
        var order = create();
        confirm(orderId(order));
        long location = location(warehouse);
        var fixture = call(post(RECEIPTS), admin, receipt(orderId(order),
                receiptLine(sourceLine(order), location, null, unit, 2)), 201);
        long receipt = receiptId(fixture);
        long line = fixture.path("lines").get(0).path("id").asLong();
        call(post(RECEIPTS + "/{id}/submit", receipt), admin, Map.of("version", 0), 200);
        call(post(RECEIPTS + "/{id}/approve", receipt), admin, Map.of("version", 1), 200);
        jdbc.update("update goods_receipts set status='COMPLETED' where id=?", receipt);
        call(post(RECEIPTS), admin, receipt(orderId(order),
                receiptLine(sourceLine(order), location, null, unit, 1)), 409);
        // Existing-history fixture only. Phase 7.3 provides no posting command.
        jdbc.update("insert into inventory_valuation_currency(singleton,currency) values (true,'VND') on conflict do nothing");
        long movement = id("""
                insert into stock_movements(movement_type,product_id,warehouse_id,location_id,quantity,unit_cost,
                    ref_type,ref_id,ref_line_id,posting_key,created_by)
                values ('RECEIPT',?,?,?,2,120,'GOODS_RECEIPT',?,?,?,?) returning id
                """, product, warehouse, location, receipt, line, code(), adminId);
        jdbc.update("""
                insert into stock_posting_evidence(movement_id,original_quantity,original_unit_id,base_unit_id,
                    factor,direction,currency,value_delta) values (?,2,?,?,1,'IDENTITY','VND',240)
                """, movement, unit, unit);
        var before = inventory();
        call(post(RECEIPTS), admin, receipt(orderId(order),
                receiptLine(sourceLine(order), location, null, unit, 4)), 409);
        var remaining = receipt(orderId(order), receiptLine(sourceLine(order), location, null, unit, 3));
        call(post(RECEIPTS), admin, remaining, 201);
        call(post(RECEIPTS), admin, remaining, 201);
        call(post(RECEIPTS + "/{id}/cancel", receipt), admin, Map.of("version", 2, "reason", "Too late"), 409);
        assertThat(inventory()).isEqualTo(before);
    }

    private void assertAuditRollback(String action, Callable<?> request) {
        assertThatThrownBy(() -> transactions.executeWithoutResult(tx -> {
            jdbc.execute("""
                    create function reject_test_receipt_audit() returns trigger language plpgsql as $$
                    begin
                      if new.action=TG_ARGV[0] then raise exception 'isolated receipt audit rejection'; end if;
                      return new;
                    end; $$
                    """);
            jdbc.execute("create trigger reject_test_receipt_audit before insert on audit_logs "
                    + "for each row execute function reject_test_receipt_audit('" + action + "')");
            try {
                request.call();
            } catch (Exception error) {
                throw new IllegalStateException(error);
            }
        })).hasStackTraceContaining("isolated receipt audit rejection");
    }

    private long register(String number, String expiry) throws Exception {
        var body = new java.util.HashMap<String, Object>(Map.of(
                "warehouseId", warehouse, "productId", product, "batchNumber", number));
        if (expiry != null) {
            body.put("expiresOn", expiry);
        }
        return call(post(BATCHES), admin, body, 200).path("id").asLong();
    }

    @Test
    void postingReconcilesSixtyThenFortyPreservesOriginalReplayAndOtherReceipts() throws Exception {
        var order = ordered(unit, 100, 50000);
        long orderId = orderId(order);
        long location = location(warehouse);
        long sixty = ready(order, location, unit, 60);
        long fifty = ready(order, location, unit, 50);
        long forty = ready(order, location, unit, 40);
        UUID firstKey = UUID.randomUUID();
        var before = inventory();
        var first = postReceipt(sixty, firstKey, 2, admin, 200);
        assertThat(first.path("purchaseOrder").path("classification").asText()).isEqualTo("PARTIAL");
        assertThat(first.path("purchaseOrder").path("lines").get(0).path("outstandingBaseQuantity").decimalValue())
                .isEqualByComparingTo("40");
        assertPool("60", "3000000");
        var partial = inventory();
        assertThat(partial).isNotEqualTo(before);
        assertThat(postReceipt(sixty, firstKey, 2, admin, 200)).isEqualTo(first);
        postReceipt(sixty, UUID.randomUUID(), 2, admin, 409);
        postReceipt(sixty, firstKey, 3, admin, 409);
        postReceipt(fifty, firstKey, 2, admin, 409);
        postReceipt(fifty, UUID.randomUUID(), 2, admin, 409);
        assertThat(inventory()).isEqualTo(partial);
        var last = postReceipt(forty, UUID.randomUUID(), 2, admin, 200);
        assertThat(last.path("purchaseOrder").path("status").asText()).isEqualTo("COMPLETED");
        assertThat(last.path("purchaseOrder").path("classification").asText()).isEqualTo("FULL");
        assertPool("100", "5000000");
        assertThat(postReceipt(sixty, firstKey, 2, admin, 200)).isEqualTo(first);
        assertThat(call(get(RECEIPTS + "/{id}", fifty), admin, null, 200).path("receipt").path("status").asText())
                .isEqualTo("CONFIRMED");
        postReceipt(fifty, UUID.randomUUID(), 2, admin, 409);
        call(post(RECEIPTS + "/{id}/cancel", fifty), admin, Map.of("version", 2, "reason", "Po fulfilled"), 200);
        assertThat(jdbc.queryForObject("""
                select count(*) from goods_receipt_posting_operations op
                join goods_receipts r on r.id=op.receipt_id where r.purchase_order_id=?
                """, Long.class, orderId)).isEqualTo(2);
        assertThat(receiptAudit(sixty)).isEqualTo(1);
        assertThat(receiptAudit(forty)).isEqualTo(1);
        assertThat(auditCount(orderId, "PURCHASE_ORDER_COMPLETED")).isEqualTo(1);
        assertThat(jdbc.queryForObject("""
                select count(*) from stock_movements m join stock_posting_evidence e on e.movement_id=m.id
                where m.product_id=? and m.ref_type='GOODS_RECEIPT'
                """, Long.class, product)).isEqualTo(2);
        assertThatThrownBy(() -> jdbc.update("update goods_receipt_posting_operations set posted_at=now() where receipt_id=?",
                sixty)).isInstanceOf(org.springframework.dao.DataAccessException.class);
    }

    @Test
    void weightedAverageUsesExistingValuedStockAndImmutableEvidence() throws Exception {
        var opening = ordered(unit, 100, 50000);
        long location = location(warehouse);
        long openingReceipt = ready(opening, location, unit, 100);
        UUID openingKey = UUID.randomUUID();
        var openingResult = postReceipt(openingReceipt, openingKey, 2, admin, 200);
        var purchase = ordered(unit, 50, 80000);
        long receipt = ready(purchase, location, unit, 50);
        var result = postReceipt(receipt, UUID.randomUUID(), 2, admin, 200);
        assertPool("150", "9000000");
        assertThat(jdbc.queryForObject("select average_unit_cost from stock_balances where warehouse_id=? and product_id=?",
                java.math.BigDecimal.class, warehouse, product)).isEqualByComparingTo("60000");
        assertThat(result.path("lines").get(0).path("baseUnitCost").decimalValue()).isEqualByComparingTo("80000");
        assertThat(result.path("lines").get(0).path("appliedValueDelta").decimalValue()).isEqualByComparingTo("4000000");
        assertThat(postReceipt(openingReceipt, openingKey, 2, admin, 200)).isEqualTo(openingResult);
    }

    @Test
    void postsReviewedPackagingUsingFrozenPurchaseCostAndRejectsLaterDrift() throws Exception {
        long carton = id("insert into units(code,name) values (?, 'Carton') returning id", code());
        long conversion = id("""
                insert into unit_conversions(product_id,from_unit_id,to_unit_id,factor)
                values (?,?,?,12) returning id
                """, product, carton, unit);
        var order = ordered(carton, 10, 120000);
        jdbc.update("update unit_conversions set factor=24,version=version+1 where id=?", conversion);
        long location = location(warehouse);
        long receipt = ready(order, location, carton, 5);
        long later = ready(order, location, carton, 2);
        var result = postReceipt(receipt, UUID.randomUUID(), 2, admin, 200);
        assertThat(result.path("lines").get(0).path("baseUnitCost").decimalValue()).isEqualByComparingTo("10000");
        assertPool("120", "1200000");
        assertThat(jdbc.queryForObject("select factor from stock_posting_evidence where movement_id=?",
                java.math.BigDecimal.class, result.path("lines").get(0).path("movementId").asLong()))
                .isEqualByComparingTo("24");
        postReceipt(later, UUID.randomUUID(), 2, admin, 409);
        var other = ordered(carton, 3, 120000);
        long drift = ready(other, location, carton, 1);
        jdbc.update("update unit_conversions set factor=20,version=version+1 where id=?", conversion);
        postReceipt(drift, UUID.randomUUID(), 2, admin, 409);
        assertPool("120", "1200000");
    }

    @Test
    void secondLineFailureAndOuterRollbackLeaveNoPostingAndUuidCanBeRetried() throws Exception {
        var order = ordered(unit, 5, 120);
        long location = location(warehouse);
        long receipt = readyReceipt(order, receiptLine(sourceLine(order), location, null, unit, 2),
                receiptLine(sourceLine(order), location, null, unit, 3));
        UUID operation = UUID.randomUUID();
        var before = inventory();
        assertThatThrownBy(() -> transactions.executeWithoutResult(tx -> {
            jdbc.execute("""
                    create function reject_second_posting_line() returns trigger language plpgsql as $$
                    begin if exists(select 1 from stock_movements where ref_type='GOODS_RECEIPT' and ref_id=new.ref_id)
                        then raise exception 'isolated second line rejection after first movement'; end if;
                        return new;
                    end; $$
                    """);
            jdbc.execute("""
                    create trigger reject_second_posting_line before insert on stock_movements
                    for each row execute function reject_second_posting_line()
                    """);
            try {
                postReceipt(receipt, operation, 2, admin, 200);
            } catch (Exception error) {
                throw new IllegalStateException(error);
            }
        })).hasStackTraceContaining("isolated second line rejection after first movement");
        assertPostingRollback(receipt, orderId(order), before);
        transactions.executeWithoutResult(tx -> {
            try {
                postReceipt(receipt, operation, 2, admin, 200);
            } catch (Exception error) {
                throw new IllegalStateException(error);
            }
            tx.setRollbackOnly();
        });
        assertPostingRollback(receipt, orderId(order), before);
        postReceipt(receipt, operation, 2, admin, 200);
        assertPool("5", "600");
    }

    @Test
    void postingReplayRechecksPermissionsAssignmentAndFinancialProjection() throws Exception {
        var order = ordered(unit, 4, 120);
        long receipt = ready(order, location(warehouse), unit, 2);
        long user = account("STOREKEEPER");
        assign(user);
        String token = login(user);
        UUID operation = UUID.randomUUID();
        var redacted = postReceipt(receipt, operation, 2, token, 200);
        assertThat(redacted.has("currency")).isFalse();
        assertThat(redacted.path("lines").get(0).has("baseUnitCost")).isFalse();
        assertThat(postReceipt(receipt, operation, 2, token, 200)).isEqualTo(redacted);
        assertThat(postReceipt(receipt, operation, 2, admin, 200).path("currency").asText()).isEqualTo("VND");
        long staff = account("WAREHOUSE_STAFF");
        assign(staff);
        postReceipt(receipt, operation, 2, login(staff), 403);
        long noRead = account(null);
        assign(noRead);
        grant(noRead, "GOODS_RECEIPT_COMPLETE");
        postReceipt(receipt, operation, 2, login(noRead), 403);
        jdbc.update("delete from user_warehouse_access where user_id=?", user);
        postReceipt(receipt, operation, 2, token, 404);
        assign(user);
        jdbc.update("delete from user_roles where user_id=?", user);
        postReceipt(receipt, operation, 2, token, 403);
        assertThat(receiptAudit(receipt)).isEqualTo(1);
    }

    @Test
    void competingPostingsSerializeOutstandingAndIdenticalRetries() throws Exception {
        var order = ordered(unit, 100, 50000);
        long location = location(warehouse);
        long sixty = ready(order, location, unit, 60);
        UUID first = UUID.randomUUID();
        assertThat(race(() -> postStatus(sixty, first), () -> postStatus(sixty, first))).containsExactly(200, 200);
        long thirty = ready(order, location, unit, 30);
        long twenty = ready(order, location, unit, 20);
        var a = UUID.randomUUID();
        var b = UUID.randomUUID();
        var outcomes = race(() -> postStatus(thirty, a), () -> postStatus(twenty, b));
        assertThat(outcomes).containsExactlyInAnyOrder(200, 409);
        assertPool(outcomes.getFirst() == 200 ? "90" : "80",
                outcomes.getFirst() == 200 ? "4500000" : "4000000");
        assertThat(receiptAudit(sixty)).isEqualTo(1);
        assertThat(receiptAudit(thirty) + receiptAudit(twenty)).isEqualTo(1);
    }

    @Test
    void postingAndCancellationRaceHasOneWinner() throws Exception {
        var order = ordered(unit, 5, 120);
        long receipt = ready(order, location(warehouse), unit, 4);
        UUID operation = UUID.randomUUID();
        var results = race(() -> postStatus(receipt, operation), () ->
                responseStatus(post(RECEIPTS + "/{id}/cancel", receipt), Map.of("version", 2, "reason", "Race")));
        assertThat(results).containsExactlyInAnyOrder(200, 409);
        assertThat(receiptAudit(receipt)).isEqualTo(results.getFirst() == 200 ? 1 : 0);
        assertThat(jdbc.queryForObject("select count(*) from stock_movements where ref_type='GOODS_RECEIPT' and ref_id=?",
                Long.class, receipt)).isEqualTo(results.getFirst() == 200 ? 1 : 0);
    }

    @Test
    void oppositeLineOrderUsesCompatibleLocksOverSharedPools() throws Exception {
        long secondProduct = id("insert into products(sku,name,base_unit_id) values (?, 'Other', ?) returning id", code(), unit);
        var otherLine = Map.of("productId", secondProduct, "orderUnitId", unit, "quantity", 10, "unitPrice", 200);
        var order = call(post(PATH), admin, Map.of("warehouseId", warehouse, "supplierId", supplier,
                "lines", List.of(line(unit, 10, 120), otherLine)), 201);
        confirm(orderId(order));
        long otherSource = order.path("lines").get(1).path("id").asLong();
        long location = location(warehouse);
        var a = receiptLine(sourceLine(order), location, null, unit, 5);
        var b = receiptLine(otherSource, location, null, unit, 5);
        long first = readyReceipt(order, a, b);
        long second = readyReceipt(order, b, a);
        assertThat(race(() -> postStatus(first, UUID.randomUUID()), () -> postStatus(second, UUID.randomUUID())))
                .containsExactly(200, 200);
        assertPool("10", "1200");
        assertThat(jdbc.queryForObject("select inventory_value from inventory_valuations where warehouse_id=? and product_id=?",
                java.math.BigDecimal.class, warehouse, secondProduct)).isEqualByComparingTo("2000");
        assertState(call(get(PATH + "/{id}", orderId(order)), admin, null, 200), "COMPLETED", 3);
    }

    @Test
    void oneUuidAcrossDisjointReceiptsCommitsOnlyOneOperation() throws Exception {
        var firstOrder = ordered(unit, 2, 120);
        long first = ready(firstOrder, location(warehouse), unit, 1);
        warehouse = id("insert into warehouses(code,name) values (?, 'Other') returning id", code());
        product = id("insert into products(sku,name,base_unit_id) values (?, 'Other', ?) returning id", code(), unit);
        supplier = id("insert into suppliers(code,name) values (?, 'Other') returning id", code());
        var secondOrder = ordered(unit, 2, 120);
        long second = ready(secondOrder, location(warehouse), unit, 1);
        UUID operation = UUID.randomUUID();
        assertThat(race(() -> postStatus(first, operation), () -> postStatus(second, operation)))
                .containsExactlyInAnyOrder(200, 409);
        assertThat(jdbc.queryForObject("select count(*) from goods_receipt_posting_operations where operation_uuid=?",
                Long.class, operation)).isEqualTo(1);
        assertThat(jdbc.queryForObject("""
                select count(*) from stock_movements where ref_type='GOODS_RECEIPT' and ref_id in (?,?)
                """, Long.class, first, second)).isEqualTo(1);
    }

    @Test
    void postingAuditFailureAndWarehouseOrLocationRacesPreserveAtomicEffects() throws Exception {
        var order = ordered(unit, 5, 120);
        long location = location(warehouse);
        long receipt = ready(order, location, unit, 4);
        var operation = UUID.randomUUID();
        var before = inventory();
        assertAuditRollback("GOODS_RECEIPT_POSTED", () -> postReceipt(receipt, operation, 2, admin, 200));
        assertPostingRollback(receipt, orderId(order), before);
        call(patch("/api/v1/warehouses/{warehouse}/locations/{id}/status", warehouse, location),
                admin, Map.of("version", 0, "status", "INACTIVE"), 409);
        assertThat(race(() -> postStatus(receipt, operation),
                () -> responseStatus(patch("/api/v1/warehouses/{id}/status", warehouse),
                        Map.of("version", 0, "status", "INACTIVE")))).containsExactly(200, 409);
        assertPool("4", "480");
    }

    @Test
    void postingRereadsSnapshotAfterWaitingForConversionWriter() throws Exception {
        long carton = id("insert into units(code,name) values (?, 'Carton') returning id", code());
        long conversion = id("""
                insert into unit_conversions(product_id,from_unit_id,to_unit_id,factor)
                values (?,?,?,12) returning id
                """, product, carton, unit);
        var order = ordered(carton, 4, 120);
        long receipt = ready(order, location(warehouse), carton, 1);
        var before = inventory();
        UUID operation = UUID.randomUUID();
        assertThat(afterWriter(() -> {
            jdbc.execute("select pg_advisory_xact_lock(941401, 2)");
            jdbc.update("update unit_conversions set factor=13,version=version+1 where id=?", conversion);
        }, "%pg_advisory_xact_lock_shared(941401, 2)%", () -> postStatus(receipt, operation))).isEqualTo(409);
        assertPostingRollback(receipt, orderId(order), before);
    }

    @Test
    void postsSplitBatchesAtSeparateLocationsAndSerializesDifferentKeys() throws Exception {
        jdbc.update("update products set track_batch=true where id=?", product);
        var order = ordered(unit, 10, 150);
        long firstLocation = location(warehouse);
        long secondLocation = location(warehouse);
        long firstBatch = register("Posting-A", null);
        long secondBatch = register("Posting-B", null);
        long receipt = readyReceipt(order, receiptLine(sourceLine(order), firstLocation, firstBatch, unit, 4),
                receiptLine(sourceLine(order), secondLocation, secondBatch, unit, 6));
        var first = UUID.randomUUID();
        var second = UUID.randomUUID();
        assertThat(race(() -> postStatus(receipt, first), () -> postStatus(receipt, second)))
                .containsExactlyInAnyOrder(200, 409);
        assertPool("10", "1500");
        assertThat(jdbc.queryForObject("""
                select quantity_on_hand from stock_balances where warehouse_id=? and location_id=? and batch_id=?
                """, java.math.BigDecimal.class, warehouse, firstLocation, firstBatch)).isEqualByComparingTo("4");
        assertThat(jdbc.queryForObject("""
                select quantity_on_hand from stock_balances where warehouse_id=? and location_id=? and batch_id=?
                """, java.math.BigDecimal.class, warehouse, secondLocation, secondBatch)).isEqualByComparingTo("6");
        assertThat(receiptAudit(receipt)).isEqualTo(1);
    }

    @Test
    void firstPostingWaitsForProductChangesButReplayPreservesHistoricalResult() throws Exception {
        var order = ordered(unit, 10, 120);
        long location = location(warehouse);
        long first = ready(order, location, unit, 2);
        long second = ready(order, location, unit, 2);
        UUID firstKey = UUID.randomUUID();
        var posted = postReceipt(first, firstKey, 2, admin, 200);
        var before = inventory();
        assertThat(afterWriter(() -> jdbc.update("update products set status='INACTIVE' where id=?", product),
                "%SELECT id FROM products%FOR UPDATE%", () -> postStatus(second, UUID.randomUUID()))).isEqualTo(422);
        assertThat(postReceipt(first, firstKey, 2, admin, 200)).isEqualTo(posted);
        assertPostingRollback(second, orderId(order), before);
    }

    @Test
    void concurrentExistingInventoryIssueAndPurchasingReceiptReconcileSameValuationPool() throws Exception {
        long location = location(warehouse);
        var opening = ordered(unit, 100, 50000);
        postReceipt(ready(opening, location, unit, 100), UUID.randomUUID(), 2, admin, 200);
        var order = ordered(unit, 50, 50000);
        long receipt = ready(order, location, unit, 20);
        long issue = id("insert into goods_issues(code,warehouse_id) values (?,?) returning id", code(), warehouse);
        long issueLine = id("""
                insert into goods_issue_items(goods_issue_id,warehouse_id,location_id,product_id,quantity,unit_cost)
                values (?,?,?,?,20,0) returning id
                """, issue, warehouse, location, product);
        jdbc.update("update goods_issues set status='PENDING_APPROVAL' where id=?", issue);
        jdbc.update("update goods_issues set status='CONFIRMED' where id=?", issue);
        assertThat(race(() -> postStatus(receipt, UUID.randomUUID()), () -> {
            var grants = List.of("WAREHOUSE_ACCESS_GLOBAL", "GOODS_ISSUE_COMPLETE", "UNIT_READ", "PRODUCT_READ");
            var principal = new com.nguyentandung.stockflow.wms.auth.application.SessionPrincipal(adminId,
                    UUID.randomUUID(), 0, new com.nguyentandung.stockflow.wms.auth.application.AuthorizationGrants(
                            List.of("ADMIN"), grants));
            var context = org.springframework.security.core.context.SecurityContextHolder.getContext();
            context.setAuthentication(org.springframework.security.authentication.UsernamePasswordAuthenticationToken.authenticated(
                    principal, null, grants.stream().map(org.springframework.security.core.authority.SimpleGrantedAuthority::new).toList()));
            try {
                var result = transactions.execute(tx -> stockPosting.issue(
                        new com.nguyentandung.stockflow.wms.inventory.application.StockPostingService.Command(
                                warehouse, issue, issueLine, unit, new java.math.BigDecimal("20"))));
                assertThat(result.signedQuantity()).isEqualByComparingTo("-20");
                return 200;
            } finally {
                org.springframework.security.core.context.SecurityContextHolder.clearContext();
            }
        })).containsExactly(200, 200);
        assertPool("100", "5000000");
    }

    private void assertPostingRollback(long receipt, long order, List<String> inventoryBefore) throws Exception {
        assertThat(inventory()).isEqualTo(inventoryBefore);
        assertThat(call(get(RECEIPTS + "/{id}", receipt), admin, null, 200).path("receipt").path("version").asLong())
                .isEqualTo(2);
        assertState(call(get(PATH + "/{id}", order), admin, null, 200), "CONFIRMED", 2);
        assertThat(receiptAudit(receipt)).isZero();
        assertThat(jdbc.queryForObject("select count(*) from goods_receipt_posting_operations where receipt_id=?",
                Long.class, receipt)).isZero();
    }

    private JsonNode ordered(long orderUnit, int quantity, int price) throws Exception {
        var order = call(post(PATH), admin, Map.of("warehouseId", warehouse, "supplierId", supplier,
                "lines", List.of(line(orderUnit, quantity, price))), 201);
        confirm(orderId(order));
        return order;
    }

    private long ready(JsonNode order, long location, long receiptUnit, int quantity) throws Exception {
        return readyReceipt(order, receiptLine(sourceLine(order), location, null, receiptUnit, quantity));
    }

    @SafeVarargs
    private final long readyReceipt(JsonNode order, Map<String, Object>... lines) throws Exception {
        var draft = call(post(RECEIPTS), admin, receipt(orderId(order), lines), 201);
        long receipt = receiptId(draft);
        var reviewed = new java.util.ArrayList<Long>();
        draft.path("packagingReviewRequired").forEach(item -> reviewed.add(item.path("receiptLineId").asLong()));
        call(post(RECEIPTS + "/{id}/submit", receipt), admin,
                Map.of("version", 0, "reviewedPackagingLineIds", reviewed), 200);
        call(post(RECEIPTS + "/{id}/approve", receipt), admin, Map.of("version", 1), 200);
        return receipt;
    }

    private JsonNode postReceipt(long receipt, UUID uuid, long version, String token, int expected) throws Exception {
        return call(post(RECEIPTS + "/{id}/post", receipt).header("Idempotency-Key", uuid.toString()),
                token, Map.of("version", version), expected);
    }

    private int postStatus(long receipt, UUID uuid) throws Exception {
        return responseStatus(post(RECEIPTS + "/{id}/post", receipt).header("Idempotency-Key", uuid.toString()),
                Map.of("version", 2));
    }

    private long receiptAudit(long receipt) {
        return jdbc.queryForObject("""
                select count(*) from audit_logs where entity_type='GOODS_RECEIPT' and entity_id=?
                and action='GOODS_RECEIPT_POSTED'
                """, Long.class, Long.toString(receipt));
    }

    private void assertPool(String quantity, String value) {
        var pool = jdbc.queryForMap("select physical_quantity,inventory_value from inventory_valuations where warehouse_id=? and product_id=?",
                warehouse, product);
        assertThat((java.math.BigDecimal) pool.get("physical_quantity")).isEqualByComparingTo(quantity);
        assertThat((java.math.BigDecimal) pool.get("inventory_value")).isEqualByComparingTo(value);
        assertThat(jdbc.queryForObject("""
                select coalesce(sum(quantity_on_hand),0) from stock_balances where warehouse_id=? and product_id=?
                """, java.math.BigDecimal.class, warehouse, product)).isEqualByComparingTo(quantity);
        assertThat(jdbc.queryForObject("""
                select coalesce(sum(e.value_delta),0) from stock_movements m join stock_posting_evidence e on e.movement_id=m.id
                where m.warehouse_id=? and m.product_id=?
                """, java.math.BigDecimal.class, warehouse, product)).isEqualByComparingTo(value);
    }

    private void assign(long user) {
        jdbc.update("insert into user_warehouse_access(user_id,warehouse_id,assigned_by) values (?,?,?)",
                user, warehouse, adminId);
    }

    private void confirm(long order) throws Exception {
        transition(order, "submit", 0, 200);
        transition(order, "approve", 1, 200);
    }

    private long location(long warehouseId) {
        return id("insert into locations(code,name,warehouse_id) values (?, 'Receiving',?) returning id", code(), warehouseId);
    }

    private static long sourceLine(JsonNode order) {
        return order.path("lines").get(0).path("id").asLong();
    }

    private static long receiptId(JsonNode receipt) {
        return receipt.path("receipt").path("id").asLong();
    }

    @SafeVarargs
    private static Map<String, Object> receipt(long order, Map<String, Object>... lines) {
        return Map.of("purchaseOrderId", order, "lines", List.of(lines));
    }

    private static Map<String, Object> receiptLine(long source, long location, Long batch, long unit, int quantity) {
        var line = new java.util.HashMap<String, Object>(Map.of("purchaseOrderLineId", source, "locationId", location,
                "enteredUnitId", unit, "enteredQuantity", quantity));
        if (batch != null) {
            line.put("batchId", batch);
        }
        return line;
    }

    private int receiptTransitionStatus(long receipt, String action, long version) throws Exception {
        return responseStatus(post(RECEIPTS + "/{id}/" + action, receipt), Map.of("version", version));
    }

    private JsonNode transition(long order, String operation, long version, int expected) throws Exception {
        return call(post(PATH + "/{id}/" + operation, order), admin, Map.of("version", version), expected);
    }

    private JsonNode cancel(long order, long version, int expected) throws Exception {
        return call(post(PATH + "/{id}/cancel", order), admin,
                Map.of("version", version, "reason", "Supplier unavailable"), expected);
    }

    private void deactivate(long id, int expected) throws Exception {
        call(patch("/api/v1/warehouses/{id}/status", id), admin, Map.of("version", 0, "status", "INACTIVE"), expected);
    }

    private long auditCount(long order, String action) {
        return jdbc.queryForObject("select count(*) from audit_logs where entity_type='PURCHASE_ORDER' and entity_id=? and action=?",
                Long.class, Long.toString(order), action);
    }

    private int transitionStatus(long order, String operation, long version) throws Exception {
        return responseStatus(post(PATH + "/{id}/" + operation, order), Map.of("version", version));
    }

    private int responseStatus(MockHttpServletRequestBuilder request, Object body) throws Exception {
        return mvc.perform(request.header("Authorization", "Bearer " + admin)
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body)))
                .andReturn().getResponse().getStatus();
    }

    private List<Integer> race(Callable<Integer> left, Callable<Integer> right) throws Exception {
        var start = new java.util.concurrent.CyclicBarrier(2);
        try (var threads = Executors.newFixedThreadPool(2)) {
            var first = threads.submit(() -> { start.await(10, TimeUnit.SECONDS); return left.call(); });
            var second = threads.submit(() -> { start.await(10, TimeUnit.SECONDS); return right.call(); });
            return List.of(first.get(20, TimeUnit.SECONDS), second.get(20, TimeUnit.SECONDS));
        }
    }

    private JsonNode create() throws Exception {
        return call(post(PATH), admin, Map.of("warehouseId", warehouse, "supplierId", supplier,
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
        long role = id("insert into roles(code,name) values (?, 'Purchasing test role') returning id", code());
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
        return "PO-" + UUID.randomUUID().toString().substring(0, 10);
    }
}
