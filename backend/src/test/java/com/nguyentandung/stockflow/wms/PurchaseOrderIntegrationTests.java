package com.nguyentandung.stockflow.wms;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.nguyentandung.stockflow.wms.inventory.application.ReservationService;
import com.nguyentandung.stockflow.wms.inventory.application.StockPostingService.Command;
import java.math.BigDecimal;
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
@org.junit.jupiter.api.TestMethodOrder(org.junit.jupiter.api.MethodOrderer.OrderAnnotation.class)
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
    @org.springframework.test.context.bean.override.mockito.MockitoSpyBean
    com.nguyentandung.stockflow.wms.receiving.infrastructure.GoodsReceiptStore receiptStore;
    @Autowired com.nguyentandung.stockflow.wms.inventory.application.StockPostingService stockPosting;
    @Autowired ReservationService reservations;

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
        return afterWriter(change, waitingSql, operation, false);
    }

    private int afterWriter(Runnable change, String waitingSql, Callable<Integer> operation,
                            boolean rollback) throws Exception {
        try (var worker = Executors.newSingleThreadExecutor()) {
            var pending = transactions.execute(tx -> {
                change.run();
                var request = worker.submit(operation);
                long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
                while (System.nanoTime() < deadline) {
                    jdbc.execute("select pg_stat_clear_snapshot()");
                    boolean waiting = Boolean.TRUE.equals(jdbc.queryForObject("""
                            select exists(select 1 from pg_stat_activity where pid <> pg_backend_pid()
                                and datname=current_database() and wait_event_type='Lock' and query ilike ?
                                and pg_backend_pid() = any(pg_blocking_pids(pid)))
                            """, Boolean.class, waitingSql));
                    if (waiting) {
                        if (rollback) {
                            tx.setRollbackOnly();
                        }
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
    void finalPurchasingJourneyReconcilesAuthenticatedInventoryReads() throws Exception {
        jdbc.update("update products set track_batch=true where id=?", product);
        var draft = call(post(PATH), admin, Map.of("warehouseId", warehouse, "supplierId", supplier,
                "lines", List.of(line(unit, 5, 120))), 201);
        long order = orderId(draft);
        assertState(call(patch(PATH + "/{id}", order), admin, Map.of("version", 0, "note", "Reviewed"), 200),
                "DRAFT", 1);
        transition(order, "submit", 1, 200);
        transition(order, "approve", 2, 200);
        long batch = register("Final integrated lot", null);
        long location = location(warehouse);
        long first = readyReceipt(draft, receiptLine(sourceLine(draft), location, batch, unit, 2));
        long second = readyReceipt(draft, receiptLine(sourceLine(draft), location, batch, unit, 3));
        UUID key = UUID.randomUUID();
        var original = postReceipt(first, key, 2, admin, 200);
        assertThat(fulfillment(order, admin, 200).path("fulfillmentStatus").asText()).isEqualTo("PARTIAL");
        postReceipt(second, UUID.randomUUID(), 2, admin, 200);
        assertThat(postReceipt(first, key, 2, admin, 200)).isEqualTo(original);
        var result = fulfillment(order, admin, 200);
        assertThat(result.path("fulfillmentStatus").asText()).isEqualTo("FULL");
        assertThat(result.path("trace").path("totalElements").asInt()).isEqualTo(2);
        assertThat(result.path("financial").path("verifiedAcquisitionValue").decimalValue())
                .isEqualByComparingTo("600");
        for (String route : List.of("balances", "availability", "movements", "valuations")) {
            var page = call(get("/api/v1/inventory/" + route).param("warehouseId", Long.toString(warehouse))
                    .param("productId", Long.toString(product)), admin, null, 200);
            assertThat(page.path("content").size()).isEqualTo(route.equals("movements") ? 2 : 1);
        }
        assertPool("5", "600");
        assertThat(jdbc.queryForObject("""
                select count(*) from goods_receipts r join goods_receipt_posting_operations op on op.receipt_id=r.id
                where r.purchase_order_id=? and r.status='COMPLETED'
                """, Long.class, order)).isEqualTo(2);
        assertThat(receiptAudit(first) + receiptAudit(second)).isEqualTo(2);
    }

    @Test
    void measuresMultiLinePostingAndSharedPoolPairsThroughMockMvc() throws Exception {
        long location = location(warehouse);
        var order = ordered(unit, 10_000, 120);
        long source = sourceLine(order);
        var split = receiptLine(source, location, null, unit, 1);
        var sequential = new java.util.ArrayList<Long>();
        var paired = new java.util.ArrayList<Long>();
        for (int sample = 0; sample < 25; sample++) {
            long receipt = readyReceipt(order, split, split, split, split);
            UUID key = UUID.randomUUID();
            long started = System.nanoTime();
            assertThat(postStatus(receipt, key)).isEqualTo(200);
            if (sample >= 5) {
                sequential.add(System.nanoTime() - started);
            }
        }
        for (int sample = 0; sample < 15; sample++) {
            long first = readyReceipt(order, split, split, split, split);
            long second = readyReceipt(order, split, split, split, split);
            UUID firstKey = UUID.randomUUID();
            UUID secondKey = UUID.randomUUID();
            long started = System.nanoTime();
            assertThat(race(() -> postStatus(first, firstKey), () -> postStatus(second, secondKey)))
                    .containsExactly(200, 200);
            if (sample >= 5) {
                paired.add(System.nanoTime() - started);
            }
        }
        assertPool("220", "26400");
        assertThat(jdbc.queryForObject("""
                select count(*) from goods_receipt_posting_operations op
                join goods_receipts r on r.id=op.receipt_id where r.purchase_order_id=?
                """, Long.class, orderId(order))).isEqualTo(55);
        reportPostingTimings("single four-line request", sequential);
        reportPostingTimings("shared pool concurrent pair wall time", paired);
    }

    private static void reportPostingTimings(String workload, List<Long> samples) {
        var sorted = samples.stream().sorted().toList();
        int half = sorted.size() / 2;
        double median = (sorted.get((sorted.size() - 1) / 2) + sorted.get(half)) / 2_000_000.0;
        double p95 = sorted.get((int) Math.ceil(sorted.size() * .95) - 1) / 1_000_000.0;
        System.out.printf(java.util.Locale.ROOT,
                "Phase 78 MockMvc %s: warmup=5 samples=%d median_ms=%.3f p95_ms=%.3f errors=0%n",
                workload, sorted.size(), median, p95);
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

    @org.junit.jupiter.api.Order(1)
    @org.springframework.test.annotation.DirtiesContext(
            methodMode = org.springframework.test.annotation.DirtiesContext.MethodMode.AFTER_METHOD)
    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {false, true})
    void disjointFirstReceiptsContendOnUncommittedCurrency(boolean rollback) throws Exception {
        assertThat(jdbc.queryForObject("select count(*) from inventory_valuation_currency", Long.class)).isZero();
        var firstOrder = ordered(unit, 2, 120);
        long first = ready(firstOrder, location(warehouse), unit, 2);
        long firstWarehouse = warehouse;
        warehouse = id("insert into warehouses(code,name) values (?, 'Other') returning id", code());
        product = id("insert into products(sku,name,base_unit_id) values (?, 'Other', ?) returning id", code(), unit);
        var secondOrder = ordered(unit, 3, 180);
        long second = ready(secondOrder, location(warehouse), unit, 3);
        UUID firstKey = UUID.randomUUID();
        UUID secondKey = UUID.randomUUID();

        assertThat(afterWriter(() -> assertPostingStatus(first, firstKey),
                "%insert into inventory_valuation_currency%on conflict%", () -> postStatus(second, secondKey), rollback))
                .isEqualTo(200);

        assertThat(jdbc.queryForObject("select currency from inventory_valuation_currency", String.class)).isEqualTo("VND");
        assertThat(jdbc.queryForObject("select count(*) from stock_balances where warehouse_id=?", Long.class,
                firstWarehouse)).isEqualTo(rollback ? 0 : 1);
        assertThat(jdbc.queryForObject("select count(*) from inventory_valuations where warehouse_id=?", Long.class,
                firstWarehouse)).isEqualTo(rollback ? 0 : 1);
        assertThat(receiptAudit(first)).isEqualTo(rollback ? 0 : 1);
        assertThat(receiptAudit(second)).isEqualTo(1);
        assertPool("3", "540");
        assertThat(fulfillment(orderId(firstOrder), admin, 200).path("fulfillmentStatus").asText())
                .isEqualTo(rollback ? "UNRECEIVED" : "FULL");
        postReceipt(first, firstKey, 2, admin, 200);
        assertThat(jdbc.queryForObject("select count(*) from inventory_valuation_currency", Long.class)).isEqualTo(1);
    }

    @Test
    void firstBalanceAndPoolAreSharedByWaitingPurchaseOrdersAtDifferentCosts() throws Exception {
        long location = location(warehouse);
        var a = ordered(unit, 2, 100);
        var b = ordered(unit, 3, 200);
        long first = ready(a, location, unit, 2);
        long second = ready(b, location, unit, 3);
        UUID firstKey = UUID.randomUUID();
        UUID secondKey = UUID.randomUUID();
        assertThat(jdbc.queryForObject("select count(*) from stock_balances where warehouse_id=?", Long.class,
                warehouse)).isZero();
        assertThat(jdbc.queryForObject("select count(*) from inventory_valuations where warehouse_id=?", Long.class,
                warehouse)).isZero();
        assertThat(afterWriter(() -> assertPostingStatus(first, firstKey),
                "%SELECT id FROM products%FOR UPDATE%", () -> postStatus(second, secondKey))).isEqualTo(200);
        assertPool("5", "800");
        assertThat(jdbc.queryForObject("select count(*) from stock_balances where warehouse_id=?", Long.class,
                warehouse)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from inventory_valuations where warehouse_id=?", Long.class,
                warehouse)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select inventory_value / physical_quantity from inventory_valuations where warehouse_id=?",
                java.math.BigDecimal.class, warehouse)).isEqualByComparingTo("160");
        assertThat(receiptAudit(first)).isEqualTo(1);
        assertThat(receiptAudit(second)).isEqualTo(1);
        assertThat(postReceipt(first, firstKey, 2, admin, 200).path("lines").get(0)
                .path("baseUnitCost").decimalValue()).isEqualByComparingTo("100");
        assertPool("5", "800");
    }

    private void assertPostingStatus(long receipt, UUID uuid) {
        try {
            assertThat(postStatus(receipt, uuid)).isEqualTo(200);
        } catch (Exception error) {
            throw new IllegalStateException(error);
        }
    }

    @Test
    void waitingIdenticalRetryPostsOnceAfterTheFirstTransactionRollsBack() throws Exception {
        var order = ordered(unit, 4, 120);
        long receipt = ready(order, location(warehouse), unit, 4);
        UUID operation = UUID.randomUUID();
        assertThat(afterWriter(() -> assertPostingStatus(receipt, operation),
                "%SELECT id FROM products%FOR UPDATE%", () -> postStatus(receipt, operation), true))
                .isEqualTo(200);
        assertPool("4", "480");
        assertThat(receiptAudit(receipt)).isEqualTo(1);
        assertThat(auditCount(orderId(order), "PURCHASE_ORDER_COMPLETED")).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from goods_receipt_posting_operations where receipt_id=?",
                Long.class, receipt)).isEqualTo(1);
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(ints = {20, 30})
    void observedPostWaitEnforcesFortyOutstandingInEitherOrder(int winnerQuantity) throws Exception {
        var order = ordered(unit, 100, 50000);
        long location = location(warehouse);
        long source = sourceLine(order);
        long opening = ready(order, location, unit, 60);
        postReceipt(opening, UUID.randomUUID(), 2, admin, 200);
        long winner = ready(order, location, unit, winnerQuantity);
        int losingQuantity = 50 - winnerQuantity;
        long loser = readyReceipt(order, receiptLine(source, location, null, unit, 10),
                receiptLine(source, location, null, unit, losingQuantity - 10));
        UUID winnerKey = UUID.randomUUID();
        assertThat(afterWriter(() -> assertPostingStatus(winner, winnerKey),
                "%SELECT id FROM products%FOR UPDATE%", () -> postStatus(loser, UUID.randomUUID())))
                .isEqualTo(409);
        int total = 60 + winnerQuantity;
        assertPool(Integer.toString(total), Long.toString(total * 50000L));
        var detail = fulfillment(orderId(order), admin, 200);
        assertThat(detail.path("fulfillmentStatus").asText()).isEqualTo("PARTIAL");
        assertThat(detail.path("lines").get(0).path("outstandingBaseQuantity").asInt()).isEqualTo(100 - total);
        var rejected = call(get(RECEIPTS + "/{id}", loser), admin, null, 200).path("receipt");
        assertThat(rejected.path("status").asText()).isEqualTo("CONFIRMED");
        assertThat(rejected.path("version").asInt()).isEqualTo(2);
        assertThat(receiptAudit(loser)).isZero();
        assertThat(jdbc.queryForObject("""
                select count(*) from goods_receipt_posting_operations where receipt_id in (?,?,?)
                """, Long.class, opening, winner, loser)).isEqualTo(2);
        assertThat(jdbc.queryForObject("""
                select count(*) from stock_movements m join stock_posting_evidence e on e.movement_id=m.id
                where m.ref_type='GOODS_RECEIPT' and m.ref_id in (?,?,?)
                """, Long.class, opening, winner, loser)).isEqualTo(2);
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {
            "update on purchase_orders", "insert on goods_receipt_posting_operations"
    })
    void completionAndReplayPersistenceFailuresRollBackAllEffects(String triggerTarget) throws Exception {
        var order = ordered(unit, 3, 120);
        long receipt = ready(order, location(warehouse), unit, 3);
        UUID operation = UUID.randomUUID();
        var before = businessFingerprint();
        var oldFulfillment = fulfillment(orderId(order), admin, 200);
        assertThatThrownBy(() -> transactions.executeWithoutResult(tx -> {
            jdbc.execute("""
                    create function reject_posting_stage() returns trigger language plpgsql as $$
                    begin raise exception 'isolated posting stage rejection'; end; $$
                    """);
            jdbc.execute("create trigger reject_posting_stage before " + triggerTarget
                    + " for each row execute function reject_posting_stage()");
            assertPostingStatus(receipt, operation);
        })).hasStackTraceContaining("isolated posting stage rejection");
        assertThat(businessFingerprint()).isEqualTo(before);
        assertThat(fulfillment(orderId(order), admin, 200)).isEqualTo(oldFulfillment);
        postReceipt(receipt, operation, 2, admin, 200);
        assertPool("3", "360");
    }

    @Test
    void postingAndBatchRegistrationWaitOnUnitsBeforeLockingTheProduct() throws Exception {
        jdbc.update("update products set track_batch=true where id=?", product);
        var order = ordered(unit, 1, 100);
        long batch = register("Before contention", null);
        long receipt = readyReceipt(order, receiptLine(sourceLine(order), location(warehouse), batch, unit, 1));
        UUID operation = UUID.randomUUID();
        Runnable exclusiveUnits = () -> jdbc.execute("select pg_advisory_xact_lock(941401, 2)");
        String waitingUnits = "%pg_advisory_xact_lock_shared(941401, 2)%";
        assertThat(afterWriter(() -> {
            exclusiveUnits.run();
            jdbc.queryForObject("select id from products where id=? for update", Long.class, product);
        }, waitingUnits, () -> postStatus(receipt, operation))).isEqualTo(200);
        assertThat(afterWriter(exclusiveUnits, waitingUnits, () -> {
            register("After unit wait", null);
            return 201;
        })).isEqualTo(201);
        assertPool("1", "100");
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {true, false})
    void postingAndCancellationRevalidateAfterTheWinningDocumentWrite(boolean postingWins) throws Exception {
        var order = ordered(unit, 5, 120);
        long receipt = ready(order, location(warehouse), unit, 4);
        UUID operation = UUID.randomUUID();
        Callable<Integer> cancel = () -> responseStatus(post(RECEIPTS + "/{id}/cancel", receipt),
                Map.of("version", 2, "reason", "Isolated race"));
        if (postingWins) {
            assertThat(afterWriter(() -> assertPostingStatus(receipt, operation),
                    "%SELECT id FROM warehouses%FOR UPDATE%", cancel)).isEqualTo(409);
            assertPool("4", "480");
        } else {
            assertThat(afterWriter(() -> {
                try {
                    assertThat(cancel.call()).isEqualTo(200);
                } catch (Exception error) {
                    throw new IllegalStateException(error);
                }
            }, "%SELECT id FROM warehouses%FOR UPDATE%", () -> postStatus(receipt, operation))).isEqualTo(409);
        }
        assertThat(receiptAudit(receipt)).isEqualTo(postingWins ? 1 : 0);
        var detail = call(get(RECEIPTS + "/{id}", receipt), admin, null, 200).path("receipt");
        assertThat(detail.path("status").asText()).isEqualTo(postingWins ? "COMPLETED" : "CANCELLED");
        assertThat(detail.path("version").asInt()).isEqualTo(3);
    }

    @Test
    void oppositeMultiLineOrdersContendOnSharedBalancesAcrossLocationsAndBatches() throws Exception {
        jdbc.update("update products set track_batch=true where id=?", product);
        long otherProduct = id("insert into products(sku,name,base_unit_id) values (?, 'Other', ?) returning id",
                code(), unit);
        var other = Map.of("productId", otherProduct, "orderUnitId", unit, "quantity", 1, "unitPrice", 240);
        var terms = Map.of("warehouseId", warehouse, "supplierId", supplier,
                "lines", List.of(line(unit, 1, 100), line(unit, 2, 150), line(unit, 3, 180), other));
        var a = call(post(PATH), admin, terms, 201);
        var b = call(post(PATH), admin, terms, 201);
        confirm(orderId(a));
        confirm(orderId(b));
        long firstLocation = location(warehouse);
        long secondLocation = location(warehouse);
        long firstBatch = register("Shared split A", null);
        long secondBatch = register("Shared split B", null);
        var aLines = a.path("lines");
        var bLines = b.path("lines");
        long first = readyReceipt(a,
                receiptLine(sourceLine(a), firstLocation, firstBatch, unit, 1),
                receiptLine(aLines.get(1).path("id").asLong(), firstLocation, firstBatch, unit, 2),
                receiptLine(aLines.get(2).path("id").asLong(), secondLocation, secondBatch, unit, 3),
                receiptLine(aLines.get(3).path("id").asLong(), secondLocation, null, unit, 1));
        long second = readyReceipt(b,
                receiptLine(bLines.get(3).path("id").asLong(), secondLocation, null, unit, 1),
                receiptLine(bLines.get(2).path("id").asLong(), secondLocation, secondBatch, unit, 3),
                receiptLine(bLines.get(1).path("id").asLong(), firstLocation, firstBatch, unit, 2),
                receiptLine(sourceLine(b), firstLocation, firstBatch, unit, 1));
        UUID firstKey = UUID.randomUUID();
        UUID secondKey = UUID.randomUUID();
        assertThat(afterWriter(() -> assertPostingStatus(first, firstKey),
                "%SELECT id FROM products%FOR UPDATE%", () -> postStatus(second, secondKey))).isEqualTo(200);
        assertPool("12", "1880");
        assertThat(jdbc.queryForObject("select inventory_value from inventory_valuations where warehouse_id=? and product_id=?",
                java.math.BigDecimal.class, warehouse, otherProduct)).isEqualByComparingTo("480");
        assertThat(jdbc.queryForList("""
                select quantity_on_hand from stock_balances where warehouse_id=? and product_id=? order by location_id
                """, java.math.BigDecimal.class, warehouse, product)).allSatisfy(
                quantity -> assertThat(quantity).isEqualByComparingTo("6")).hasSize(2);
        assertThat(jdbc.queryForObject("""
                select count(*) from stock_movements m join stock_posting_evidence e on e.movement_id=m.id
                where m.ref_type='GOODS_RECEIPT' and m.ref_id in (?,?)
                """, Long.class, first, second)).isEqualTo(8);
        assertState(call(get(PATH + "/{id}", orderId(a)), admin, null, 200), "COMPLETED", 3);
        assertState(call(get(PATH + "/{id}", orderId(b)), admin, null, 200), "COMPLETED", 3);
    }

    @Test
    void purchasingReceiptAndReservationConsumptionUseTheCommittedSharedPool() throws Exception {
        long location = location(warehouse);
        var opening = ordered(unit, 100, 50000);
        postReceipt(ready(opening, location, unit, 100), UUID.randomUUID(), 2, admin, 200);
        var order = ordered(unit, 50, 60000);
        long receipt = ready(order, location, unit, 50);
        long customer = id("insert into customers(code,name) values (?, 'Customer') returning id", code());
        long sale = id("insert into sales_orders(code,customer_id) values (?,?) returning id", code(), customer);
        long saleLine = id("""
                insert into sales_order_items(sales_order_id,product_id,quantity,unit_price)
                values (?,?,100,0) returning id
                """, sale, product);
        jdbc.update("update sales_orders set status='PENDING_APPROVAL' where id=?", sale);
        jdbc.update("update sales_orders set status='CONFIRMED' where id=?", sale);
        long balance = jdbc.queryForObject("select id from stock_balances where warehouse_id=? and product_id=?",
                Long.class, warehouse, product);
        var owner = new ReservationService.Owner(warehouse, balance, sale, saleLine);
        BigDecimal reserved = new BigDecimal("30");
        var allocation = asInventoryActor(() -> reservations.create(
                new ReservationService.Create(UUID.randomUUID(), owner, reserved)));
        long issue = id("""
                insert into goods_issues(code,warehouse_id,customer_id,sales_order_id) values (?,?,?,?) returning id
                """, code(), warehouse, customer, sale);
        long issueLine = id("""
                insert into goods_issue_items(goods_issue_id,warehouse_id,location_id,product_id,
                    sales_order_id,sales_order_item_id,quantity,unit_cost) values (?,?,?,?,?,?,30,0) returning id
                """, issue, warehouse, location, product, sale, saleLine);
        jdbc.update("update goods_issues set status='PENDING_APPROVAL' where id=?", issue);
        jdbc.update("update goods_issues set status='CONFIRMED' where id=?", issue);
        var issueCommand = new Command(warehouse, issue, issueLine, unit, reserved);
        var consume = new ReservationService.Transition(UUID.randomUUID(), owner, allocation.reservationId(), reserved);
        UUID receiptKey = UUID.randomUUID();

        assertThat(afterWriter(() -> assertPostingStatus(receipt, receiptKey),
                "%FROM products%FOR UPDATE%", () -> {
                    var outcome = asInventoryActor(() -> stockPosting.issueReserved(issueCommand, consume));
                    assertThat(outcome.signedQuantity()).isEqualByComparingTo("-30");
                    return 200;
                })).isEqualTo(200);
        assertPool("120", "6400000");
        assertThat(jdbc.queryForObject("select quantity_reserved from stock_balances where id=?",
                BigDecimal.class, balance)).isEqualByComparingTo("0");
        assertThat(jdbc.queryForObject("""
                select e.value_delta from stock_posting_evidence e join stock_movements m on m.id=e.movement_id
                where m.ref_type='GOODS_ISSUE' and m.ref_id=?
                """, BigDecimal.class, issue)).isEqualByComparingTo("-1600000");
        assertThat(postReceipt(receipt, receiptKey, 2, admin, 200).path("lines").get(0)
                .path("appliedValueDelta").decimalValue()).isEqualByComparingTo("3000000");
        assertPool("120", "6400000");
        assertThat(receiptAudit(receipt)).isEqualTo(1);

        var later = ordered(unit, 10, 60000);
        long beforeCreate = ready(later, location, unit, 5);
        long beforeRelease = ready(later, location, unit, 5);
        BigDecimal twenty = new BigDecimal("20");
        var create = new ReservationService.Create(UUID.randomUUID(), owner, twenty);
        UUID beforeCreateKey = UUID.randomUUID();
        UUID beforeReleaseKey = UUID.randomUUID();
        assertThat(afterWriter(() -> assertPostingStatus(beforeCreate, beforeCreateKey), "%from products%for%update%",
                () -> {
                    assertThat(asInventoryActor(() -> reservations.create(create)).quantity())
                            .isEqualByComparingTo(twenty);
                    return 200;
                })).isEqualTo(200);
        var active = asInventoryActor(() -> reservations.create(create));
        assertThat(jdbc.queryForObject("select quantity_reserved from stock_balances where id=?",
                BigDecimal.class, balance)).isEqualByComparingTo("20");
        assertPool("125", "6700000");
        var release = new ReservationService.Transition(UUID.randomUUID(), owner, active.reservationId(), twenty);
        assertThat(afterWriter(() -> assertPostingStatus(beforeRelease, beforeReleaseKey), "%from products%for%update%",
                () -> {
                    assertThat(asInventoryActor(() -> reservations.release(release)).status()).isEqualTo("RELEASED");
                    return 200;
                })).isEqualTo(200);
        assertThat(jdbc.queryForObject("select quantity_on_hand-quantity_reserved from stock_balances where id=?",
                BigDecimal.class, balance)).isEqualByComparingTo("130");
        assertPool("130", "7000000");
    }

    private <T> T asInventoryActor(java.util.function.Supplier<T> action) {
        var grants = List.of("WAREHOUSE_ACCESS_GLOBAL", "INVENTORY_RESERVE", "GOODS_ISSUE_COMPLETE", "SALES_ORDER_READ",
                "UNIT_READ", "PRODUCT_READ");
        var principal = new com.nguyentandung.stockflow.wms.auth.application.SessionPrincipal(adminId,
                UUID.randomUUID(), 0, new com.nguyentandung.stockflow.wms.auth.application.AuthorizationGrants(
                        List.of("ADMIN"), grants));
        var context = org.springframework.security.core.context.SecurityContextHolder.getContext();
        context.setAuthentication(org.springframework.security.authentication.UsernamePasswordAuthenticationToken.authenticated(
                principal, null, grants.stream().map(org.springframework.security.core.authority.SimpleGrantedAuthority::new).toList()));
        try {
            return transactions.execute(tx -> action.get());
        } finally {
            org.springframework.security.core.context.SecurityContextHolder.clearContext();
        }
    }

    @Test
    void warehouseAndLocationGuardsRecheckDependenciesAfterACompetingPost() throws Exception {
        var order = ordered(unit, 4, 120);
        long location = location(warehouse);
        long receipt = ready(order, location, unit, 4);
        var change = Map.of("version", 0, "status", "INACTIVE");
        Callable<Integer> disableWarehouse = () -> responseStatus(patch("/api/v1/warehouses/{id}/status", warehouse),
                change);
        Callable<Integer> disableLocation = () -> responseStatus(
                patch("/api/v1/warehouses/{warehouse}/locations/{id}/status", warehouse, location), change);
        var before = businessFingerprint();
        assertThat(disableWarehouse.call()).isEqualTo(409);
        assertThat(disableLocation.call()).isEqualTo(409);
        assertThat(businessFingerprint()).isEqualTo(before);
        UUID operation = UUID.randomUUID();
        assertThat(afterWriter(() -> assertPostingStatus(receipt, operation),
                "%warehouses%for%update%", disableLocation)).isEqualTo(409);
        assertThat(disableWarehouse.call()).isEqualTo(409);
        assertPool("4", "480");
        assertThat(receiptAudit(receipt)).isEqualTo(1);
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {true, false})
    void receiptCreationAndOrderCancellationRecheckTheCommittedWinner(boolean createWins) throws Exception {
        var order = ordered(unit, 4, 120);
        long orderId = orderId(order);
        var draft = receipt(orderId, receiptLine(sourceLine(order), location(warehouse), null, unit, 2));
        Callable<Integer> create = () -> responseStatus(post(RECEIPTS), draft);
        Callable<Integer> cancel = () -> responseStatus(post(PATH + "/{id}/cancel", orderId),
                Map.of("version", 2, "reason", "Isolated race"));
        Runnable holdWinner = () -> {
            try {
                assertThat((createWins ? create : cancel).call()).isEqualTo(createWins ? 201 : 200);
            } catch (Exception error) {
                throw new IllegalStateException(error);
            }
        };
        assertThat(afterWriter(holdWinner, "%SELECT id FROM warehouses%FOR UPDATE%", createWins ? cancel : create))
                .isEqualTo(409);
        assertState(call(get(PATH + "/{id}", orderId), admin, null, 200),
                createWins ? "CONFIRMED" : "CANCELLED", createWins ? 2 : 3);
        assertThat(jdbc.queryForObject("select count(*) from goods_receipts where purchase_order_id=?",
                Long.class, orderId)).isEqualTo(createWins ? 1 : 0);
    }

    @Test
    void conversionAndProductWritersWaitForPostingAndPreserveHistoricalReplay() throws Exception {
        long carton = id("insert into units(code,name) values (?, 'Carton') returning id", code());
        long conversion = id("""
                insert into unit_conversions(product_id,from_unit_id,to_unit_id,factor)
                values (?,?,?,12) returning id
                """, product, carton, unit);
        var converted = ordered(carton, 1, 120);
        long first = ready(converted, location(warehouse), carton, 1);
        UUID firstKey = UUID.randomUUID();
        assertThat(afterWriter(() -> assertPostingStatus(first, firstKey),
                "%pg_advisory_xact_lock(941401, 2)%",
                () -> responseStatus(put("/api/v1/unit-conversions/{id}", conversion),
                        Map.of("factor", 13, "version", 0)))).isEqualTo(200);
        assertThat(postReceipt(first, firstKey, 2, admin, 200).path("lines").get(0)
                .path("postedBaseQuantity").decimalValue()).isEqualByComparingTo("12");
        assertPool("12", "120");

        product = id("insert into products(sku,name,base_unit_id) values (?, 'Without conversion', ?) returning id",
                code(), unit);
        var identity = ordered(unit, 1, 120);
        long second = ready(identity, location(warehouse), unit, 1);
        UUID secondKey = UUID.randomUUID();
        assertThat(afterWriter(() -> assertPostingStatus(second, secondKey),
                "%pg_advisory_xact_lock(941401, 2)%",
                () -> responseStatus(patch("/api/v1/products/{id}/status", product),
                        Map.of("status", "INACTIVE", "version", 0)))).isEqualTo(200);
        postReceipt(second, secondKey, 2, admin, 200);
        assertPool("1", "120");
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

    @Test
    void readsCompleteFulfillmentAcrossSplitReceiptsAndBoundedTracePages() throws Exception {
        var order = ordered(unit, 10, 120);
        long location = location(warehouse);
        long source = sourceLine(order);
        long first = readyReceipt(order, receiptLine(source, location, null, unit, 2),
                receiptLine(source, location, null, unit, 3));
        long last = ready(order, location, unit, 5);
        call(post(RECEIPTS), admin, receipt(orderId(order), receiptLine(source, location, null, unit, 1)), 201);
        UUID operation = UUID.randomUUID();
        postReceipt(first, operation, 2, admin, 200);
        postReceipt(first, operation, 2, admin, 200);
        var partial = fulfillment(orderId(order), admin, 200);
        assertThat(partial.path("fulfillmentStatus").asText()).isEqualTo("PARTIAL");
        assertThat(partial.path("trace").path("size").asInt()).isEqualTo(20);
        assertThat(partial.path("lines").get(0).path("verifiedPostedBaseQuantity").decimalValue())
                .isEqualByComparingTo("5");
        assertThat(partial.path("lines").get(0).path("outstandingBaseQuantity").decimalValue())
                .isEqualByComparingTo("5");
        postReceipt(last, UUID.randomUUID(), 2, admin, 200);
        String before = fulfillment(orderId(order), admin, 200).toString();
        var firstPage = call(get(PATH + "/{id}/fulfillment", orderId(order)).param("size", "1"), admin, null, 200);
        var nextPage = call(get(PATH + "/{id}/fulfillment", orderId(order)).param("size", "1").param("page", "1"),
                admin, null, 200);
        var narrowed = call(get(PATH + "/{id}/fulfillment", orderId(order)).param("receiptId", Long.toString(last)),
                admin, null, 200);
        assertThat(firstPage.path("fulfillmentStatus").asText()).isEqualTo("FULL");
        assertThat(firstPage.path("lines").get(0).path("outstandingBaseQuantity").decimalValue()).isZero();
        assertThat(firstPage.path("trace").path("totalElements").asInt()).isEqualTo(3);
        assertThat(firstPage.path("trace").path("content").get(0).path("receiptLineId").asLong())
                .isNotEqualTo(nextPage.path("trace").path("content").get(0).path("receiptLineId").asLong());
        assertThat(narrowed.path("trace").path("totalElements").asInt()).isEqualTo(1);
        assertThat(narrowed.path("lines")).isEqualTo(firstPage.path("lines"));
        assertThat(narrowed.path("financial").path("verifiedAcquisitionValue").decimalValue())
                .isEqualByComparingTo("1200");
        call(get(PATH + "/{id}/fulfillment", orderId(order)).param("size", "101"), admin, null, 400);
        call(get(PATH + "/{id}/fulfillment", orderId(order)).param("sort", "value"), admin, null, 400);
        assertThat(fulfillment(orderId(order), admin, 200).toString()).isEqualTo(before);
        for (int i = 0; i < 5; i++) {
            fulfillment(orderId(order), admin, 200);
        }
        var timings = new java.util.ArrayList<Long>();
        for (int i = 0; i < 20; i++) {
            long started = System.nanoTime();
            fulfillment(orderId(order), admin, 200);
            timings.add(System.nanoTime() - started);
        }
        timings.sort(Long::compareTo);
        System.out.printf(java.util.Locale.ROOT,
                "FULFILLMENT_PROBE lines=1 postedLines=3 calls=20 medianMs=%.2f p95Ms=%.2f%n",
                (timings.get(9) + timings.get(10)) / 2_000_000.0, timings.get(18) / 1_000_000.0);
    }

    @Test
    void reportsHistoricalConversionAndFlagsUnsupportedLegacyWithoutInventingOutstanding() throws Exception {
        long carton = id("insert into units(code,name) values (?, 'Carton') returning id", code());
        long conversion = id("""
                insert into unit_conversions(product_id,from_unit_id,to_unit_id,factor)
                values (?,?,?,12) returning id
                """, product, carton, unit);
        var order = ordered(carton, 5, 120);
        long location = location(warehouse);
        long receipt = ready(order, location, carton, 2);
        postReceipt(receipt, UUID.randomUUID(), 2, admin, 200);
        jdbc.update("update unit_conversions set factor=24,version=version+1 where id=?", conversion);
        var historic = fulfillment(orderId(order), admin, 200);
        assertThat(historic.path("lines").get(0).path("verifiedPostedBaseQuantity").decimalValue())
                .isEqualByComparingTo("24");
        assertThat(historic.path("financial").path("verifiedAcquisitionValue").decimalValue())
                .isEqualByComparingTo("240");
        long legacy = id("""
                insert into goods_receipts(code,warehouse_id,supplier_id,purchase_order_id)
                values (?,?,?,?) returning id
                """, code(), warehouse, supplier, orderId(order));
        for (String state : List.of("PENDING_APPROVAL", "CONFIRMED", "COMPLETED")) {
            jdbc.update("update goods_receipts set status=? where id=?", state, legacy);
        }
        var unresolved = fulfillment(orderId(order), admin, 200);
        assertThat(unresolved.path("evidenceStatus").asText()).isEqualTo("UNRESOLVED_LEGACY");
        assertThat(unresolved.has("fulfillmentStatus")).isFalse();
        assertThat(unresolved.path("lines").get(0).has("outstandingBaseQuantity")).isFalse();
        assertThat(unresolved.path("lines").get(0).path("verifiedPostedBaseQuantity").decimalValue())
                .isEqualByComparingTo("24");
    }

    @Test
    void scopesFulfillmentAndSeparatesReceiptInventoryAndFinancialVisibility() throws Exception {
        var order = ordered(unit, 5, 120);
        long receipt = ready(order, location(warehouse), unit, 1);
        postReceipt(receipt, UUID.randomUUID(), 2, admin, 200);
        long viewer = account(null);
        grant(viewer, "PURCHASE_ORDER_READ");
        String token = login(viewer);
        fulfillment(orderId(order), token, 404);
        assign(viewer);
        var poOnly = fulfillment(orderId(order), token, 200);
        assertThat(poOnly.has("trace")).isFalse();
        assertThat(poOnly.has("financial")).isFalse();
        call(get(PATH + "/{id}/fulfillment", orderId(order)).param("receiptId", Long.toString(receipt)),
                token, null, 403);
        jdbc.update("delete from user_roles where user_id=?", viewer);
        grant(viewer, "PURCHASE_ORDER_READ", "GOODS_RECEIPT_READ");
        var trace = fulfillment(orderId(order), token, 200).path("trace").path("content").get(0);
        assertThat(trace.path("receiptId").asLong()).isEqualTo(receipt);
        assertThat(trace.has("movementId")).isFalse();
        assertThat(trace.has("financialEvidenceStatus")).isFalse();
        assertThat(trace.has("verifiedAppliedValue")).isFalse();
    }

    @Test
    void financialOnlyDiscrepancyCannotChangeUnprivilegedFulfillment() throws Exception {
        var order = ordered(unit, 5, 120);
        long receipt = ready(order, location(warehouse), unit, 1);
        var posting = postReceipt(receipt, UUID.randomUUID(), 2, admin, 200);
        long movement = posting.path("lines").get(0).path("movementId").asLong();
        long reader = account(null);
        grant(reader, "PURCHASE_ORDER_READ", "GOODS_RECEIPT_READ", "INVENTORY_READ");
        assign(reader);
        String token = login(reader);
        var normal = fulfillment(orderId(order), token, 200);
        transactions.executeWithoutResult(tx -> {
            // Inject inconsistent history only in this isolated PostgreSQL transaction.
            jdbc.execute("alter table stock_posting_evidence disable trigger stock_posting_evidence_append_only");
            jdbc.update("update stock_posting_evidence set value_delta=121 where movement_id=?", movement);
            try {
                assertThat(fulfillment(orderId(order), token, 200)).isEqualTo(normal);
                var report = fulfillment(orderId(order), admin, 200);
                assertThat(report.path("financial").path("evidenceStatus").asText()).isEqualTo("INCOMPLETE");
                assertThat(report.path("financial").path("verifiedAcquisitionValue").decimalValue()).isZero();
                assertThat(report.path("trace").path("content").get(0).path("financialEvidenceStatus").asText())
                        .isEqualTo("VALUE_MISMATCH");
            } catch (Exception error) {
                throw new IllegalStateException(error);
            }
            tx.setRollbackOnly();
        });
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {true, false})
    void keepsTotalsAndTraceOnTheSameSnapshotDuringAConcurrentPosting(boolean commit) throws Exception {
        var order = ordered(unit, 5, 120);
        long orderId = orderId(order);
        long receipt = ready(order, location(warehouse), unit, 5);
        var aggregateRead = new CountDownLatch(1);
        var writerCommitted = new CountDownLatch(1);
        org.mockito.Mockito.doAnswer(invocation -> {
            Object result = invocation.callRealMethod();
            assertThat(jdbc.queryForObject("show transaction_isolation", String.class)).isEqualTo("repeatable read");
            aggregateRead.countDown();
            assertThat(writerCommitted.await(12, TimeUnit.SECONDS)).isTrue();
            return result;
        }).when(receiptStore).reconcile(orderId, true);
        try (var worker = Executors.newSingleThreadExecutor()) {
            var read = worker.submit(() -> fulfillment(orderId, admin, 200));
            try {
                assertThat(aggregateRead.await(12, TimeUnit.SECONDS)).isTrue();
                UUID operation = UUID.randomUUID();
                transactions.executeWithoutResult(tx -> {
                    assertPostingStatus(receipt, operation);
                    if (!commit) {
                        tx.setRollbackOnly();
                    }
                });
            } finally {
                writerCommitted.countDown();
            }
            var old = read.get(15, TimeUnit.SECONDS);
            assertThat(old.path("fulfillmentStatus").asText()).isEqualTo("UNRECEIVED");
            assertThat(old.path("trace").path("totalElements").asInt()).isZero();
        } finally {
            org.mockito.Mockito.reset(receiptStore);
        }
        var latest = fulfillment(orderId, admin, 200);
        assertThat(latest.path("fulfillmentStatus").asText()).isEqualTo(commit ? "FULL" : "UNRECEIVED");
        assertThat(latest.path("trace").path("totalElements").asInt()).isEqualTo(commit ? 1 : 0);
    }

    private JsonNode fulfillment(long order, String token, int expected) throws Exception {
        return call(get(PATH + "/{id}/fulfillment", order), token, null, expected);
    }

    @Test
    void fractionalPurchaseDraftVersionCannotAdvanceTheOrder() throws Exception {
        long order = orderId(create());
        var before = businessFingerprint();
        call(patch(PATH + "/{id}", order), admin, Map.of("version", new java.math.BigDecimal("0.9"),
                "note", "Wrong version"), 400);
        assertThat(businessFingerprint()).isEqualTo(before);
    }

    @Test
    void allPurchasingAndInventoryRoutesRejectUnauthenticatedDisabledOrUngrantableRequestsWithoutWrites()
            throws Exception {
        var source = ordered(unit, 5, 120);
        long order = orderId(source);
        long receipt = ready(source, location(warehouse), unit, 1);
        postReceipt(receipt, UUID.randomUUID(), 2, admin, 200);
        long noGrants = account(null);
        assign(noGrants);
        String restricted = login(noGrants);
        long disabled = account("ADMIN");
        String disabledBearer = login(disabled);
        jdbc.update("update users set status='INACTIVE' where id=?", disabled);
        var before = businessFingerprint();
        var cases = securityRequests(order, receipt);
        assertThat(cases).hasSize(25);
        for (var entry : cases) {
            call(entry.request().get(), null, entry.body(), 401);
            call(entry.request().get(), "invalid.jwt", entry.body(), 401);
            call(entry.request().get(), disabledBearer, entry.body(), 401);
            call(entry.request().get(), restricted, entry.body(), 403);
        }
        assertThat(businessFingerprint()).isEqualTo(before);
    }

    private record SecurityRequest(java.util.function.Supplier<MockHttpServletRequestBuilder> request, Object body) {}

    private List<SecurityRequest> securityRequests(long order, long receipt) {
        var version = Map.of("version", 0);
        var cancel = Map.of("version", 0, "reason", "Security fixture");
        String[] reads = {PATH, PATH + "/" + order, PATH + "/" + order + "/fulfillment",
                RECEIPTS, RECEIPTS + "/" + receipt,
                "/api/v1/inventory/balances", "/api/v1/inventory/balances/1",
                "/api/v1/inventory/availability?productId=" + product, BATCHES, BATCHES + "/1",
                "/api/v1/inventory/movements", "/api/v1/inventory/movements/1", "/api/v1/inventory/valuations"};
        var requests = new java.util.ArrayList<SecurityRequest>();
        for (String path : reads) {
            requests.add(new SecurityRequest(() -> get(path), null));
        }
        requests.add(new SecurityRequest(() -> post(PATH), Map.of("warehouseId", warehouse, "supplierId", supplier)));
        requests.add(new SecurityRequest(() -> patch(PATH + "/{id}", order), version));
        requests.add(new SecurityRequest(() -> post(PATH + "/{id}/submit", order), version));
        requests.add(new SecurityRequest(() -> post(PATH + "/{id}/approve", order), version));
        requests.add(new SecurityRequest(() -> post(PATH + "/{id}/cancel", order), cancel));
        requests.add(new SecurityRequest(() -> post(RECEIPTS), Map.of("purchaseOrderId", order)));
        requests.add(new SecurityRequest(() -> patch(RECEIPTS + "/{id}", receipt), version));
        requests.add(new SecurityRequest(() -> post(RECEIPTS + "/{id}/submit", receipt), version));
        requests.add(new SecurityRequest(() -> post(RECEIPTS + "/{id}/approve", receipt), version));
        requests.add(new SecurityRequest(() -> post(RECEIPTS + "/{id}/cancel", receipt), cancel));
        requests.add(new SecurityRequest(() -> post(RECEIPTS + "/{id}/post", receipt)
                .header("Idempotency-Key", UUID.randomUUID().toString()), version));
        requests.add(new SecurityRequest(() -> post(BATCHES),
                Map.of("warehouseId", warehouse, "productId", product, "batchNumber", "Security fixture")));
        return requests;
    }

    @Test
    void crossWarehouseUuidConflictIsGenericAndReplayNeedsCurrentScopeAndGrants() throws Exception {
        var foreignOrder = ordered(unit, 5, 180);
        long foreignWarehouse = warehouse;
        long foreignReceipt = ready(foreignOrder, location(warehouse), unit, 1);
        UUID occupied = UUID.randomUUID();
        postReceipt(foreignReceipt, occupied, 2, admin, 200);
        warehouse = id("insert into warehouses(code,name) values (?, 'Other') returning id", code());
        var localOrder = ordered(unit, 5, 120);
        long localReceipt = ready(localOrder, location(warehouse), unit, 1);
        long operator = account("STOREKEEPER");
        assign(operator);
        String bearer = login(operator);
        var before = businessFingerprint();
        postReceipt(foreignReceipt, occupied, 2, bearer, 404);
        fulfillment(orderId(foreignOrder), bearer, 404);
        call(get(PATH).param("warehouseId", Long.toString(foreignWarehouse)), bearer, null, 403);
        call(get(RECEIPTS).param("warehouseId", Long.toString(foreignWarehouse)), bearer, null, 403);
        assertThat(call(get(PATH), bearer, null, 200).path("totalElements").asLong()).isEqualTo(1);
        assertThat(call(get(RECEIPTS), bearer, null, 200).path("totalElements").asLong()).isEqualTo(1);
        var response = postConflict(localReceipt, occupied, bearer);
        assertThat(response.path("message").asText()).isEqualTo("Conflict");
        assertThat(response.path("data").isNull()).isTrue();
        assertThat(businessFingerprint()).isEqualTo(before);

        UUID valid = UUID.randomUUID();
        var first = postReceipt(localReceipt, valid, 2, bearer, 200);
        assertThat(first.path("lines").get(0).has("baseUnitCost")).isFalse();
        assertThat(postConflict(localReceipt, occupied, bearer).path("message")).isEqualTo(response.path("message"));
        grant(operator, "PURCHASE_COST_READ");
        assertThat(postReceipt(localReceipt, valid, 2, bearer, 200).path("lines").get(0).has("baseUnitCost")).isTrue();
        jdbc.update("delete from role_permissions where permission_id=(select id from permissions where code='PURCHASE_COST_READ')"
                + " and role_id in (select role_id from user_roles where user_id=?)"
                + " and role_id not in (select id from roles where code in ('ADMIN','ACCOUNTANT'))", operator);
        assertThat(postReceipt(localReceipt, valid, 2, bearer, 200)).isEqualTo(first);
        var posted = businessFingerprint();
        jdbc.update("delete from user_warehouse_access where user_id=?", operator);
        postReceipt(localReceipt, valid, 2, bearer, 404);
        assign(operator);
        jdbc.update("delete from user_roles where user_id=?", operator);
        postReceipt(localReceipt, valid, 2, bearer, 403);
        assertThat(businessFingerprint()).isEqualTo(posted);
    }

    private JsonNode postConflict(long receipt, UUID operation, String bearer) throws Exception {
        var response = mvc.perform(post(RECEIPTS + "/{id}/post", receipt)
                    .header("Idempotency-Key", operation.toString()).header("Authorization", "Bearer " + bearer)
                    .contentType(MediaType.APPLICATION_JSON).content("{\"version\":2}"))
                .andExpect(status().isConflict()).andReturn().getResponse();
        return json.readTree(response.getContentAsString());
    }

    @Test
    void updateAndUnrelatedFinancialGrantsCannotChangePriceBasisOrReassignAcrossWarehouses() throws Exception {
        var draft = create();
        long order = orderId(draft);
        long line = sourceLine(draft);
        long secondWarehouse = id("insert into warehouses(code,name) values (?, 'Other') returning id", code());
        long otherSupplier = id("insert into suppliers(code,name) values (?, 'Other') returning id", code());
        long user = account(null);
        grant(user, "PURCHASE_ORDER_READ", "PURCHASE_ORDER_UPDATE", "UNIT_READ", "PRODUCT_READ",
                "INVENTORY_COST_READ", "PRODUCT_PRICE_READ");
        assign(user);
        var token = login(user);
        var list = call(get(PATH), token, null, 200);
        assertThat(list.path("content").get(0).has("currency")).isFalse();
        assertThat(call(get(PATH + "/{id}", order), token, null, 200).path("lines").get(0).has("unitPrice")).isFalse();
        var before = businessFingerprint();
        call(patch(PATH + "/{id}", order), token, Map.of("version", 0, "warehouseId", secondWarehouse), 403);
        call(patch(PATH + "/{id}", order), token, Map.of("version", 0, "supplierId", otherSupplier), 403);
        for (var term : List.of("productId", "orderUnitId", "unitPrice")) {
            call(patch(PATH + "/{id}", order), token, Map.of("version", 0, "lines",
                    List.of(Map.of("id", line, term, 1))), 403);
        }
        call(patch(PATH + "/{id}", order), token, Map.of("version", 0, "lines",
                List.of(Map.of("id", line, "conversionFactor", 99))), 400);
        assertThat(businessFingerprint()).isEqualTo(before);
        var edited = call(patch(PATH + "/{id}", order), token, Map.of("version", 0, "lines",
                List.of(Map.of("id", line, "quantity", 6))), 200);
        assertThat(edited.path("lines").get(0).path("quantity").decimalValue()).isEqualByComparingTo("6");
        assertThat(edited.path("lines").get(0).has("unitPrice")).isFalse();
        assertThat(call(get(PATH + "/{id}", order), admin, null, 200).path("lines").get(0).path("unitPrice").decimalValue())
                .isEqualByComparingTo("120");
    }

    private List<String> businessFingerprint() {
        return java.util.stream.Stream.of("batches", "stock_balances", "stock_movements", "stock_reservations",
                "inventory_valuations", "stock_posting_evidence", "inventory_valuation_currency",
                "stock_reservation_operations", "purchase_orders", "purchase_order_items", "goods_receipts",
                "goods_receipt_items", "document_sequences", "goods_receipt_posting_operations", "audit_logs")
                .map(table -> jdbc.queryForObject("select md5(coalesce(string_agg(row_text,'' order by row_text),'')) "
                        + "from (select to_jsonb(t)::text row_text from " + table + " t) s", String.class))
                .toList();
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
