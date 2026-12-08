package com.nguyentandung.stockflow.wms;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import com.nguyentandung.stockflow.wms.issuing.infrastructure.GoodsIssuePostingStore;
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
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest(properties = {"spring.application.name=stockflow-sales-tests", "stockflow.auth.login-per-minute=100"})
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class SalesOrderIntegrationTests {
    private static final String PATH = "/api/v1/sales-orders";
    private static final String FIXTURE_PASSWORD = "isolated-sales-fixture";

    @Autowired com.nguyentandung.stockflow.wms.system.infrastructure.OperationalAuditStore operationalAudit;
    @Autowired com.nguyentandung.stockflow.wms.stocktaking.infrastructure.StocktakingInvestigationStore investigationStore;
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired JsonMapper json;
    @Autowired PasswordEncoder passwords;
    @Autowired PostgreSQLContainer postgres;
    @Autowired org.springframework.transaction.support.TransactionTemplate transactions;
    @org.springframework.test.context.bean.override.mockito.MockitoSpyBean
    GoodsIssuePostingStore fulfillmentPosting;

    private String admin;
    private String loginAddress;
    private long warehouse;
    private long customer;
    private long unit;
    private long product;

    @BeforeEach
    void fixtures() throws Exception {
        warehouse = id("insert into warehouses(code,name) values (?, 'Warehouse') returning id", code());
        loginAddress = "2001:db8::" + Long.toHexString(warehouse);
        admin = login(account("ADMIN"));
        customer = id("insert into customers(code,name) values (?, 'Customer') returning id", code());
        unit = id("insert into units(code,name) values (?, 'Each') returning id", code());
        product = id("insert into products(sku,name,base_unit_id) values (?, 'Product', ?) returning id", code(), unit);
    }

    @Test
    void task8AdmissionUsesEffectiveGrantsForEverySystemRoleAndEveryRoute() throws Exception {
        long order = confirmedOrder(20);
        long owner = account("ADMIN");
        long reservation = allocate(order, firstLine(order), valuedBalance(), 20, UUID.randomUUID(), 200)
                .at("/reservation/id").asLong();
        long issue = approvedIssue(order, owner, login(owner), List.of(reservation), List.of(20));
        long missing = Long.MAX_VALUE;
        String sales = PATH + "/" + missing;
        String issues = "/api/v1/goods-issues";
        String issuePath = issues + "/" + missing;
        var version = Map.of("version", 0);
        var cancellation = Map.of("version", 0, "reason", "Authorization verification");
        var key = UUID.randomUUID().toString();
        var readSales = Set.of("ADMIN", "WAREHOUSE_MANAGER", "STOREKEEPER", "ACCOUNTANT");
        var allocator = Set.of("ADMIN", "WAREHOUSE_MANAGER", "STOREKEEPER");
        var readIssue = Set.of("ADMIN", "WAREHOUSE_MANAGER", "STOREKEEPER", "WAREHOUSE_STAFF", "ACCOUNTANT");
        var prepare = Set.of("ADMIN", "WAREHOUSE_MANAGER", "STOREKEEPER", "WAREHOUSE_STAFF");
        var approveIssue = Set.of("ADMIN", "WAREHOUSE_MANAGER");
        var adminOnly = Set.of("ADMIN");
        record Probe(java.util.function.Supplier<MockHttpServletRequestBuilder> request, Object body,
                     Set<String> admittedRoles, int admittedStatus) {}
        var probes = List.of(
                new Probe(() -> get(PATH), null, readSales, 200),
                new Probe(() -> get(PATH + "/" + order), null, readSales, 200),
                new Probe(() -> post(PATH), Map.of("warehouseId", warehouse, "customerId", missing), adminOnly, 422),
                new Probe(() -> patch(sales), version, adminOnly, 404),
                new Probe(() -> post(sales + "/submit"), version, adminOnly, 404),
                new Probe(() -> post(sales + "/approve"), version, adminOnly, 404),
                new Probe(() -> post(sales + "/cancel"), cancellation, adminOnly, 404),
                new Probe(() -> get(PATH + "/" + order + "/reservations"), null, allocator, 200),
                new Probe(() -> post(sales + "/reservations").header("Idempotency-Key", key),
                        Map.of("salesOrderLineId", 1, "balanceId", 1, "baseQuantity", 1), allocator, 404),
                new Probe(() -> post(sales + "/reservations/1/release").header("Idempotency-Key", key),
                        null, allocator, 404),
                new Probe(() -> post(sales + "/reservations/1/preselection"), Map.of("recipientUserId", owner),
                        allocator, 404),
                new Probe(() -> get(issues), null, readIssue, 200),
                new Probe(() -> get(issues + "/" + issue), null, readIssue, 200),
                new Probe(() -> post(issues), Map.of("salesOrderId", missing), prepare, 404),
                new Probe(() -> patch(issuePath), version, prepare, 404),
                new Probe(() -> post(issuePath + "/submit"), version, prepare, 404),
                new Probe(() -> post(issuePath + "/approve"), version, approveIssue, 404),
                new Probe(() -> post(issuePath + "/cancel"), cancellation, prepare, 404),
                new Probe(() -> post(issuePath + "/post").header("Idempotency-Key", key), version, allocator, 404),
                new Probe(() -> get(PATH + "/" + order + "/fulfillment"), null, readSales, 200));
        var tables = List.of("sales_orders", "sales_order_items", "goods_issues", "goods_issue_items",
                "goods_issue_posting_operations", "goods_receipt_posting_operations", "document_sequences");
        var before = fingerprints(tables);
        var beforeInventory = inventory();
        long businessAudit = task8AuditCount();
        for (var probe : probes) {
            call(probe.request().get(), null, probe.body(), 401);
        }
        for (String role : List.of("ADMIN", "WAREHOUSE_MANAGER", "STOREKEEPER", "WAREHOUSE_STAFF", "ACCOUNTANT", "VIEWER")) {
            long user = account(role);
            if (!role.equals("ADMIN")) {
                jdbc.update("insert into user_warehouse_access(user_id,warehouse_id,assigned_by) values (?,?,?)",
                        user, warehouse, owner);
            }
            String token = login(user);
            for (var probe : probes) {
                call(probe.request().get(), token, probe.body(), probe.admittedRoles().contains(role)
                        ? probe.admittedStatus() : 403);
            }
            if (readSales.contains(role)) {
                boolean financial = role.equals("ADMIN") || role.equals("ACCOUNTANT");
                var fulfillment = call(get(PATH + "/" + order + "/fulfillment"), token, null, 200);
                assertThat(fulfillment.at("/lines/0").has("commercial")).isEqualTo(financial);
                assertThat(fulfillment.at("/lines/0").has("issueCost")).isEqualTo(financial);
            }
        }
        assertThat(fingerprints(tables)).isEqualTo(before);
        assertThat(inventory()).isEqualTo(beforeInventory);
        assertThat(task8AuditCount()).isEqualTo(businessAudit);
    }

    private static final String COUNTS = "/api/v1/stocktaking-sessions";

    @Test
    void stocktakingRecordsExplicitZeroAndLeavesOmittedCoordinatesUncounted() throws Exception {
        long location = balanceLocation(valuedBalance());
        long discovered = location();
        var coordinate = Map.of("locationId", location, "productId", product);
        var opening = Map.of("warehouseId", warehouse, "mode", "TARGETED", "coordinates", List.of(coordinate));
        call(post(COUNTS), admin, Map.of("warehouseId", warehouse, "mode", "TARGETED",
                "coordinates", List.of(coordinate, coordinate)), 400);
        var before = inventory();
        String path = COUNTS + "/" + call(post(COUNTS), admin, opening, 201).path("id").asLong();
        call(post(path + "/coordinates"), admin,
                Map.of("version", 0, "coordinate", Map.of("locationId", discovered, "productId", product),
                        "reason", "Found stock at verified location"), 200);
        var detail = call(get(path), admin, null, 200);
        long first = detail.at("/coordinates/0/id").asLong();
        long second = detail.at("/coordinates/1/id").asLong();
        assertThat(detail.at("/coordinates/1/status").asText()).isEqualTo("UNCOUNTED");
        assertThat(detail.at("/coordinates/1/observedQuantity").isNull()).isTrue();
        call(post(path + "/coordinates/" + first + "/open"), admin, Map.of("version", 1), 200);
        var blind = call(get(path), admin, null, 200);
        assertThat(blind.at("/coordinates/0").has("expectedQuantity")).isFalse();
        assertThat(call(get(path).param("showExpected", "true"), admin, null, 200)
                .at("/coordinates/0/expectedQuantity").decimalValue()).isEqualByComparingTo("100");
        String observe = path + "/coordinates/" + first + "/observe";
        call(post(observe), admin, Map.of("version", 1, "quantity", 0, "evidence", "Count sheet A"), 409);
        call(post(observe), admin, Map.of("version", 2, "quantity", -1, "evidence", "Count sheet A"), 400);
        call(post(observe), admin, Map.of("version", 2, "quantity", "0", "evidence", "Count sheet A"), 400);
        call(post(observe), admin, Map.of("version", new BigDecimal("2.0"), "quantity", 0, "evidence", "Count sheet A"), 400);
        call(post(observe), admin, Map.of("version", 2, "quantity", 0, "evidence", "Count sheet A"), 200);
        assertThat(call(get(path), admin, null, 200).at("/coordinates/0/observedQuantity").decimalValue().signum()).isZero();
        assertThatThrownBy(() -> jdbc.update("update stocktaking_coordinates set observed_quantity=1 where id=?", first))
                .hasStackTraceContaining("Invalid stocktaking evidence transition");
        call(post(path + "/coordinates/" + second + "/open"), admin, Map.of("version", 3), 200);
        assertThat(call(get(path).param("showExpected", "true"), admin, null, 200)
                .at("/coordinates/1/expectedQuantity").decimalValue().signum()).isZero();
        assertThat(inventory()).isEqualTo(before);
    }

    @Test
    void stocktakingRejectsNetZeroInterventionsAndFirstBalanceCreation() throws Exception {
        long existing = balanceLocation(valuedBalance());
        long discovered = location();
        String path = COUNTS + "/" + call(post(COUNTS), admin, Map.of("warehouseId", warehouse, "mode", "FULL"), 201)
                .path("id").asLong();
        long existingId = call(get(path), admin, null, 200).at("/coordinates/0/id").asLong();
        call(post(path + "/coordinates"), admin, Map.of("version", 0, "coordinate",
                Map.of("locationId", discovered, "productId", product), "reason", "Found stock"), 200);
        long discoveredId = call(get(path), admin, null, 200).at("/coordinates/1/id").asLong();
        call(post(path + "/coordinates/" + existingId + "/open"), admin, Map.of("version", 1), 200);
        call(post(path + "/coordinates/" + discoveredId + "/open"), admin, Map.of("version", 2), 200);
        long posting = confirmedAdjustment(List.of(adjustmentPostingLine(existing, 1, "50000"),
                adjustmentPostingLine(existing, 1, null), adjustmentPostingLine(discovered, 1, "50000")));
        postAdjustment(posting, UUID.randomUUID(), admin, 2, 200);
        var after = call(get(path), admin, null, 200);
        for (int i = 0; i < 2; i++) {
            assertThat(after.at("/coordinates/" + i + "/status").asText()).isEqualTo("STALE");
        }
        call(post(path + "/coordinates/" + existingId + "/observe"), admin,
                Map.of("version", 3, "quantity", 100, "evidence", "Stale sheet"), 409);
        assertThat(call(get(path), admin, null, 200).at("/session/version").asLong()).isEqualTo(3);
    }

    @Test
    void stocktakingEnforcesAllSeededRolesAndRechecksRevokedScope() throws Exception {
        long location = balanceLocation(valuedBalance());
        var body = Map.of("warehouseId", warehouse, "mode", "FULL");
        String path = COUNTS + "/" + call(post(COUNTS), admin, body, 201).path("id").asLong();
        long coordinate = call(get(path), admin, null, 200).at("/coordinates/0/id").asLong();
        String open = path + "/coordinates/" + coordinate + "/open";
        String observe = path + "/coordinates/" + coordinate + "/observe";
        var terms = Map.of("version", 99, "quantity", 1, "evidence", "Count sheet");
        var extension = Map.of("version", 99, "coordinate", Map.of("locationId", location, "productId", product),
                "reason", "Verify scope");
        call(get(path), null, null, 401);
        call(post(COUNTS), null, body, 401);
        call(post(open), null, Map.of("version", 99), 401);
        call(post(observe), null, terms, 401);
        call(post(path + "/coordinates"), null, extension, 401);
        long owner = account("ADMIN");
        for (String role : List.of("ADMIN", "WAREHOUSE_MANAGER", "STOREKEEPER", "WAREHOUSE_STAFF", "ACCOUNTANT", "VIEWER")) {
            boolean reviewer = role.equals("ADMIN") || role.equals("WAREHOUSE_MANAGER");
            boolean counter = reviewer || role.equals("STOREKEEPER") || role.equals("WAREHOUSE_STAFF");
            long user = account(role);
            jdbc.update("insert into user_warehouse_access(user_id,warehouse_id,assigned_by) values (?,?,?)",
                    user, warehouse, owner);
            String token = login(user);
            call(get(path), token, null, counter ? 200 : 403);
            call(get(path).param("showExpected", "true"), token, null, reviewer ? 200 : 403);
            call(post(COUNTS), token, body, reviewer ? 201 : 403);
            call(post(path + "/coordinates"), token, extension, reviewer ? 409 : 403);
            call(post(open), token, Map.of("version", 99), counter ? 409 : 403);
            call(post(observe), token, terms, counter ? 409 : 403);
            if (counter && !role.equals("ADMIN")) {
                jdbc.update("delete from user_warehouse_access where user_id=? and warehouse_id=?", user, warehouse);
                call(get(path), token, null, 404);
                call(post(open), token, Map.of("version", 0), 404);
            }
        }
    }

    @Test
    void stocktakingRejectsMalformedBodiesAndRollsBackOnAuditFailure() throws Exception {
        for (String body : List.of(
                "{\"warehouseId\":1.0,\"mode\":\"FULL\"}",
                "{\"warehouseId\":1,\"warehouseId\":2,\"mode\":\"FULL\"}",
                "{\"warehouseId\":1,\"mode\":0}",
                "{\"warehouseId\":1,\"mode\":\"FULL\",\"expectedQuantity\":1}")) {
            mvc.perform(post(COUNTS).header("Authorization", "Bearer " + admin)
                    .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isBadRequest());
        }
        valuedBalance();
        var before = fingerprints(List.of("stocktaking_sessions", "stocktaking_coordinates"));
        var economic = inventory();
        jdbc.execute("""
                CREATE FUNCTION reject_stocktaking_audit() RETURNS trigger LANGUAGE plpgsql AS $$
                BEGIN RAISE EXCEPTION 'Injected stocktaking audit failure'; END;
                $$
                """);
        jdbc.execute("""
                CREATE TRIGGER reject_stocktaking_audit BEFORE INSERT ON audit_logs
                FOR EACH ROW WHEN (NEW.entity_type='STOCKTAKING_SESSION') EXECUTE FUNCTION reject_stocktaking_audit()
                """);
        try {
            assertThatThrownBy(
                    () -> call(post(COUNTS), admin, Map.of("warehouseId", warehouse, "mode", "FULL"), 201))
                    .hasStackTraceContaining("Injected stocktaking audit failure");
        } finally {
            jdbc.execute("DROP TRIGGER reject_stocktaking_audit ON audit_logs");
            jdbc.execute("DROP FUNCTION reject_stocktaking_audit()");
        }
        assertThat(fingerprints(List.of("stocktaking_sessions", "stocktaking_coordinates"))).isEqualTo(before);
        assertThat(inventory()).isEqualTo(economic);
    }

    @Test
    void stocktakingObservationWaitsForPostingAndRejectsTheStaleWindow() throws Exception {
        long location = balanceLocation(valuedBalance());
        String path = COUNTS + "/" + call(post(COUNTS), admin, Map.of("warehouseId", warehouse, "mode", "FULL"), 201)
                .path("id").asLong();
        long coordinate = call(get(path), admin, null, 200).at("/coordinates/0/id").asLong();
        long actor = account("WAREHOUSE_STAFF");
        jdbc.update("insert into user_warehouse_access(user_id,warehouse_id,assigned_by) values (?,?,?)",
                actor, warehouse, actor);
        String counter = login(actor);
        String linePath = path + "/coordinates/" + coordinate;
        call(post(linePath + "/open"), counter, Map.of("version", 0), 200);
        long adjustment = confirmedAdjustment(List.of(adjustmentPostingLine(location, 1, "50000")));
        try (var executor = java.util.concurrent.Executors.newSingleThreadExecutor()) {
            var waiting = transactions.execute(tx -> {
                try {
                    postAdjustment(adjustment, UUID.randomUUID(), admin, 2, 200);
                } catch (Exception error) {
                    throw new IllegalStateException(error);
                }
                var contender = executor.submit(() -> call(post(linePath + "/observe"), counter,
                        Map.of("version", 1, "quantity", 100, "evidence", "Overlapping count"), 409));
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
                throw new IllegalStateException("No observed PostgreSQL wait for the stocktaking observation");
            });
            waiting.get(15, java.util.concurrent.TimeUnit.SECONDS);
        }
        assertThat(call(get(path), counter, null, 200).at("/coordinates/0/status").asText()).isEqualTo("STALE");
    }

    @Test
    void stocktakingRechecksEntryPermissionAfterAnObservedWarehouseLockWait() throws Exception {
        valuedBalance();
        String path = COUNTS + "/" + call(post(COUNTS), admin, Map.of("warehouseId", warehouse, "mode", "FULL"), 201)
                .path("id").asLong();
        long coordinate = call(get(path), admin, null, 200).at("/coordinates/0/id").asLong();
        long actor = account("WAREHOUSE_STAFF");
        jdbc.update("insert into user_warehouse_access(user_id,warehouse_id,assigned_by) values (?,?,?)",
                actor, warehouse, actor);
        String counter = login(actor);
        String open = path + "/coordinates/" + coordinate + "/open";
        try (var executor = java.util.concurrent.Executors.newSingleThreadExecutor()) {
            var waiting = transactions.execute(tx -> {
                jdbc.queryForObject("select id from warehouses where id=? for update", Long.class, warehouse);
                var contender = executor.submit(() -> call(post(open), counter, Map.of("version", 0), 403));
                long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(8);
                while (System.nanoTime() < deadline) {
                    jdbc.execute("select pg_stat_clear_snapshot()");
                    if (Boolean.TRUE.equals(jdbc.queryForObject("""
                            select exists(select 1 from pg_stat_activity where pid <> pg_backend_pid()
                            and pg_backend_pid()=any(pg_blocking_pids(pid)) and query ilike '%from warehouses%for update%')
                            """, Boolean.class))) {
                        jdbc.update("delete from user_roles where user_id=?", actor);
                        return contender;
                    }
                    java.util.concurrent.locks.LockSupport.parkNanos(10_000_000);
                }
                throw new IllegalStateException("No observed PostgreSQL wait before revoking count entry");
            });
            waiting.get(15, java.util.concurrent.TimeUnit.SECONDS);
        }
        var detail = call(get(path), admin, null, 200);
        assertThat(detail.at("/session/version").asLong()).isZero();
        assertThat(detail.at("/coordinates/0/status").asText()).isEqualTo("UNCOUNTED");
    }

    @Test
    void countReviewRequiresIndependentCheckerAndCompleteExplicitCoverage() throws Exception {
        valuedBalance();
        long discovered = location();
        String path = startFullCount();
        var first = countCoordinate(path);
        call(post(path + "/complete"), admin, Map.of("version", 0), 409);
        call(post(path + "/coordinates"), admin, Map.of("version", 0, "coordinate",
                Map.of("locationId", discovered, "productId", product), "reason", "Verify discovered coordinate"), 200);
        observeCount(first, admin, 1, 100);
        String reviewer = login(account("ADMIN"));
        call(post(first + "/review"), admin, Map.of("version", 3), 403);
        assertThat(call(post(first + "/review"), reviewer, Map.of("version", 3), 200)
                .path("variance").decimalValue().signum()).isZero();
        countCorrection(first, "correction", reviewer, UUID.randomUUID(), Map.of("version", 4), 409);
        call(post(path + "/complete"), reviewer, Map.of("version", 4), 409);
        var rows = call(get(path), admin, null, 200).path("coordinates");
        String second = path + "/coordinates/" + rows.get(1).path("id").asLong();
        observeCount(second, reviewer, 4, 0);
        call(post(second + "/review"), reviewer, Map.of("version", 6), 403);
        String secondReviewer = login(account("ADMIN"));
        call(post(second + "/review"), secondReviewer, Map.of("version", 6), 200);
        assertThat(call(post(path + "/complete"), secondReviewer, Map.of("version", 7), 200)
                .path("status").asText()).isEqualTo("COMPLETED");
        var reported = call(get("/api/v1/reports/stocktaking").param("sessionId",path.substring(path.lastIndexOf('/')+1))
                .param("includeVariance","true"),secondReviewer,null,200).at("/rows/0");
        assertThat(reported.at("/progress/completedSessions").asLong()).isOne();
        assertThat(reported.at("/variance/zero").asLong()).isEqualTo(2);
        call(post(path + "/cancel"), admin, Map.of("version", 8, "reason", "Closed count"), 409);
    }

    @Test
    void expiredCountRecountPreservesTheHistoricalAttemptAndCancellation() throws Exception {
        long balance = valuedBalance();
        String path = startFullCount();
        String coordinate = countCoordinate(path);
        long coordinateId = Long.parseLong(coordinate.substring(coordinate.lastIndexOf('/') + 1));
        long actor = id("select created_by from stocktaking_sessions where id=(select session_id from stocktaking_coordinates where id=?)",
                coordinateId);
        jdbc.update("""
                UPDATE stocktaking_coordinates SET opened_at=clock_timestamp()-interval '6 minutes',
                    opened_by=?, expected_quantity=100, snapshot_balance_id=?, snapshot_movements=0 WHERE id=?
                """, actor, balance, coordinateId);
        var report = call(get("/api/v1/reports/stocktaking").param("sessionId",path.substring(path.lastIndexOf('/')+1)),
                admin,null,200).at("/rows/0/progress");
        assertThat(report.path("expiredUnobserved").asLong()).isOne();
        assertThat(report.path("uncounted").asLong()).isOne();
        call(post(coordinate + "/observe"), admin, Map.of("version", 0, "quantity", 100, "evidence", "Expired"), 409);
        String reviewer = login(account("ADMIN"));
        call(post(coordinate + "/review"), reviewer, Map.of("version", 0), 409);
        call(post(coordinate + "/recount"), reviewer, Map.of("version", 0, "reason", "Window expired"), 200);
        assertThat(call(get(path), admin, null, 200).at("/coordinates/0/previousCoordinateId").asLong())
                .isEqualTo(coordinateId);
        assertThat(id("select count(*) from stocktaking_coordinates where id=? and opened_at is not null", coordinateId))
                .isOne();
        assertThatThrownBy(() -> jdbc.update("delete from stocktaking_coordinates where id=?", coordinateId))
                .hasStackTraceContaining("Stocktaking evidence is retained");
        assertThat(call(post(path + "/cancel"), reviewer, Map.of("version", 1, "reason", "Count deferred"), 200)
                .path("status").asText()).isEqualTo("CANCELLED");
    }

    @Test
    void countCorrectionReplayReplacementAndPostingRejectStaleEvidence() throws Exception {
        long location = balanceLocation(valuedBalance());
        String path = startFullCount();
        String coordinate = countCoordinate(path);
        observeCount(coordinate, admin, 0, 90);
        String reviewer = login(account("ADMIN"));
        call(post(coordinate + "/review"), reviewer, Map.of("version", 2), 200);
        UUID key = UUID.randomUUID();
        var terms = Map.of("version", 3);
        var created = countCorrection(coordinate, "correction", reviewer, key, terms, 200);
        assertThat(countCorrection(coordinate, "correction", reviewer, key, terms, 200)).isEqualTo(created);
        countCorrection(coordinate, "correction", reviewer, key, Map.of("version", 4), 409);
        countCorrection(coordinate, "correction", reviewer, UUID.randomUUID(), Map.of("version", 4), 409);
        countCorrection(coordinate, "replace-correction", reviewer, UUID.randomUUID(), Map.of("version", 4), 409);
        long original = created.path("adjustmentId").asLong();
        call(patch(ADJUSTMENTS + "/" + original), reviewer,
                Map.of("version", 0, "removeLineIds", List.of(created.path("adjustmentLineId").asLong())), 409);
        call(post(path + "/cancel"), reviewer, Map.of("version", 4, "reason", "Active correction"), 409);
        call(post(ADJUSTMENTS + "/" + original + "/cancel"), reviewer, Map.of("version", 0, "reason", "Replace draft"), 200);
        long replacement = countCorrection(coordinate, "replace-correction", reviewer, UUID.randomUUID(),
                Map.of("version", 4), 200).path("adjustmentId").asLong();
        assertThat(replacement).isNotEqualTo(original);
        assertThat(id("select count(*) from stocktaking_corrections where adjustment_id=? and replaces_operation_id=?",
                replacement, key)).isOne();
        var corrections = call(get("/api/v1/reports/stocktaking")
                .param("sessionId",path.substring(path.lastIndexOf('/')+1)).param("includeCorrections","true"),
                reviewer,null,200).at("/rows/0");
        assertThat(corrections.at("/corrections/pending").asLong()).isOne();
        assertThat(corrections.at("/corrections/cancelled").asLong()).isOne();
        assertThat(corrections.at("/corrections/replaced").asLong()).isOne();
        assertThat(corrections.at("/corrections/outstanding").asLong()).isOne();
        assertThat(corrections.has("variance")).isFalse();
        assertThat(corrections.path("corrections").has("value")).isFalse();
        String selectedWarehouse = Long.toString(warehouse);
        assertThat(call(get(DASHBOARD).param("warehouseId",selectedWarehouse),reviewer,null,200)
                .path("operations").has("corrections")).isFalse();
        var dashboardCorrections = call(get(DASHBOARD).param("warehouseId",selectedWarehouse)
                .param("includeCorrections","true"),reviewer,null,200).at("/operations/corrections");
        assertThat(dashboardCorrections.path("pending")).isEqualTo(corrections.at("/corrections/pending"));
        assertThat(dashboardCorrections.at("/outstanding/value")).isEqualTo(corrections.at("/corrections/outstanding"));

        call(post(ADJUSTMENTS + "/" + replacement + "/submit"), reviewer, Map.of("version", 0), 200);
        call(post(ADJUSTMENTS + "/" + replacement + "/approve"), admin, Map.of("version", 1), 200);
        long intervening = confirmedAdjustment(List.of(adjustmentPostingLine(location, 1, "50000")));
        postAdjustment(intervening, UUID.randomUUID(), admin, 2, 200);
        var before = inventory();
        postAdjustment(replacement, UUID.randomUUID(), admin, 2, 409);
        assertThat(inventory()).isEqualTo(before);
        call(post(ADJUSTMENTS + "/" + replacement + "/cancel"), reviewer, Map.of("version", 2, "reason", "Stale"), 200);
        countCorrection(coordinate, "replace-correction", reviewer, UUID.randomUUID(), Map.of("version", 5), 409);
        call(post(coordinate + "/recount"), reviewer, Map.of("version", 5, "reason", "Movement occurred"), 200);
    }

    @Test
    void countIncreasePreservesCostAuthorityAndDraftAuditRollback() throws Exception {
        valuedBalance();
        String path = startFullCount();
        String coordinate = countCoordinate(path);
        observeCount(coordinate, admin, 0, 101);
        long manager = account("WAREHOUSE_MANAGER");
        jdbc.update("insert into user_warehouse_access(user_id,warehouse_id,assigned_by) values (?,?,?)",
                manager, warehouse, manager);
        String managerToken = login(manager);
        call(post(coordinate + "/review"), managerToken, Map.of("version", 2), 200);
        var terms = Map.of("version", 3, "positiveUnitCost", 42);
        countCorrection(coordinate, "correction", managerToken, UUID.randomUUID(), terms, 403);
        countCorrection(coordinate, "correction", admin, UUID.randomUUID(), Map.of("version", 3), 400);
        UUID key = UUID.randomUUID();
        var tables = List.of("stocktaking_corrections", "stocktaking_sessions", "stock_adjustments",
                "stock_adjustment_items", "document_sequences");
        var before = fingerprints(tables);
        jdbc.execute("""
                CREATE FUNCTION reject_count_links() RETURNS trigger LANGUAGE plpgsql AS $$
                BEGIN RAISE EXCEPTION 'Injected count link failure'; END;
                $$
                """);
        jdbc.execute("CREATE TRIGGER reject_count_links BEFORE INSERT ON stocktaking_corrections "
                + "FOR EACH ROW EXECUTE FUNCTION reject_count_links()");
        try {
            assertThatThrownBy(() -> countCorrection(coordinate, "correction", admin, key, terms, 200))
                    .hasStackTraceContaining("Injected count link failure");
        } finally {
            jdbc.execute("DROP TRIGGER reject_count_links ON stocktaking_corrections");
            jdbc.execute("DROP FUNCTION reject_count_links()");
        }
        assertThat(fingerprints(tables)).isEqualTo(before);
        var receipt = countCorrection(coordinate, "correction", admin, key, terms, 200);
        assertThat(receipt.has("positiveUnitCost")).isFalse();
        long adjustment = receipt.path("adjustmentId").asLong();
        call(post(ADJUSTMENTS + "/" + adjustment + "/submit"), admin, Map.of("version", 0), 200);
        String secondAdministrator = login(account("ADMIN"));
        call(post(ADJUSTMENTS + "/" + adjustment + "/approve"), secondAdministrator, Map.of("version", 1), 200);
        postAdjustment(adjustment, UUID.randomUUID(), secondAdministrator, 2, 200);
        assertThat(call(post(path + "/complete"), secondAdministrator, Map.of("version", 4), 200)
                .path("status").asText()).isEqualTo("COMPLETED");
    }

    @Test
    void concurrentCountCorrectionReplaysAfterAnObservedWarehouseWaitAndProtectsReservations() throws Exception {
        long balance = valuedBalance();
        long order = confirmedOrder(90);
        allocate(order, firstLine(order), balance, 90, UUID.randomUUID(), 200);
        String path = startFullCount();
        String coordinate = countCoordinate(path);
        observeCount(coordinate, admin, 0, 80);
        String reviewer = login(account("ADMIN"));
        String contender = login(account("ADMIN"));
        call(post(coordinate + "/review"), reviewer, Map.of("version", 2), 200);
        UUID key = UUID.randomUUID();
        var terms = Map.of("version", 3);
        try (var executor = java.util.concurrent.Executors.newSingleThreadExecutor()) {
            var results = transactions.execute(tx -> {
                try {
                    var receipt = countCorrection(coordinate, "correction", reviewer, key, terms, 200);
                    var future = executor.submit(() -> countCorrection(coordinate, "correction", contender, key, terms, 200));
                    long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(8);
                    while (System.nanoTime() < deadline) {
                        jdbc.execute("select pg_stat_clear_snapshot()");
                        if (Boolean.TRUE.equals(jdbc.queryForObject("""
                                select exists(select 1 from pg_stat_activity where pid <> pg_backend_pid()
                                and pg_backend_pid()=any(pg_blocking_pids(pid)) and wait_event_type='Lock')
                                """, Boolean.class))) {
                            return Map.entry(receipt, future);
                        }
                        java.util.concurrent.locks.LockSupport.parkNanos(10_000_000);
                    }
                    throw new IllegalStateException("No observed wait for duplicate count correction");
                } catch (Exception error) {
                    throw new IllegalStateException(error);
                }
            });
            assertThat(results.getValue().get(15, java.util.concurrent.TimeUnit.SECONDS)).isEqualTo(results.getKey());
            long adjustment = results.getKey().path("adjustmentId").asLong();
            call(post(ADJUSTMENTS + "/" + adjustment + "/submit"), reviewer, Map.of("version", 0), 200);
            call(post(ADJUSTMENTS + "/" + adjustment + "/approve"), admin, Map.of("version", 1), 200);
            var economic = inventory();
            postAdjustment(adjustment, UUID.randomUUID(), admin, 2, 422);
            assertThat(inventory()).isEqualTo(economic);
        }
    }

    private String startFullCount() throws Exception {
        return COUNTS + "/" + call(post(COUNTS), admin, Map.of("warehouseId", warehouse, "mode", "FULL"), 201)
                .path("id").asLong();
    }

    private String countCoordinate(String path) throws Exception {
        return path + "/coordinates/" + call(get(path), admin, null, 200).at("/coordinates/0/id").asLong();
    }

    private void observeCount(String coordinate, String token, long version, int quantity) throws Exception {
        call(post(coordinate + "/open"), token, Map.of("version", version), 200);
        call(post(coordinate + "/observe"), token,
                Map.of("version", version + 1, "quantity", quantity, "evidence", "Verified physical count"), 200);
    }

    private JsonNode countCorrection(String coordinate, String route, String token, UUID key, Object terms, int expected)
            throws Exception {
        return call(post(coordinate + "/" + route).header("Idempotency-Key", key.toString()), token, terms, expected);
    }

    private static final String OP_AUDIT = "/api/v1/operational-audit";

    @Test
    void investigationFollowsRecountReplacementAndCompletedAdjustmentEvidence() throws Exception {
        valuedBalance();
        String path = startFullCount();
        String investigation = path + "/investigation";
        String first = countCoordinate(path);
        var missing = call(get(investigation), admin, null, 200);
        assertThat(missing.path("observationOutcome").asText()).isEqualTo("INSUFFICIENT_EVIDENCE");
        call(post(first + "/open"), admin, Map.of("version", 0), 200);
        String reviewer = login(account("ADMIN"));
        call(post(first + "/recount"), reviewer, Map.of("version", 1, "reason", "Repeat count"), 200);
        long firstId = missing.at("/attempts/events/0/id").asLong();
        String latest = countCoordinate(path);
        observeCount(latest, admin, 2, 95);
        call(post(latest + "/review"), reviewer, Map.of("version", 4), 200);
        UUID original = UUID.randomUUID();
        long draft = countCorrection(latest, "correction", reviewer, original, Map.of("version", 5), 200)
                .path("adjustmentId").asLong();
        call(post(ADJUSTMENTS + "/" + draft + "/cancel"), reviewer, Map.of("version", 0, "reason", "Replacement"), 200);
        long replacement = countCorrection(latest, "replace-correction", reviewer, UUID.randomUUID(),
                Map.of("version", 6), 200).path("adjustmentId").asLong();
        call(post(ADJUSTMENTS + "/" + replacement + "/submit"), reviewer, Map.of("version", 0), 200);
        call(post(ADJUSTMENTS + "/" + replacement + "/approve"), admin, Map.of("version", 1), 200);
        postAdjustment(replacement, UUID.randomUUID(), admin, 2, 200);
        call(post(path + "/complete"), reviewer, Map.of("version", 7), 200);
        var tables = List.of("stocktaking_sessions", "stocktaking_coordinates", "stocktaking_variance_reviews",
                "stocktaking_corrections", "stocktaking_closures", "audit_logs");
        var before = fingerprints(tables);
        var economic = inventory();
        var page = call(get(investigation).param("limit", "1"), admin, null, 200);
        assertThat(page.path("observationOutcome").asText()).isEqualTo("VERIFIED");
        assertThat(page.at("/corrections/outcome").asText()).isEqualTo("VERIFIED");
        assertThat(page.at("/attempts/nextAfterId").asLong()).isEqualTo(firstId);
        assertThat(page.at("/corrections/events/0/adjustmentStatus").asText()).isEqualTo("CANCELLED");
        assertThat(page.at("/corrections/events/0/cancelledAt").isTextual()).isTrue();
        var second = call(get(investigation).param("afterAttempt", Long.toString(firstId))
                .param("afterCorrection", Long.toString(draft)).param("limit", "1")
                .param("showExpected", "true"), admin, null, 200);
        assertThat(second.at("/attempts/events/0/previousCoordinateId").asLong()).isEqualTo(firstId);
        assertThat(second.at("/attempts/events/0/variance").decimalValue()).isEqualByComparingTo("-5");
        assertThat(second.at("/corrections/events/0/replacesOperationId").asText()).isEqualTo(original.toString());
        String reconciliation = second.at("/corrections/events/0/reconciliationPath").asText();
        assertThat(call(get(reconciliation), admin, null, 200).path("reconciliationStatus").asText()).isEqualTo("VERIFIED");
        assertThat(second.at("/corrections/events/0/movementsPath").asText()).contains("sourceId=" + replacement);
        assertThat(fingerprints(tables)).isEqualTo(before);
        assertThat(inventory()).isEqualTo(economic);
    }

    @Test
    void investigationPrioritizesContradictionsAndHidesForeignCorrectionReferences() throws Exception {
        long location = balanceLocation(valuedBalance());
        String path = startFullCount();
        String investigation = path + "/investigation";
        String coordinate = countCoordinate(path);
        call(post(path + "/coordinates"), admin, Map.of("version", 0, "coordinate",
                Map.of("locationId", location(), "productId", product), "reason", "Additional coordinate"), 200);
        observeCount(coordinate, admin, 1, 90);
        String reviewer = login(account("ADMIN"));
        call(post(coordinate + "/review"), reviewer, Map.of("version", 3), 200);
        UUID key = UUID.randomUUID();
        countCorrection(coordinate, "correction", reviewer, key, Map.of("version", 4), 200);
        long other = transferWarehouse();
        long foreign = confirmedAdjustment(other, List.of(adjustmentPostingLine(transferLocation(other), 1, "50000")));
        long foreignLine = id("select id from stock_adjustment_items where stock_adjustment_id=?", foreign);
        transactions.executeWithoutResult(tx -> {
            jdbc.execute("ALTER TABLE stocktaking_corrections DISABLE TRIGGER retain_count_corrections");
            jdbc.update("update stocktaking_corrections set adjustment_id=?,adjustment_line_id=? where operation_id=?",
                    foreign, foreignLine, key);
            jdbc.execute("ALTER TABLE stocktaking_corrections ENABLE TRIGGER retain_count_corrections");
            jdbc.execute("ALTER TABLE stocktaking_variance_reviews DISABLE TRIGGER retain_count_reviews");
            jdbc.update("update stocktaking_variance_reviews set variance=3 where coordinate_id="
                    + "(select coordinate_id from stocktaking_corrections where operation_id=?)", key);
            jdbc.execute("ALTER TABLE stocktaking_variance_reviews ENABLE TRIGGER retain_count_reviews");
        });
        var evidence = call(get(investigation).param("limit", "1"), admin, null, 200);
        assertThat(evidence.path("observationOutcome").asText()).isEqualTo("DISCREPANCY");
        assertThat(evidence.at("/corrections/outcome").asText()).isEqualTo("DISCREPANCY");
        assertThat(evidence.at("/corrections/events").size()).isZero();
        assertThat(evidence.path("corrections").has("nextAfterAdjustmentId")).isFalse();
        assertThat(evidence.at("/attempts/events/0").has("expectedQuantity")).isFalse();
        assertThat(evidence.at("/attempts/events/0").has("variance")).isFalse();
        long user = account("STOREKEEPER");
        String counter = login(user);
        call(get(investigation), counter, null, 404);
        jdbc.update("insert into user_warehouse_access(user_id,warehouse_id,assigned_by) values (?,?,?)",
                user, warehouse, user);
        call(get(investigation).param("showExpected", "true"), counter, null, 403);
        jdbc.update("delete from user_warehouse_access where user_id=? and warehouse_id=?", user, warehouse);
        call(get(investigation), counter, null, 404);
        call(get(investigation).param("afterAttempt", "1.0"), admin, null, 400);
        call(get(investigation).param("limit", "1","2"), admin, null, 400);
        call(get("/api/v1/stocktaking-sessions/9223372036854775808/investigation"), admin, null, 400);
    }

    @Test
    void operationalAuditFiltersBeforePagingAndRevokesVisibilityWithCurrentGrants() throws Exception {
        long user = account("WAREHOUSE_MANAGER");
        long other = transferWarehouse();
        long inactive = transferWarehouse();
        jdbc.update("update warehouses set status='INACTIVE' where id=?", inactive);
        jdbc.update("insert into user_warehouse_access(user_id,warehouse_id,assigned_by) values (?,?,?)",
                user, warehouse, user);
        String token = login(user);
        call(get(OP_AUDIT), null, null, 401);
        call(get(OP_AUDIT), token, null, 403);
        jdbc.update("""
                insert into role_permissions(role_id,permission_id)
                select r.id,p.id from roles r, permissions p where r.code='WAREHOUSE_MANAGER' and p.code='AUDIT_READ'
                """);
        try {
            long first = insertAudit(user, "WAREHOUSE", Long.toString(warehouse), "WAREHOUSE_UPDATED");
            long second = insertAudit(user, "WAREHOUSE", Long.toString(warehouse), "WAREHOUSE_UPDATED");
            insertAudit(user, "WAREHOUSE", Long.toString(other), "WAREHOUSE_UPDATED");
            insertAudit(user, "WAREHOUSE", Long.toString(inactive), "WAREHOUSE_DEACTIVATED");
            insertAudit(user, "WAREHOUSE", "9999999999999999999", "WAREHOUSE_UPDATED");
            insertAudit(user, "WAREHOUSE", Long.toString(warehouse), "UNSAFE_CUSTOM_PAYLOAD");
            insertAudit(user, "AUTH_ACCOUNT", Long.toString(user), "AUTH_LOGIN");
            long transfer = confirmedTransfer(warehouse, other,
                    List.of(postingLine(location(), transferLocation(other), 1)));
            insertAudit(user, "STOCK_TRANSFER", Long.toString(transfer), "STOCK_TRANSFER_UPDATED");
            var before = fingerprints(List.of("audit_logs"));
            var firstPage = call(get(OP_AUDIT).param("actorId", Long.toString(user)).param("limit", "1"), token, null, 200);
            assertThat(firstPage.at("/events/0/id").asLong()).isEqualTo(second);
            assertThat(firstPage.path("nextBeforeId").asLong()).isEqualTo(second);
            assertThat(firstPage.toString()).doesNotContain("private-fixture", "beforeValues", "afterValues",
                    "unitCost", "credential", "token", "email");
            var secondPage = call(get(OP_AUDIT).param("actorId", Long.toString(user))
                    .param("beforeId", Long.toString(second)).param("limit", "1"), token, null, 200);
            assertThat(secondPage.at("/events/0/id").asLong()).isEqualTo(first);
            assertThat(secondPage.path("nextBeforeId").isNull()).isTrue();
            var bilateral = call(get(OP_AUDIT).param("entityType", "STOCK_TRANSFER")
                    .param("entityId", Long.toString(transfer)), admin, null, 200);
            assertThat(bilateral.at("/events/0/destinationWarehouseId").asLong()).isEqualTo(other);
            assertThat(call(get(OP_AUDIT).param("entityType", "STOCK_TRANSFER")
                    .param("entityId", Long.toString(transfer)), token, null, 200).path("events").size()).isZero();
            call(get(OP_AUDIT).param("warehouseId", Long.toString(other)), token, null, 403);
            call(get(OP_AUDIT).param("warehouseId", Long.toString(inactive)), admin, null, 403);
            assertThat(call(get(OP_AUDIT).param("entityType", "WAREHOUSE")
                    .param("entityId", Long.toString(warehouse)).param("action", "WAREHOUSE_UPDATED")
                    .param("warehouseId", Long.toString(warehouse)).param("from", "2000-01-01T00:00:00Z")
                    .param("to", "2099-01-01T00:00:00Z"), token, null, 200).path("events").size()).isEqualTo(2);
            call(get(OP_AUDIT).param("entityId", "01"), token, null, 400);
            call(get(OP_AUDIT).param("actorId", "1", "2"), token, null, 400);
            call(get(OP_AUDIT).param("action", "AUTH_LOGIN"), token, null, 400);
            call(get(OP_AUDIT).param("from", "2099-01-01T00:00:00Z").param("to", "2000-01-01T00:00:00Z"), token, null, 400);
            call(get(OP_AUDIT).param("afterValues", "secret"), token, null, 400);
            assertThat(fingerprints(List.of("audit_logs"))).isEqualTo(before);
        } finally {
            jdbc.update("""
                    delete from role_permissions rp using roles r, permissions p
                    where rp.role_id=r.id and rp.permission_id=p.id and r.code='WAREHOUSE_MANAGER' and p.code='AUDIT_READ'
                    """);
        }
        call(get(OP_AUDIT), token, null, 403);
        call(post("/api/v1/auth/logout"), admin, null, 200);
        call(get(OP_AUDIT), admin, null, 401);
    }

    @Test
    void investigationAndAuditUseOneReadSnapshotWhileObservationsCommit() throws Exception {
        valuedBalance();
        String path = startFullCount();
        String coordinate = countCoordinate(path);
        String investigation = path + "/investigation";
        long session = Long.parseLong(path.substring(path.lastIndexOf('/') + 1));
        String writer = login(account("ADMIN"));
        var snapshot = new org.springframework.transaction.support.TransactionTemplate(transactions.getTransactionManager());
        snapshot.setReadOnly(true);
        snapshot.setIsolationLevel(org.springframework.transaction.TransactionDefinition.ISOLATION_REPEATABLE_READ);
        try (var executor = Executors.newSingleThreadExecutor()) {
            snapshot.executeWithoutResult(tx -> {
                try {
                    var initial = call(get(investigation), admin, null, 200);
                    var auditBefore = call(get(OP_AUDIT).param("entityType", "STOCKTAKING_SESSION")
                            .param("entityId", Long.toString(session)), admin, null, 200);
                    var write = executor.submit(() -> { observeCount(coordinate, writer, 0, 100); return true; });
                    assertThat(write.get(15, TimeUnit.SECONDS)).isTrue();
                    assertThat(call(get(investigation), admin, null, 200)).isEqualTo(initial);
                    assertThat(call(get(OP_AUDIT).param("entityType", "STOCKTAKING_SESSION")
                            .param("entityId", Long.toString(session)), admin, null, 200)).isEqualTo(auditBefore);
                } catch (Exception error) {
                    throw new IllegalStateException(error);
                }
            });
        }
        assertThat(call(get(investigation), admin, null, 200).at("/attempts/events/0/observedQuantity").asInt()).isEqualTo(100);
        assertThat(call(get(OP_AUDIT).param("entityType", "STOCKTAKING_SESSION").param("entityId", Long.toString(session)),
                admin, null, 200).path("events").size()).isEqualTo(3);
    }

    @Test
    void operationalReadPlansBoundLatePagesAgainstUnrelatedHistory() throws Exception {
        long other = transferWarehouse();
        String path = startFullCount();
        long session = Long.parseLong(path.substring(path.lastIndexOf('/') + 1));
        String prefix = code();
        jdbc.update("""
                insert into locations(warehouse_id,code,name)
                select ?,? || n,'Plan fixture' from generate_series(1,600) n
                """, warehouse, prefix);
        jdbc.update("""
                insert into stocktaking_coordinates(session_id,warehouse_id,location_id,product_id,base_unit_id,added_by)
                select s.id,s.warehouse_id,l.id,?,?,s.created_by from stocktaking_sessions s
                join locations l on l.warehouse_id=s.warehouse_id where s.id=? and l.code like ?
                """, product, unit, session, prefix + "%");
        jdbc.update("""
                insert into audit_logs(action,entity_type,entity_id)
                select 'WAREHOUSE_UPDATED','WAREHOUSE',? from generate_series(1,600)
                """, Long.toString(warehouse));
        jdbc.update("""
                insert into audit_logs(action,entity_type,entity_id)
                select 'WAREHOUSE_UPDATED','WAREHOUSE',? from generate_series(1,15000)
                """, Long.toString(other));
        jdbc.execute("ANALYZE audit_logs");
        jdbc.execute("ANALYZE stocktaking_coordinates");
        long after = id("select id from stocktaking_coordinates where session_id=? order by id offset 499 limit 1", session);
        var auditPlan = operationalAudit.explain(new com.nguyentandung.stockflow.wms.system.application.OperationalAuditQuery.Filter(
                null, "WAREHOUSE_UPDATED",
                com.nguyentandung.stockflow.wms.system.application.OperationalAuditQuery.Family.WAREHOUSE,
                warehouse, warehouse, null, null, null, 20),
                List.of(com.nguyentandung.stockflow.wms.system.application.OperationalAuditQuery.Family.WAREHOUSE),
                List.of(warehouse)).getFirst();
        var countPlan = investigationStore.explainAttempts(session, after, 21).getFirst();
        for (var sample : Map.of("audit", auditPlan, "count", countPlan).entrySet()) {
            var plan = json.readTree(sample.getValue()).get(0);
            assertThat(plan.at("/Plan/Actual Rows").asInt()).isEqualTo(21);
            var indexes = new ArrayList<String>();
            collectPlanIndexes(plan.path("Plan"), indexes);
            assertThat(indexes).isNotEmpty();
            System.out.printf(java.util.Locale.ROOT,
                    "PHASE103 plan=%s fixture_target=600 unrelated_audit=15000 actual_rows=21 execution_ms=%.3f indexes=%s%n",
                    sample.getKey(), plan.path("Execution Time").asDouble(), indexes);
        }
    }

    private void collectPlanIndexes(JsonNode plan, List<String> indexes) {
        if (plan.has("Index Name")) {
            indexes.add(plan.path("Index Name").asText());
        }
        plan.path("Plans").forEach(child -> collectPlanIndexes(child, indexes));
    }

    private long insertAudit(long actor, String family, String target, String action) {
        return id("""
                insert into audit_logs(actor_id,entity_type,entity_id,action,before_values,after_values)
                values (?,?,?,?, '{"email":"private-fixture","unitCost":25}', '{"token":"private-fixture"}') returning id
                """, actor, family, target, action);
    }

    @Test
    void phase104IntegratedReceiptCountCorrectionAndAudit() throws Exception {
        long source = location();
        postPurchaseReceipt(source, 100, 50000);
        long balance = id("select id from stock_balances where warehouse_id=? and location_id=? and product_id=?",
                warehouse, source, product);
        assertThat(call(get("/api/v1/inventory/balances/{id}", balance), admin, null, 200)
                .path("availableQuantity").decimalValue()).isEqualByComparingTo("100");
        long inbound = prepareReceipt(List.of(line(unit, 10, 72000)), List.of(source), List.of(10));
        long counterId = account("STOREKEEPER");
        jdbc.update("insert into user_warehouse_access(user_id,warehouse_id,assigned_by) values (?,?,?)",
                counterId, warehouse, counterId);
        String counter = login(counterId);
        String checker = login(account("ADMIN"));

        String full = startFullCount();
        String original = countCoordinate(full);
        call(post(original + "/open"), counter, Map.of("version", 0), 200);
        assertThat(call(get(full), counter, null, 200).at("/coordinates/0").has("expectedQuantity")).isFalse();
        call(get(full).param("showExpected", "true"), counter, null, 403);
        long start = System.nanoTime();
        whileLockWaits(() -> postReceipt(inbound, UUID.randomUUID()),
                () -> call(post(original + "/observe"), counter,
                        Map.of("version", 1, "quantity", 100, "evidence", "Overlap fixture"), 409),
                "%from warehouses%for update%");
        System.out.printf(java.util.Locale.ROOT, "PHASE104 WAIT receipt-observation warehouse lock observed, pair_ms=%.3f%n",
                (System.nanoTime() - start) / 1_000_000.0);
        assertThat(call(get(full), counter, null, 200).at("/coordinates/0/status").asText()).isEqualTo("STALE");
        call(post(original + "/recount"), checker, Map.of("version", 1, "reason", "Receipt during count"), 200);
        String current = countCoordinate(full);
        observeCount(current, counter, 2, 105);
        call(post(current + "/review"), admin, Map.of("version", 4), 403);
        assertThat(call(post(current + "/review"), checker, Map.of("version", 4), 200)
                .path("variance").decimalValue()).isEqualByComparingTo("-5");

        UUID correctionKey = UUID.randomUUID();
        var correction = countCorrection(current, "correction", checker, correctionKey, Map.of("version", 5), 200);
        assertThat(countCorrection(current, "correction", checker, correctionKey, Map.of("version", 5), 200))
                .isEqualTo(correction);
        long adjustment = correction.path("adjustmentId").asLong();
        approveCountAdjustment(adjustment, checker);
        UUID postingKey = UUID.randomUUID();
        var receipt = postAdjustment(adjustment, postingKey, admin, 2, 200);
        assertThat(postAdjustment(adjustment, postingKey, admin, 2, 200)).isEqualTo(receipt);
        call(post(full + "/complete"), checker, Map.of("version", 6), 200);

        String target = phase104Targeted(source);
        String targetCoordinate = countCoordinate(target);
        observeCount(targetCoordinate, counter, 0, 105);
        assertThat(call(post(targetCoordinate + "/review"), checker, Map.of("version", 2), 200)
                .path("variance").decimalValue()).isZero();
        call(post(target + "/complete"), checker, Map.of("version", 3), 200);

        var tables = List.of("stocktaking_sessions", "stocktaking_coordinates", "stocktaking_variance_reviews",
                "stocktaking_corrections", "stocktaking_closures", "audit_logs");
        var before = fingerprints(tables);
        var economic = inventory();
        var valuation = call(get("/api/v1/inventory/valuations").param("warehouseId", Long.toString(warehouse))
                .param("productId", Long.toString(product)), admin, null, 200).at("/content/0");
        assertThat(valuation.path("physicalQuantity").decimalValue()).isEqualByComparingTo("105");
        assertThat(valuation.path("inventoryValue").decimalValue()).isEqualByComparingTo("5460000.000000000000");
        assertThat(valuation.path("averageCost").decimalValue()).isEqualByComparingTo("52000");
        var trace = call(get(full + "/investigation"), admin, null, 200);
        assertThat(trace.path("observationOutcome").asText()).isEqualTo("VERIFIED");
        assertThat(trace.at("/corrections/outcome").asText()).isEqualTo("VERIFIED");
        assertThat(trace.at("/attempts/events").size()).isEqualTo(2);
        var reconciled = call(get(trace.at("/corrections/events/0/reconciliationPath").asText()), admin, null, 200);
        assertThat(reconciled.path("reconciliationStatus").asText()).isEqualTo("VERIFIED");
        assertThat(reconciled.at("/lines/0/legs/0/financial/valueDelta").decimalValue()).isEqualByComparingTo("-260000");
        var movements = call(get(trace.at("/corrections/events/0/movementsPath").asText()), admin, null, 200);
        assertThat(movements.at("/content/0/quantity").decimalValue()).isEqualByComparingTo("-5");
        String session = full.substring(full.lastIndexOf('/') + 1);
        var audit = call(get(OP_AUDIT).param("entityType", "STOCKTAKING_SESSION").param("entityId", session),
                admin, null, 200);
        var actions = new ArrayList<String>();
        audit.path("events").forEach(event -> actions.add(event.path("action").asText()));
        assertThat(actions).contains("STOCKTAKING_RECOUNT_REQUESTED", "STOCKTAKING_CORRECTION_CREATED",
                "STOCKTAKING_COMPLETED");
        assertThat(fingerprints(tables)).isEqualTo(before);
        assertThat(inventory()).isEqualTo(economic);
        System.out.println("PHASE104 JOURNEY completed FULL and TARGETED; 105 units, value 5460000.000000000000");
    }

    @Test
    void phase104MeasuresCorrectionPostingAndOperationalReads() throws Exception {
        long source = location();
        postPurchaseReceipt(source, 100, 50000);
        String checker = login(account("ADMIN"));
        var drafts = new ArrayList<Long>();
        var postings = new ArrayList<Long>();
        var investigations = new ArrayList<Long>();
        var audits = new ArrayList<Long>();
        String lastPath = null;
        for (int sample = 0; sample < 15; sample++) {
            String path = phase104Targeted(source);
            String coordinate = countCoordinate(path);
            observeCount(coordinate, admin, 0, 99 - sample);
            call(post(coordinate + "/review"), checker, Map.of("version", 2), 200);
            UUID key = UUID.randomUUID();
            var draft = phase99Time(drafts, sample >= 3,
                    () -> countCorrection(coordinate, "correction", checker, key, Map.of("version", 3), 200));
            long id = draft.path("adjustmentId").asLong();
            approveCountAdjustment(id, checker);
            UUID postingKey = UUID.randomUUID();
            phase99Time(postings, sample >= 3, () -> postAdjustment(id, postingKey, admin, 2, 200));
            call(post(path + "/complete"), checker, Map.of("version", 4), 200);
            lastPath = path;
        }
        assertTransferPool(warehouse, "85", "4250000");
        String investigation = lastPath + "/investigation";
        for (int sample = 0; sample < 25; sample++) {
            phase99Time(investigations, sample >= 5, () -> call(get(investigation), admin, null, 200));
            phase99Time(audits, sample >= 5, () -> call(get(OP_AUDIT).param("warehouseId", Long.toString(warehouse))
                    .param("entityType", "STOCKTAKING_SESSION").param("limit", "20"), admin, null, 200));
        }
        reportPhaseTiming("PHASE104", "one-line-correction-draft", 3, drafts);
        reportPhaseTiming("PHASE104", "one-line-linked-adjustment-post", 3, postings);
        reportPhaseTiming("PHASE104", "single-attempt-investigation", 5, investigations);
        reportPhaseTiming("PHASE104", "scoped-audit-first-page", 5, audits);
    }

    private String phase104Targeted(long location) throws Exception {
        var session = call(post(COUNTS), admin, Map.of("warehouseId", warehouse, "mode", "TARGETED",
                "coordinates", List.of(Map.of("locationId", location, "productId", product))), 201);
        return COUNTS + "/" + session.path("id").asLong();
    }

    private void approveCountAdjustment(long adjustment, String maker) throws Exception {
        call(post(ADJUSTMENTS + "/" + adjustment + "/submit"), maker, Map.of("version", 0), 200);
        call(post(ADJUSTMENTS + "/" + adjustment + "/approve"), admin, Map.of("version", 1), 200);
    }

    private static final String REPORTS = "/api/v1/reports/inventory";

    @Test
    void phase118IntegratedReportingReconcilesIndependentOperationalExpectations() throws Exception {
        long source = location();
        postPurchaseReceipt(source,100,50);
        long balance = id("select id from stock_balances where location_id=? and product_id=?",source,product);
        long inbound = prepareReceipt(List.of(line(unit,20,50)),List.of(source),List.of(20));
        String home = Long.toString(warehouse);
        var snapshot = new org.springframework.transaction.support.TransactionTemplate(transactions.getTransactionManager());
        snapshot.setReadOnly(true);
        snapshot.setIsolationLevel(org.springframework.transaction.TransactionDefinition.ISOLATION_REPEATABLE_READ);
        try (var executor = Executors.newSingleThreadExecutor()) {
            snapshot.executeWithoutResult(tx -> {
                try {
                    var before = call(get(REPORTS+"/valuations").param("warehouseId",home),admin,null,200).at("/rows/0");
                    executor.submit(() -> postReceipt(inbound,UUID.randomUUID())).get(15,TimeUnit.SECONDS);
                    var during = call(get(DASHBOARD).param("warehouseId",home).param("includeFinancial","true"),admin,null,200);
                    assertThat(during.at("/inventory/value/value/amount").asText()).isEqualTo("5000.000000000000");
                    assertThat(csv(get(EXPORTS+"inventory-valuations").param("warehouseId",home),admin))
                            .contains(before.path("inventoryValue").asText());
                } catch (Exception ex) {
                    throw new IllegalStateException(ex);
                }
            });
        }
        long order = confirmedOrder(30);
        long salesLine = firstLine(order);
        long consumed = allocate(order,salesLine,balance,20,UUID.randomUUID(),200).at("/reservation/id").asLong();
        allocate(order,salesLine,balance,10,UUID.randomUUID(),200);
        long maker = account("ADMIN");
        long issue = approvedIssue(order,maker,login(maker),List.of(consumed),List.of(20));
        issuePost(issue,UUID.randomUUID(),admin,2,200);
        long other = transferWarehouse();
        long target = transferLocation(other);
        long transfer = confirmedTransfer(warehouse,other,List.of(postingLine(source,target,15)));
        postTransfer(transfer,UUID.randomUUID(),admin,2,200);
        long adjustment = confirmedAdjustment(List.of(adjustmentPostingLine(source,5,null)));
        postAdjustment(adjustment,UUID.randomUUID(),admin,2,200);

        String count = phase104Targeted(source);
        String session = count.substring(count.lastIndexOf('/')+1);
        String coordinate = countCoordinate(count);
        long counterId = account("STOREKEEPER");
        assignReportWarehouse(counterId,warehouse);
        String counter = login(counterId);
        observeCount(coordinate,counter,0,78);
        String reviewer = login(account("ADMIN"));
        assertThat(call(post(coordinate+"/review"),reviewer,Map.of("version",2),200)
                .path("variance").decimalValue()).isEqualByComparingTo("-2");
        long correction = countCorrection(coordinate,"correction",reviewer,UUID.randomUUID(),Map.of("version",3),200)
                .path("adjustmentId").asLong();
        approveCountAdjustment(correction,reviewer);
        postAdjustment(correction,UUID.randomUUID(),admin,2,200);
        call(post(count+"/complete"),reviewer,Map.of("version",4),200);

        long batchUnit = id("insert into units(code,name) values (?, 'Batch unit') returning id",code());
        long tracked = id("insert into products(sku,name,base_unit_id,track_batch) values (?, 'Batch product', ?,true) returning id",
                code(),batchUnit);
        var today = java.time.LocalDate.now(java.time.ZoneId.of("Asia/Ho_Chi_Minh"));
        long batch = id("insert into batches(product_id,batch_number,expires_on) values (?,?,?) returning id",
                tracked,code(),today.plusDays(2));
        jdbc.update("insert into stock_balances(warehouse_id,location_id,product_id,batch_id,quantity_on_hand,average_unit_cost)"
                +" values (?,?,?,?,7,20)",warehouse,source,tracked,batch);
        jdbc.update("insert into inventory_valuations(warehouse_id,product_id,physical_quantity,inventory_value,currency)"
                +" values (?,?,7,140,'VND')",warehouse,tracked);
        long viewer = account("VIEWER");
        grant(viewer,"REPORT_READ","STOCKTAKING_READ","STOCK_TRANSFER_READ");
        assignReportWarehouse(viewer,warehouse);
        String blind = login(viewer);
        var tables = List.of("stocktaking_sessions","stocktaking_coordinates","stocktaking_variance_reviews",
                "stocktaking_corrections","stocktaking_closures","audit_logs","stock_transfer_posting_operations",
                "stock_adjustment_posting_operations","goods_issue_posting_operations","goods_receipt_posting_operations");
        var before = fingerprints(tables);
        var economics = inventory();

        var stock = call(get(REPORTS+"/quantities").param("warehouseId",home).param("limit","1"),admin,null,200);
        assertThat(stock.at("/rows/0/physical").decimalValue()).isEqualByComparingTo("78");
        assertThat(stock.at("/rows/0/reserved").decimalValue()).isEqualByComparingTo("10");
        assertThat(stock.at("/rows/0/available").decimalValue()).isEqualByComparingTo("68");
        var next = call(get(REPORTS+"/quantities").param("warehouseId",home).param("cursor",stock.path("nextCursor").asText()),
                admin,null,200).at("/rows/0");
        assertThat(next.path("baseUnitId").asLong()).isEqualTo(batchUnit);
        assertThat(next.path("physical").decimalValue()).isEqualByComparingTo("7");
        var summary = call(get("/api/v1/reports/warehouses").param("warehouseId",home),admin,null,200).at("/rows/0");
        assertThat(summary.path("stockedSkuCount").asLong()).isEqualTo(2);
        assertThat(summary.has("physical")).isFalse();
        var expiry = call(get("/api/v1/reports/batches").param("warehouseId",home).param("horizonDays","2"),admin,null,200).at("/rows/0");
        assertThat(expiry.path("expiryStatus").asText()).isEqualTo("EXPIRING");
        assertThat(expiry.path("batchId").asLong()).isEqualTo(batch);
        assertThat(csv(get(EXPORTS+"batches").param("warehouseId",home).param("horizonDays","2"),admin))
                .contains("EXPIRING,false,7.000000");
        var purchasing = call(get("/api/v1/reports/purchasing").param("warehouseId",home).param("groupBy","WAREHOUSE")
                .param("includeFinancial","true"),admin,null,200).at("/rows/0");
        assertThat(purchasing.path("completedOrders").asLong()).isEqualTo(2);
        assertThat(new BigDecimal(purchasing.at("/postingValue/amount").asText())).isEqualByComparingTo("6000");
        var sale = call(get("/api/v1/reports/sales").param("warehouseId",home).param("groupBy","LINE")
                .param("includeFinancial","true"),admin,null,200).at("/rows/0");
        assertThat(sale.path("posted").decimalValue()).isEqualByComparingTo("20");
        assertThat(sale.path("outstanding").decimalValue()).isEqualByComparingTo("10");
        assertThat(sale.path("allocationCapacity").decimalValue()).isZero();
        assertThat(new BigDecimal(sale.at("/postingValue/amount").asText())).isEqualByComparingTo("1000");
        var review = call(get("/api/v1/reports/stocktaking").param("sessionId",session).param("groupBy","COORDINATE")
                .param("includeVariance","true").param("includeCorrections","true"),reviewer,null,200).at("/rows/0");
        assertThat(review.path("expectedQuantity").decimalValue()).isEqualByComparingTo("80");
        assertThat(review.path("reviewedVariance").decimalValue()).isEqualByComparingTo("-2");
        assertThat(review.at("/corrections/completed").asLong()).isOne();
        assertThat(csv(get(EXPORTS+"stocktaking").param("sessionId",session).param("groupBy","COORDINATE"),blind))
                .doesNotContain("expectedQuantity","reviewedVariance","completedCorrections");
        var dashboard = call(get(DASHBOARD).param("warehouseId",home).param("includeFinancial","true").param("horizonDays","2")
                .param("from",today.toString()).param("to",today.plusDays(1).toString()),admin,null,200);
        assertThat(dashboard.at("/inventory/value/value/amount").asText()).isEqualTo("4040.000000000000");
        assertThat(dashboard.at("/sales/partial/value").asLong()).isOne();
        assertThat(dashboard.at("/purchasing/completedInPeriod/value").asLong()).isEqualTo(2);
        assertThat(dashboard.at("/expiry/expiring").asLong()).isOne();
        assertThat(dashboard.at("/trends/buckets/0/movements/TRANSFER_OUT").asLong()).isOne();
        assertThat(csv(get(EXPORTS+"inventory-valuations").param("warehouseId",home).param("groupBy","WAREHOUSE"),admin))
                .contains("4040.000000000000");
        assertThat(csv(get(EXPORTS+"inventory-valuations").param("warehouseId",Long.toString(other)),admin))
                .contains("750.000000000000");
        call(get(DASHBOARD).param("warehouseId",Long.toString(other)),blind,null,403);
        var restricted = call(get(DASHBOARD).param("warehouseId",home).param("includeFinancial","true")
                .param("from",today.toString()).param("to",today.plusDays(1).toString()),blind,null,200);
        assertThat(restricted.path("inventory").has("value")).isFalse();
        assertThat(restricted.at("/trends/buckets/0/movements").has("TRANSFER_OUT")).isFalse();
        assertThat(inventory()).isEqualTo(economics);
        assertThat(fingerprints(tables)).isEqualTo(before);
    }


    @Test
    void phase117OrderWindowPreservesAmountAndPostingCohorts() throws Exception {
        long home = balanceLocation(valuedBalance());
        long receipt = prepareReceipt(List.of(line(unit,10,50)),List.of(home),List.of(5));
        postReceipt(receipt,UUID.randomUUID());
        long secondReceipt = prepareReceipt(List.of(line(unit,10,75)),List.of(home),List.of(1));
        String selected = Long.toString(warehouse);
        String path = "/api/v1/reports/purchasing";
        var first = call(get(path).param("warehouseId",selected).param("limit","1").param("includeFinancial","true"),
                admin,null,200);
        var second = call(get(path).param("warehouseId",selected).param("cursor",first.path("nextCursor").asText())
                .param("includeFinancial","true"),admin,null,200);
        assertThat(first.at("/rows/0/partialOrders").asLong()).isOne();
        assertThat(new BigDecimal(first.at("/rows/0/postingValue/amount").asText())).isEqualByComparingTo("250");
        assertThat(second.at("/rows/0/partialOrders").asLong()).isZero();
        assertThat(second.at("/rows/0/evidence").asText()).isEqualTo("VERIFIED");
        assertThat(csv(get(EXPORTS+"purchasing").param("warehouseId",selected),admin).lines()).hasSize(3);
        var today = java.time.LocalDate.now(java.time.ZoneId.of("Asia/Ho_Chi_Minh"));
        var posted = call(get(path).param("warehouseId",selected).param("limit","1").param("dateBasis","POSTED_AT")
                .param("from",today.toString()).param("to",today.plusDays(1).toString()),admin,null,200);
        assertThat(posted.path("rows")).hasSize(1);
        assertThat(posted.at("/rows/0/orderId")).isEqualTo(first.at("/rows/0/orderId"));
        postReceipt(secondReceipt,UUID.randomUUID());
        var grouped = call(get(path).param("warehouseId",selected).param("groupBy","WAREHOUSE"),admin,null,200);
        assertThat(grouped.at("/rows/0/partialOrders").asLong()).isEqualTo(2);
    }


    @Test
    void phase116DefaultRoleMatrixCoversEveryDetailedDashboardAndExportView() throws Exception {
        valuedBalance();
        startFullCount();
        var roles = List.of("ADMIN","WAREHOUSE_MANAGER","STOREKEEPER","WAREHOUSE_STAFF","ACCOUNTANT","VIEWER");
        var slugs = List.of("inventory-quantities","inventory-valuations","inventory-movements","purchasing","sales",
                "warehouses","batches","stocktaking");
        var detailed = List.of("inventory/quantities","inventory/valuations","inventory/movements","purchasing","sales",
                "warehouses","batches","stocktaking");
        var watched = List.of("stock_balances","stock_movements","stock_posting_evidence","stock_reservations",
                "inventory_valuations","audit_logs","purchase_orders","sales_orders","stock_transfers","stock_adjustments",
                "stocktaking_sessions","stocktaking_coordinates","stocktaking_variance_reviews","stocktaking_corrections",
                "stocktaking_closures","stock_transfer_posting_operations","stock_adjustment_posting_operations");
        var tokens = new ArrayList<String>();
        for (String role : roles) {
            long user = account(role);
            assignReportWarehouse(user,warehouse);
            tokens.add(login(user));
        }
        var before = fingerprints(watched);
        for (int i=0; i<roles.size(); i++) {
            String role = roles.get(i);
            String token = tokens.get(i);
            boolean reporting = Set.of("ADMIN","WAREHOUSE_MANAGER","ACCOUNTANT").contains(role);
            call(get(DASHBOARD).param("warehouseId",Long.toString(warehouse)),token,null,reporting ? 200 : 403);
            for (int route=0; route<slugs.size(); route++) {
                boolean allowed = reporting && !(route==1 && "WAREHOUSE_MANAGER".equals(role))
                        && !(route==7 && "ACCOUNTANT".equals(role));
                var interactive = reportAuditQuery("/api/v1/reports/"+detailed.get(route),slugs.get(route));
                var download = reportAuditQuery(EXPORTS+slugs.get(route),slugs.get(route));
                call(interactive,token,null,allowed ? 200 : 403);
                if (allowed) {
                    assertThat(csv(download,token)).startsWith("warehouseId,");
                } else {
                    mvc.perform(download.header("Authorization","Bearer "+token)).andExpect(status().isForbidden())
                            .andExpect(header().doesNotExist("Content-Disposition"));
                }
            }
        }
        assertThat(fingerprints(watched)).isEqualTo(before);
    }

    @Test
    void phase116AppliedPermissionAndRoleChangesTakeEffectWithAnExistingBearer() throws Exception {
        long balance = valuedBalance();
        String selected = Long.toString(warehouse);
        long user = account("VIEWER");
        grant(user,"REPORT_READ","INVENTORY_COST_READ","SALES_ORDER_READ","SALES_PRICE_READ");
        assignReportWarehouse(user,warehouse);
        String token = login(user);
        confirmedOrder(10);
        assertThat(csv(get(EXPORTS+"sales").param("warehouseId",selected).param("includeFinancial","true"),token))
                .contains("commercialAmount");
        assertThat(csv(get(EXPORTS+"inventory-valuations").param("warehouseId",selected),token)).contains("inventoryValue");
        jdbc.update("""
                delete from role_permissions rp using roles r,user_roles ur,permissions p
                where rp.role_id=r.id and ur.role_id=r.id and ur.user_id=?
                  and rp.permission_id=p.id and p.code in ('INVENTORY_COST_READ','SALES_PRICE_READ')
                """,user);
        call(get(EXPORTS+"sales").param("warehouseId",selected).param("includeFinancial","true"),token,null,403);
        call(get(EXPORTS+"inventory-valuations").param("warehouseId",selected),token,null,403);
        var dashboard = call(get(DASHBOARD).param("warehouseId",selected).param("includeFinancial","true"),token,null,200);
        assertThat(dashboard.path("inventory").has("value")).isFalse();
        assertThat(csv(get(EXPORTS+"sales").param("warehouseId",selected),token)).doesNotContain("commercial");
        jdbc.update("delete from user_roles where user_id=? and role_id<>(select id from roles where code='VIEWER')",user);
        call(get(REPORTS+"/quantities").param("warehouseId",selected),token,null,403);
        call(get(DASHBOARD).param("warehouseId",selected),token,null,403);
        call(get(EXPORTS+"inventory-quantities").param("warehouseId",selected),token,null,403);
        assertThat(id("select count(*) from stock_balances where id=?",balance)).isOne();
    }

    @Test
    void phase116ConcurrentScopeRevocationKeepsOnlyTheAdmittedSnapshot() throws Exception {
        valuedBalance();
        long user = account("WAREHOUSE_MANAGER");
        assignReportWarehouse(user,warehouse);
        long other = transferWarehouse();
        assignReportWarehouse(user,other);
        String token = login(user);
        String selected = Long.toString(warehouse);
        var snapshot = new org.springframework.transaction.support.TransactionTemplate(transactions.getTransactionManager());
        snapshot.setReadOnly(true);
        snapshot.setIsolationLevel(org.springframework.transaction.TransactionDefinition.ISOLATION_REPEATABLE_READ);
        try (var executor = Executors.newSingleThreadExecutor()) {
            snapshot.executeWithoutResult(tx -> {
                try {
                    String before = csv(get(EXPORTS+"inventory-quantities").param("warehouseId",selected),token);
                    executor.submit(() -> jdbc.update("delete from user_warehouse_access where user_id=? and warehouse_id=?",
                            user,warehouse)).get(10,TimeUnit.SECONDS);
                    assertThat(csv(get(EXPORTS+"inventory-quantities").param("warehouseId",selected),token)).isEqualTo(before);
                } catch (Exception ex) {
                    throw new IllegalStateException(ex);
                }
            });
        }
        call(get(EXPORTS+"inventory-quantities").param("warehouseId",selected),token,null,403);
        assertThat(call(get(REPORTS+"/quantities"),token,null,200).path("rows").isEmpty()).isTrue();
        jdbc.update("update warehouses set status='INACTIVE' where id=?",other);
        call(get(DASHBOARD).param("warehouseId",Long.toString(other)),token,null,403);
        jdbc.update("update users set status='INACTIVE' where id=?",user);
        call(get(DASHBOARD),token,null,401);
        call(get(EXPORTS+"inventory-quantities"),token,null,401);
        long stillActive = account("WAREHOUSE_MANAGER");
        assignReportWarehouse(stillActive,warehouse);
        String outstandingToken = login(stillActive);
        call(get(REPORTS+"/quantities"),outstandingToken,null,200);
        jdbc.update("update refresh_tokens set revoked_at=now() where user_id=? and revoked_at is null",stillActive);
        call(get(REPORTS+"/quantities"),outstandingToken,null,401);
        call(get(EXPORTS+"inventory-quantities"),outstandingToken,null,401);
    }

    @Test
    void phase116CursorBindsAbsentSkuSeparatelyFromLiteralNullSku() throws Exception {
        long balance = valuedBalance();
        long requestedSku = id("insert into products(sku,name,base_unit_id) values ('null','Literal SKU',?) returning id",unit);
        jdbc.update("insert into stock_balances(warehouse_id,location_id,product_id) values (?,?,?)",
                warehouse,balanceLocation(balance),requestedSku);
        String selected = Long.toString(warehouse);
        var first = call(get(REPORTS+"/quantities").param("warehouseId",selected).param("limit","1"),admin,null,200);
        String cursor = first.path("nextCursor").asText();
        assertThat(call(get(REPORTS+"/quantities").param("warehouseId",selected).param("sku","null"),admin,null,200)
                .at("/rows/0/productId").asLong()).isEqualTo(requestedSku);
        call(get(REPORTS+"/quantities").param("warehouseId",selected).param("cursor",cursor).param("sku","null"),
                admin,null,400);
        call(get(REPORTS+"/quantities").param("warehouseId",selected).param("cursor",cursor+"="),admin,null,400);
        call(get(REPORTS+"/valuations").param("warehouseId",selected).param("cursor",cursor),admin,null,400);
        call(get(EXPORTS+"inventory-quantities").param("cursor",cursor),admin,null,400);
    }

    @Test
    void phase116PartialReportGrantsHideForeignIdentifiersAndProtectedFilters() throws Exception {
        long local = balanceLocation(valuedBalance());
        long foreignWarehouse = transferWarehouse();
        long foreignLocation = transferLocation(foreignWarehouse);
        long user = account("VIEWER");
        grant(user,"REPORT_READ","SALES_ORDER_READ","STOCKTAKING_READ");
        assignReportWarehouse(user,warehouse);
        String bearer = login(user);
        assertThat(call(get(REPORTS+"/quantities").param("locationId",Long.toString(local)),bearer,null,200)
                .path("rows")).hasSize(1);
        for (String id : List.of(Long.toString(foreignLocation),Long.toString(Long.MAX_VALUE))) {
            mvc.perform(get(REPORTS+"/quantities").param("locationId",id).header("Authorization","Bearer "+bearer))
                    .andExpect(status().isNotFound()).andExpect(jsonPath("$.message").value("Report location not found"));
        }
        call(get(REPORTS+"/quantities").param("warehouseId",Long.toString(foreignWarehouse)),bearer,null,403);
        call(get("/api/v1/reports/sales").param("dateBasis","POSTED_AT").param("from","2025-01-01")
                .param("to","2025-01-02"),bearer,null,403);
        call(get("/api/v1/reports/sales").param("customerId",Long.toString(customer)),bearer,null,403);
        call(get("/api/v1/reports/purchasing"),bearer,null,403);
        call(get("/api/v1/reports/stocktaking").param("includeVariance","true"),bearer,null,403);
        call(get("/api/v1/reports/stocktaking").param("varianceStatus","NONZERO"),bearer,null,400);
        call(get(REPORTS+"/quantities").param("warehouseId",Long.toString(warehouse),Long.toString(foreignWarehouse)),
                bearer,null,400);
        call(get(REPORTS+"/quantities").param("productId","1.0"),bearer,null,400);
        call(get(REPORTS+"/movements").param("postedFrom","2000-01-02T00:00:00Z")
                .param("postedBefore","2000-01-01T00:00:00Z"),bearer,null,400);
        call(get(DASHBOARD).param("from","2000-02-30").param("to","2000-03-01"),bearer,null,400);
        var dashboard = call(get(DASHBOARD).param("includeFinancial","true").param("includeCorrections","true")
                .param("from","2000-01-01").param("to","2000-01-02"),bearer,null,200);
        assertThat(dashboard.path("inventory").has("value")).isFalse();
        assertThat(dashboard.path("operations").has("corrections")).isFalse();
        assertThat(dashboard.at("/trends/buckets/0").has("goodsIssues")).isFalse();
    }

    @Test
    void phase116FinancialOnlyDiscrepancyDoesNotChangeRedactedRowsOrTrends() throws Exception {
        long home = balanceLocation(valuedBalance());
        postPurchaseReceipt(home,5,50000);
        long movement = id("select id from stock_movements where warehouse_id=? and ref_type='GOODS_RECEIPT'",warehouse);
        long reader = account("WAREHOUSE_MANAGER");
        grant(reader,"INVENTORY_COST_READ");
        assignReportWarehouse(reader,warehouse);
        String token = login(reader);
        String selected = Long.toString(warehouse);
        var now = java.time.Instant.now().truncatedTo(java.time.temporal.ChronoUnit.SECONDS);
        var today = java.time.LocalDate.now(java.time.ZoneId.of("Asia/Ho_Chi_Minh"));
        java.util.function.Function<String,MockHttpServletRequestBuilder> query = path -> get(path)
                .param("warehouseId",selected).param("postedFrom",now.minusSeconds(300).toString())
                .param("postedBefore",now.plusSeconds(30).toString()).param("includeFinancial","true");
        java.util.function.Supplier<MockHttpServletRequestBuilder> dashboard = () -> get(DASHBOARD)
                .param("warehouseId",selected).param("from",today.toString()).param("to",today.plusDays(1).toString())
                .param("includeFinancial","true");
        var redacted = call(query.apply(REPORTS+"/movements"),token,null,200).path("rows");
        String export = csv(query.apply(EXPORTS+"inventory-movements"),token);
        var trend = call(dashboard.get(),token,null,200).at("/trends/buckets/0");
        assertThat(redacted.get(0).has("valueDelta")).isFalse();
        assertThat(export).doesNotContain("valueDelta","financialEvidence");
        assertThat(trend.has("inventoryValueChange")).isFalse();
        var original = inventory();
        transactions.executeWithoutResult(tx -> {
            jdbc.execute("alter table stock_posting_evidence disable trigger stock_posting_evidence_append_only");
            jdbc.update("update stock_posting_evidence set value_delta=-1 where movement_id=?",movement);
            try {
                assertThat(call(query.apply(REPORTS+"/movements"),token,null,200).path("rows")).isEqualTo(redacted);
                assertThat(csv(query.apply(EXPORTS+"inventory-movements"),token)).isEqualTo(export);
                assertThat(call(dashboard.get(),token,null,200).at("/trends/buckets/0")).isEqualTo(trend);
                var permitted = call(query.apply(REPORTS+"/movements"),admin,null,200).at("/rows/0");
                assertThat(permitted.path("evidence").asText()).isEqualTo("VERIFIED");
                assertThat(permitted.path("financialEvidence").asText()).isEqualTo("DISCREPANCY");
                assertThat(permitted.has("valueDelta")).isFalse();
                assertThat(call(dashboard.get(),admin,null,200).at("/trends/buckets/0/inventoryValueChange/evidence").asText())
                        .isEqualTo("DISCREPANCY");
            } catch (Exception ex) {
                throw new IllegalStateException(ex);
            } finally {
                tx.setRollbackOnly();
            }
        });
        assertThat(inventory()).isEqualTo(original);
    }


    private MockHttpServletRequestBuilder reportAuditQuery(String path,String slug) {
        var request = get(path).param("warehouseId",Long.toString(warehouse));
        if ("batches".equals(slug)) request.param("horizonDays","0");
        if ("inventory-movements".equals(slug)) {
            request.param("postedFrom","2000-01-01T00:00:00Z").param("postedBefore","2000-01-02T00:00:00Z");
        }
        return request;
    }

    private void assignReportWarehouse(long user,long scope) {
        jdbc.update("insert into user_warehouse_access(user_id,warehouse_id,assigned_by) values (?,?,?)",user,scope,user);
    }


    private static final String EXPORTS = "/api/v1/reports/exports/";

    @Test
    void phase115ExportsAllAdmittedReportsAndReusesCursorOrdering() throws Exception {
        long balance = valuedBalance();
        String selected = Long.toString(warehouse);
        jdbc.update("update inventory_valuations set inventory_value=5000000.000000000001 where warehouse_id=?",warehouse);
        startFullCount();
        long another = id("insert into products(sku,name,base_unit_id) values (?, 'Second report SKU', ?) returning id",code(),unit);
        jdbc.update("insert into stock_balances(warehouse_id,location_id,product_id) values (?,?,?)",
                warehouse,balanceLocation(balance),another);
        var quantity = get(EXPORTS+"inventory-quantities").param("warehouseId",selected);
        String csv = csv(quantity,admin);
        var first = call(get(REPORTS+"/quantities").param("warehouseId",selected).param("limit","1"),admin,null,200);
        var second = call(get(REPORTS+"/quantities").param("warehouseId",selected).param("limit","1")
                .param("cursor",first.path("nextCursor").asText()),admin,null,200);
        assertThat(csv.lines().skip(1).map(line -> line.split(",")[1]).toList())
                .containsExactly(first.at("/rows/0/productId").asText(),second.at("/rows/0/productId").asText());
        assertThat(second.path("nextCursor").isNull()).isTrue();
        assertThat(csv(get(EXPORTS+"inventory-valuations").param("warehouseId",selected),admin))
                .contains("5000000.000000000001");
        assertThat(csv(get(EXPORTS+"inventory-movements").param("warehouseId",selected)
                .param("postedFrom","2000-01-01T00:00:00Z").param("postedBefore","2000-01-02T00:00:00Z"),admin))
                .startsWith("warehouseId,productId,baseUnitId");
        for (String slug : List.of("purchasing","sales","warehouses","stocktaking")) {
            assertThat(csv(get(EXPORTS+slug).param("warehouseId",selected),admin)).startsWith("warehouseId,");
        }
        assertThat(csv(get(EXPORTS+"batches").param("horizonDays","0").param("warehouseId",selected),admin))
                .startsWith("warehouseId,productId,batchId,");
        call(get(EXPORTS+"dashboard"),admin,null,404);
        call(get(EXPORTS+"inventory-quantities").param("warehouseId","1.5"),admin,null,400);
        call(get(EXPORTS+"inventory-quantities").param("limit","1"),admin,null,400);
        call(get(EXPORTS+"inventory-quantities").param("cursor",first.path("nextCursor").asText()),admin,null,400);
        call(get(EXPORTS+"inventory-quantities").param("sort","physical"),admin,null,400);
        call(get(EXPORTS+"batches").param("horizonDays","0","1"),admin,null,400);
        call(get(EXPORTS+"sales").param("from","2025-02-29").param("to","2025-03-01"),admin,null,400);
    }

    @Test
    void phase115DoesNotExportProtectedColumnsOrOneSidedTransfers() throws Exception {
        long balance = valuedBalance();
        long location = balanceLocation(balance);
        String count = startFullCount();
        observeCount(countCoordinate(count),admin,0,0);
        confirmedOrder(12);
        long other = transferWarehouse();
        long transfer = confirmedTransfer(warehouse,other,List.of(postingLine(location,transferLocation(other),1)));
        postTransfer(transfer,UUID.randomUUID(),admin,2,200);
        long reader = account("VIEWER");
        grant(reader,"REPORT_READ","WAREHOUSE_READ","INVENTORY_READ","STOCKTAKING_READ","STOCK_TRANSFER_READ","SALES_ORDER_READ");
        jdbc.update("insert into user_warehouse_access(user_id,warehouse_id,assigned_by) values (?,?,?)",reader,warehouse,reader);
        String token = login(reader);
        String selected = Long.toString(warehouse);
        String countId = count.substring(count.lastIndexOf('/')+1);
        assertThat(csv(get(EXPORTS+"stocktaking").param("sessionId",countId).param("groupBy","COORDINATE"),token))
                .contains("COUNTED_ZERO,0").doesNotContain("expectedQuantity","Variance","Corrections");
        call(get(EXPORTS+"stocktaking").param("sessionId",countId).param("includeVariance","true"),token,null,403);
        call(get(EXPORTS+"stocktaking").param("sessionId",countId).param("includeCorrections","true"),token,null,403);
        call(get(EXPORTS+"inventory-valuations").param("warehouseId",selected),token,null,403);
        call(get(EXPORTS+"inventory-quantities").param("warehouseId",Long.toString(other)),token,null,403);
        assertThat(csv(get(EXPORTS+"sales").param("warehouseId",selected),token)).doesNotContain("commercial","postingValue");
        call(get(EXPORTS+"sales").param("warehouseId",selected).param("includeFinancial","true"),token,null,403);

        var now = java.time.Instant.now().truncatedTo(java.time.temporal.ChronoUnit.SECONDS);
        var movement = get(EXPORTS+"inventory-movements").param("warehouseId",selected)
                .param("postedFrom",now.minusSeconds(300).toString()).param("postedBefore",now.plusSeconds(30).toString());
        assertThat(csv(movement,token).lines()).hasSize(1);
        jdbc.update("insert into user_warehouse_access(user_id,warehouse_id,assigned_by) values (?,?,?)",reader,other,reader);
        grant(reader,"SALES_PRICE_READ");
        assertThat(csv(movement,token)).contains("TRANSFER_OUT").doesNotContain("TRANSFER_IN","valueDelta");
        assertThat(csv(get(EXPORTS+"sales").param("warehouseId",selected).param("includeFinancial","true"),token))
                .contains("commercialAmount").doesNotContain("postingValue");
    }

    @Test
    void phase115AllowsExactlyTenThousandRowsAndReturnsNoDownloadOnOverflow() throws Exception {
        long creator = account("ADMIN");
        jdbc.update("""
                insert into stocktaking_sessions(warehouse_id,mode,created_by)
                select ?,'TARGETED',? from generate_series(1,10000)
                """,warehouse,creator);
        String selected = Long.toString(warehouse);
        var request = get(EXPORTS+"stocktaking").param("warehouseId",selected);
        var lines = csv(request,admin).lines().toList();
        assertThat(lines).hasSize(10_001);
        var jsonFirst = call(get("/api/v1/reports/stocktaking").param("warehouseId",selected).param("limit","100"),admin,null,200);
        String cursor = jsonFirst.path("nextCursor").asText();
        var jsonNext = call(get("/api/v1/reports/stocktaking").param("warehouseId",selected).param("limit","100")
                .param("cursor",cursor),admin,null,200);
        assertThat(lines.get(101).split(",")[1]).isEqualTo(jsonNext.at("/rows/0/sessionId").asText());
        jdbc.update("insert into stocktaking_sessions(warehouse_id,mode,created_by) values (?,'TARGETED',?)",warehouse,creator);
        mvc.perform(request.header("Authorization","Bearer "+admin))
                .andExpect(status().isPayloadTooLarge()).andExpect(header().doesNotExist("Content-Disposition"))
                .andExpect(result -> assertThat(result.getResponse().getContentType()).doesNotStartWith("text/csv"));
    }

    @Test
    void phase115ExportAndJsonShareOneSnapshotAcrossConcurrentPosting() throws Exception {
        long home = balanceLocation(valuedBalance());
        long receipt = prepareReceipt(List.of(line(unit,5,50000)),List.of(home),List.of(5));
        String selected = Long.toString(warehouse);
        var snapshot = new org.springframework.transaction.support.TransactionTemplate(transactions.getTransactionManager());
        snapshot.setReadOnly(true);
        snapshot.setIsolationLevel(org.springframework.transaction.TransactionDefinition.ISOLATION_REPEATABLE_READ);
        String export = EXPORTS+"inventory-valuations";
        try (var executor = Executors.newSingleThreadExecutor()) {
            snapshot.executeWithoutResult(tx -> {
                try {
                    String before = csv(get(export).param("warehouseId",selected),admin);
                    executor.submit(() -> postReceipt(receipt,UUID.randomUUID())).get(15,TimeUnit.SECONDS);
                    String after = csv(get(export).param("warehouseId",selected),admin);
                    assertThat(after).isEqualTo(before);
                    var detailed = call(get(REPORTS+"/valuations").param("warehouseId",selected),admin,null,200);
                    assertThat(after).contains(detailed.at("/rows/0/inventoryValue").asText());
                } catch (Exception ex) {
                    throw new IllegalStateException(ex);
                }
            });
        }
        assertThat(csv(get(export).param("warehouseId",selected),admin)).contains("5250000.000000000000");
    }

    private String csv(MockHttpServletRequestBuilder request,String token) throws Exception {
        var response = mvc.perform(request.header("Authorization","Bearer "+token))
                .andExpect(status().isOk())
                .andExpect(content().contentType("text/csv;charset=UTF-8"))
                .andExpect(header().string("Cache-Control","no-store"))
                .andExpect(header().string("Content-Disposition",org.hamcrest.Matchers.matchesPattern(
                        "attachment; filename=\"[a-z-]+\\.csv\"")))
                .andReturn().getResponse();
        assertThat(response.getContentLength()).isEqualTo(response.getContentAsByteArray().length);
        return response.getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
    }


    private static final String DASHBOARD = "/api/v1/reports/dashboard";

    @Test
    void phase114ComparesDashboardToDetailedFactsAndVerifiedPostingTrends() throws Exception {
        long balance = valuedBalance();
        long sales = confirmedOrder(60);
        allocate(sales,firstLine(sales),balance,20,UUID.randomUUID(),200);
        postPurchaseReceipt(balanceLocation(balance),5,50000);
        String selected = Long.toString(warehouse);
        var today = java.time.LocalDate.now(java.time.ZoneId.of("Asia/Ho_Chi_Minh"));
        var result = call(get(DASHBOARD).param("warehouseId",selected).param("includeFinancial","true")
                .param("from",today.toString()).param("to",today.plusDays(1).toString()).param("bucket","DAY"),admin,null,200);
        var inventory = call(get(REPORTS+"/valuations").param("warehouseId",selected)
                .param("groupBy","WAREHOUSE"),admin,null,200).at("/rows/0");
        assertThat(result.at("/inventory/value/value/amount")).isEqualTo(inventory.path("inventoryValue"));
        var stock = call(get(REPORTS+"/quantities").param("warehouseId",selected)
                .param("groupBy","WAREHOUSE"),admin,null,200).at("/rows/0");
        assertThat(result.at("/inventory/stockedSkus")).isEqualTo(stock.path("stockedSkuCount"));
        var po = call(get("/api/v1/reports/purchasing").param("warehouseId",selected)
                .param("groupBy","WAREHOUSE"),admin,null,200).at("/rows/0");
        assertThat(result.at("/purchasing/completed")).isEqualTo(po.path("completedOrders"));
        assertThat(result.at("/purchasing/completedInPeriod/value").asLong()).isOne();
        assertThat(result.at("/sales/awaitingAllocation/value").asLong()).isOne();
        assertThat(result.at("/sales/awaitingIssue/value").asLong()).isOne();
        assertThat(result.at("/trends/buckets/0/goodsReceipts").asLong()).isOne();
        assertThat(result.at("/trends/buckets/0/completedPurchases").asLong()).isOne();
        assertThat(result.at("/trends/buckets/0/movements/RECEIPT").asLong()).isOne();
        assertThat(new BigDecimal(result.at("/trends/buckets/0/inventoryValueChange/value/amount").asText()))
                .isEqualByComparingTo("250000");
        jdbc.update("update inventory_valuations set physical_quantity=1 where warehouse_id=?",warehouse);
        assertThat(call(get(DASHBOARD).param("warehouseId",selected).param("includeFinancial","true"),admin,null,200)
                .at("/inventory/value/evidence").asText()).isEqualTo("DISCREPANCY");
    }

    @Test
    void phase114OmitsUnauthorizedSectionsAndAdmitsTransfersOnlyWithBothScopes() throws Exception {
        long home = balanceLocation(valuedBalance());
        String count = startFullCount();
        observeCount(countCoordinate(count),admin,0,0);
        long other = transferWarehouse();
        long target = transferLocation(other);
        long posted = confirmedTransfer(warehouse,other,List.of(postingLine(home,target,1)));
        postTransfer(posted,UUID.randomUUID(),admin,2,200);
        confirmedTransfer(warehouse,other,List.of(postingLine(home,target,1)));
        long reader = account("VIEWER");
        grant(reader,"REPORT_READ","WAREHOUSE_READ","INVENTORY_READ","STOCKTAKING_READ","STOCK_TRANSFER_READ");
        jdbc.update("insert into user_warehouse_access(user_id,warehouse_id,assigned_by) values (?,?,?)",reader,warehouse,reader);
        String token = login(reader);
        var today = java.time.LocalDate.now(java.time.ZoneId.of("Asia/Ho_Chi_Minh"));
        var query = get(DASHBOARD).param("warehouseId",Long.toString(warehouse)).param("includeFinancial","true")
                .param("from",today.toString()).param("to",today.plusDays(1).toString());
        var blind = call(query,token,null,200);
        assertThat(blind.has("purchasing")).isFalse();
        assertThat(blind.has("sales")).isFalse();
        assertThat(blind.path("inventory").has("value")).isFalse();
        assertThat(blind.at("/operations/stocktaking/countedZero").asLong()).isOne();
        assertThat(blind.path("operations").has("corrections")).isFalse();
        assertThat(blind.at("/operations/transfers/confirmed").asLong()).isZero();
        assertThat(blind.at("/trends/buckets/0/movements").isEmpty()).isTrue();
        call(get(DASHBOARD).param("warehouseId",Long.toString(other)),token,null,403);
        jdbc.update("insert into user_warehouse_access(user_id,warehouse_id,assigned_by) values (?,?,?)",reader,other,reader);
        var both = call(query,token,null,200);
        assertThat(both.at("/operations/transfers/confirmed").asLong()).isOne();
        assertThat(both.at("/trends/buckets/0/movements/TRANSFER_OUT").asLong()).isOne();
        assertThat(both.at("/trends/buckets/0/movements").has("TRANSFER_IN")).isFalse();
    }

    @Test
    void phase114CalendarBoundsAndEmptyEvidenceStayExplicit() throws Exception {
        String selected = Long.toString(warehouse);
        var result = call(get(DASHBOARD).param("warehouseId",selected).param("includeFinancial","true")
                .param("horizonDays","0").param("from","2000-01-30").param("to","2000-03-02").param("bucket","MONTH"),
                admin,null,200);
        assertThat(result.at("/trends/buckets")).hasSize(3);
        assertThat(result.at("/trends/buckets/0/from").asText()).isEqualTo("2000-01-30");
        assertThat(result.at("/trends/buckets/0/to").asText()).isEqualTo("2000-02-01");
        assertThat(result.at("/trends/buckets/2/to").asText()).isEqualTo("2000-03-02");
        assertThat(result.at("/trends/buckets/1/goodsIssues").asLong()).isZero();
        assertThat(result.at("/expiry/expiring").asLong()).isZero();
        assertThat(result.at("/sales/fulfillmentCoverage/evidence").asText()).isEqualTo("UNDEFINED");
        long unassigned = account("VIEWER");
        grant(unassigned,"REPORT_READ","INVENTORY_READ","SALES_ORDER_READ");
        var empty = call(get(DASHBOARD).param("from","2000-02-01").param("to","2000-02-02"),login(unassigned),null,200);
        assertThat(empty.at("/inventory/stockedSkus").asLong()).isZero();
        assertThat(empty.at("/sales/open").asLong()).isZero();
        assertThat(empty.at("/trends/buckets/0/salesOrders").asLong()).isZero();
        call(get(DASHBOARD).param("from","2000-01-01").param("to","2000-04-01"),admin,null,400);
        call(get(DASHBOARD).param("from","2000-01-31").param("to","2001-01-02").param("bucket","MONTH"),admin,null,400);
        call(get(DASHBOARD).param("bucket","MONTH"),admin,null,400);
        long home = location();
        jdbc.update("insert into stock_balances(warehouse_id,location_id,product_id,quantity_on_hand) values (?,?,?,1)",
                warehouse,home,product);
        assertThat(call(get(DASHBOARD).param("warehouseId",selected).param("includeFinancial","true"),admin,null,200)
                .at("/inventory/value/evidence").asText()).isEqualTo("UNAVAILABLE");
    }

    @Test
    void phase114ReadSnapshotKeepsDashboardAndReportConsistentDuringReceiptPosting() throws Exception {
        long home = balanceLocation(valuedBalance());
        long receipt = prepareReceipt(List.of(line(unit,5,50000)),List.of(home),List.of(5));
        var snapshot = new org.springframework.transaction.support.TransactionTemplate(transactions.getTransactionManager());
        snapshot.setReadOnly(true);
        snapshot.setIsolationLevel(org.springframework.transaction.TransactionDefinition.ISOLATION_REPEATABLE_READ);
        String selected = Long.toString(warehouse);
        var query = get(DASHBOARD).param("warehouseId",selected).param("includeFinancial","true");
        try (var executor = Executors.newSingleThreadExecutor()) {
            snapshot.executeWithoutResult(tx -> {
                try {
                    var before = call(query,admin,null,200);
                    executor.submit(() -> postReceipt(receipt,UUID.randomUUID())).get(15,TimeUnit.SECONDS);
                    var detailed = call(get(REPORTS+"/valuations").param("warehouseId",selected)
                            .param("groupBy","WAREHOUSE"),admin,null,200);
                    var again = call(query,admin,null,200);
                    assertThat(again.at("/inventory/value/value/amount")).isEqualTo(detailed.at("/rows/0/inventoryValue"));
                    assertThat(again.at("/inventory/value")).isEqualTo(before.at("/inventory/value"));
                    assertThat(again.at("/purchasing/completed").asLong()).isZero();
                } catch (Exception ex) {
                    throw new IllegalStateException(ex);
                }
            });
        }
        assertThat(call(query,admin,null,200).at("/purchasing/completed").asLong()).isOne();
    }


    @Test
    void phase113WarehouseAndBatchReportsPreserveScopeUnitsAndExpiryBoundaries() throws Exception {
        long home = balanceLocation(valuedBalance());
        long otherUnit = id("insert into units(code,name) values (?, 'Pallet') returning id",code());
        long tracked = id("insert into products(sku,name,base_unit_id,track_batch) values (?, 'Lot SKU', ?,true) returning id",
                code(),otherUnit);
        var today = java.time.LocalDate.now(java.time.ZoneId.of("Asia/Ho_Chi_Minh"));
        Long[] batches = new Long[5];
        java.time.LocalDate[] expiry = {today.minusDays(1),today,today.plusDays(1),null,today};
        for (int index=0; index<batches.length; index++) {
            batches[index] = id("insert into batches(product_id,batch_number,expires_on) values (?,?,?) returning id",
                    tracked,code(),expiry[index]);
            jdbc.update("insert into stock_balances(warehouse_id,location_id,product_id,batch_id,quantity_on_hand) values (?,?,?,?,?)",
                    warehouse,home,tracked,batches[index],index==4 ? 0 : 3);
        }
        jdbc.update("update products set status='INACTIVE' where id=?",tracked);
        long unused = location();
        jdbc.update("update locations set status='INACTIVE' where id=?",unused);
        String selected = Long.toString(warehouse);
        String warehouseReport = "/api/v1/reports/warehouses";
        var summary = call(get(warehouseReport).param("warehouseId",selected),admin,null,200).at("/rows/0");
        assertThat(summary.path("stockedSkuCount").asLong()).isEqualTo(2);
        assertThat(summary.path("inactiveLocations").asLong()).isOne();
        assertThat(summary.has("physical")).isFalse();
        var products = call(get(warehouseReport).param("warehouseId",selected).param("groupBy","PRODUCT"),admin,null,200);
        assertThat(products.at("/rows/0/physical").decimalValue()).isEqualByComparingTo("100");
        assertThat(products.at("/rows/1/baseUnitId").asLong()).isEqualTo(otherUnit);
        assertThat(products.at("/rows/1/physical").decimalValue()).isEqualByComparingTo("12");
        assertThat(products.at("/rows/1/productStatus").asText()).isEqualTo("INACTIVE");

        String batchReport = "/api/v1/reports/batches";
        var listed = call(get(batchReport).param("warehouseId",selected).param("horizonDays","0"),admin,null,200).path("rows");
        assertThat(listed).hasSize(4);
        assertThat(listed.get(0).path("expiryStatus").asText()).isEqualTo("EXPIRED");
        assertThat(listed.get(1).path("expiryStatus").asText()).isEqualTo("EXPIRING");
        assertThat(listed.get(2).path("expiryStatus").asText()).isEqualTo("OUTSIDE_HORIZON");
        assertThat(listed.get(3).path("expiryStatus").asText()).isEqualTo("UNDATED");
        assertThat(listed.get(3).has("expiresOn")).isFalse();
        var first = call(get(batchReport).param("warehouseId",selected).param("horizonDays","1")
                .param("expiryStatus","EXPIRING").param("includeZeroStock","true").param("limit","2"),admin,null,200);
        assertThat(first.at("/rows/1/batchId").asLong()).isEqualTo(batches[2]);
        var last = call(get(batchReport).param("warehouseId",selected).param("horizonDays","1")
                .param("expiryStatus","EXPIRING").param("includeZeroStock","true")
                .param("cursor",first.path("nextCursor").asText()),admin,null,200).at("/rows/0");
        assertThat(last.path("zeroStock").asBoolean()).isTrue();
        assertThat(last.path("physical").decimalValue()).isZero();
        assertThat(last.has("inventoryValue")).isFalse();
        call(get(batchReport).param("horizonDays","367"),admin,null,400);
        call(get(batchReport).param("horizonDays","1").param("includeFinancial","true"),admin,null,400);
        long viewer = account("WAREHOUSE_MANAGER");
        jdbc.update("insert into user_warehouse_access(user_id,warehouse_id,assigned_by) values (?,?,?)",viewer,warehouse,viewer);
        call(get(batchReport).param("horizonDays","1").param("warehouseId",Long.toString(transferWarehouse())),
                login(viewer),null,403);
    }

    @Test
    void phase113StocktakingBlindProgressAndReviewerEvidenceHaveIndependentProjections() throws Exception {
        long home = balanceLocation(valuedBalance());
        String session = startFullCount();
        String sessionId = session.substring(session.lastIndexOf('/')+1);
        String coordinate = countCoordinate(session);
        long discovered = location();
        call(post(session + "/coordinates"),admin,Map.of("version",0,"coordinate",
                Map.of("locationId",discovered,"productId",product),"reason","Omitted coordinate"),200);
        observeCount(coordinate,admin,1,0);
        String reviewer = login(account("ADMIN"));
        call(post(coordinate + "/review"),reviewer,Map.of("version",3),200);

        long viewer = account("VIEWER");
        grant(viewer,"REPORT_READ","STOCKTAKING_READ");
        jdbc.update("insert into user_warehouse_access(user_id,warehouse_id,assigned_by) values (?,?,?)",viewer,warehouse,viewer);
        String blind = login(viewer);
        String report = "/api/v1/reports/stocktaking";
        var progress = call(get(report).param("sessionId",sessionId),blind,null,200).at("/rows/0");
        assertThat(progress.at("/progress/countedZero").asLong()).isOne();
        assertThat(progress.at("/progress/uncounted").asLong()).isOne();
        assertThat(progress.has("variance")).isFalse();
        assertThat(progress.has("corrections")).isFalse();
        var first = call(get(report).param("sessionId",sessionId).param("groupBy","COORDINATE").param("limit","1"),blind,null,200);
        assertThat(first.at("/rows/0/observationStatus").asText()).isEqualTo("COUNTED_ZERO");
        assertThat(first.at("/rows/0/observedQuantity").decimalValue()).isZero();
        assertThat(first.at("/rows/0").has("expectedQuantity")).isFalse();
        assertThat(first.at("/rows/0").has("previousCoordinateId")).isFalse();
        var next = call(get(report).param("sessionId",sessionId).param("groupBy","COORDINATE")
                .param("cursor",first.path("nextCursor").asText()),blind,null,200).at("/rows/0");
        assertThat(next.path("observationStatus").asText()).isEqualTo("UNCOUNTED");
        assertThat(next.has("observedQuantity")).isFalse();
        call(get(report).param("sessionId",sessionId).param("includeVariance","true"),blind,null,403);
        call(get(report).param("sessionId",sessionId).param("includeCorrections","true"),blind,null,403);
        call(get(report).param("sessionId",sessionId).param("varianceStatus","ZERO"),blind,null,400);
        var review = call(get(report).param("sessionId",sessionId).param("groupBy","COORDINATE")
                .param("includeVariance","true"),reviewer,null,200).at("/rows/0");
        assertThat(review.path("expectedQuantity").decimalValue()).isEqualByComparingTo("100");
        assertThat(review.path("reviewedVariance").decimalValue()).isEqualByComparingTo("-100");
        assertThat(review.path("varianceStatus").asText()).isEqualTo("NONZERO");
        postPurchaseReceipt(home,1,50000);
        var stale = call(get(report).param("sessionId",sessionId).param("includeVariance","true"),reviewer,null,200).at("/rows/0");
        assertThat(stale.at("/variance/staleObservations").asLong()).isOne();
        assertThat(stale.at("/variance/nonzero").asLong()).isZero();
        assertThat(call(get(report).param("sessionId",sessionId),blind,null,200).at("/rows/0")).isEqualTo(progress);
        call(post(coordinate + "/recount"),reviewer,Map.of("version",4,"reason","New stock movement"),200);
        var recounted = call(get(report).param("sessionId",sessionId).param("groupBy","WAREHOUSE")
                .param("includeVariance","true"),reviewer,null,200).at("/rows/0");
        assertThat(recounted.at("/variance/priorAttempts").asLong()).isOne();
        assertThat(recounted.at("/progress/uncounted").asLong()).isEqualTo(2);
    }

    @Test
    void phase113WarehouseReadSnapshotIsStableDuringPosting() throws Exception {
        long home = balanceLocation(valuedBalance());
        long receipt = prepareReceipt(List.of(line(unit,5,50000)),List.of(home),List.of(5));
        var snapshot = new org.springframework.transaction.support.TransactionTemplate(transactions.getTransactionManager());
        snapshot.setReadOnly(true);
        snapshot.setIsolationLevel(org.springframework.transaction.TransactionDefinition.ISOLATION_REPEATABLE_READ);
        var query = get("/api/v1/reports/warehouses").param("warehouseId",Long.toString(warehouse)).param("groupBy","PRODUCT");
        try (var executor = Executors.newSingleThreadExecutor()) {
            snapshot.executeWithoutResult(tx -> {
                try {
                    assertThat(call(query,admin,null,200).at("/rows/0/physical").decimalValue()).isEqualByComparingTo("100");
                    executor.submit(() -> postReceipt(receipt,UUID.randomUUID())).get(15,TimeUnit.SECONDS);
                    assertThat(call(query,admin,null,200).at("/rows/0/physical").decimalValue()).isEqualByComparingTo("100");
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            });
        }
        assertThat(call(query,admin,null,200).at("/rows/0/physical").decimalValue()).isEqualByComparingTo("105");
    }


    @Test
    void phase112SalesSeparatesDemandReservationsAndPostingValue() throws Exception {
        long balance = valuedBalance();
        long order = confirmedOrder(60);
        long line = firstLine(order);
        String path = "/api/v1/reports/sales";
        String selected = Long.toString(warehouse);
        long reservation = allocate(order,line,balance,20,UUID.randomUUID(),200).at("/reservation/id").asLong();
        var query = get(path).param("warehouseId",selected).param("groupBy","LINE");
        var reserved = call(query,admin,null,200).at("/rows/0");
        assertThat(reserved.path("reserved").decimalValue()).isEqualByComparingTo("20");
        assertThat(reserved.path("allocationCapacity").decimalValue()).isEqualByComparingTo("40");
        assertThat(reserved.has("commercial")).isFalse();
        assertThat(reserved.has("postingValue")).isFalse();
        long maker = account("ADMIN");
        String token = login(maker);
        issuePost(approvedIssue(order,maker,token,List.of(reservation),List.of(20)),UUID.randomUUID(),admin,2,200);
        var partial = call(get(path).param("warehouseId",selected).param("groupBy","LINE")
                .param("includeFinancial","true"),admin,null,200).at("/rows/0");
        assertThat(partial.path("evidence").asText()).isEqualTo("VERIFIED");
        assertThat(partial.path("lineId").asLong()).isEqualTo(line);
        assertThat(partial.path("posted").decimalValue()).isEqualByComparingTo("20");
        assertThat(partial.path("outstanding").decimalValue()).isEqualByComparingTo("40");
        assertThat(new BigDecimal(partial.at("/postingValue/amount").asText())).isEqualByComparingTo("1000000");
        long second = allocate(order,line,balance,40,UUID.randomUUID(),200).at("/reservation/id").asLong();
        issuePost(approvedIssue(order,maker,token,List.of(second),List.of(40)),UUID.randomUUID(),admin,2,200);
        assertThat(call(query,admin,null,200).at("/rows/0/posted").decimalValue()).isEqualByComparingTo("60");
        var grouped = call(get(path).param("warehouseId",selected).param("groupBy","CUSTOMER"),admin,null,200).at("/rows/0");
        assertThat(grouped.path("completedOrders").asLong()).isOne();
        assertThat(grouped.has("ordered")).isFalse();
    }

    @Test
    void phase112PurchasingCountsDuplicateProductLinesAndReceiptsOnce() throws Exception {
        long location = balanceLocation(valuedBalance());
        long receipt = prepareReceipt(List.of(line(unit,25,12),line(unit,40,15)),List.of(location,location),List.of(25,20));
        postReceipt(receipt,UUID.randomUUID());
        String path = "/api/v1/reports/purchasing";
        String selected = Long.toString(warehouse);
        var first = call(get(path).param("warehouseId",selected).param("groupBy","LINE").param("limit","1"),admin,null,200);
        assertThat(first.at("/rows/0/posted").decimalValue()).isEqualByComparingTo("25");
        String cursor = first.path("nextCursor").asText();
        var second = call(get(path).param("warehouseId",selected).param("groupBy","LINE").param("cursor",cursor),
                admin,null,200).at("/rows/0");
        assertThat(second.path("lineId").asLong()).isNotEqualTo(first.at("/rows/0/lineId").asLong());
        assertThat(second.path("outstanding").decimalValue()).isEqualByComparingTo("20");
        var draft = call(post("/api/v1/goods-receipts"),admin,Map.of("purchaseOrderId",second.path("orderId").asLong(),"lines",List.of(
                Map.of("purchaseOrderLineId",second.path("lineId").asLong(),"locationId",location,
                        "enteredUnitId",unit,"enteredQuantity",20))),201);
        long nextReceipt = draft.at("/receipt/id").asLong();
        call(post("/api/v1/goods-receipts/{id}/submit",nextReceipt),admin,
                Map.of("version",0,"reviewedPackagingLineIds",List.of()),200);
        call(post("/api/v1/goods-receipts/{id}/approve",nextReceipt),admin,Map.of("version",1),200);
        var snapshot = new org.springframework.transaction.support.TransactionTemplate(transactions.getTransactionManager());
        snapshot.setReadOnly(true);
        snapshot.setIsolationLevel(org.springframework.transaction.TransactionDefinition.ISOLATION_REPEATABLE_READ);
        var query = get(path).param("warehouseId",selected).param("groupBy","ORDER");
        try (var executor = Executors.newSingleThreadExecutor()) {
            snapshot.executeWithoutResult(tx -> {
                try {
                    assertThat(call(query,admin,null,200).at("/rows/0/partialOrders").asLong()).isOne();
                    executor.submit(() -> postReceipt(nextReceipt,UUID.randomUUID())).get(15,TimeUnit.SECONDS);
                    assertThat(call(query,admin,null,200).at("/rows/0/partialOrders").asLong()).isOne();
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            });
        }
        var today = java.time.LocalDate.now(java.time.ZoneId.of("Asia/Ho_Chi_Minh"));
        var group = call(get(path).param("warehouseId",selected).param("groupBy","SUPPLIER")
                .param("dateBasis","POSTED_AT").param("from",today.toString()).param("to",today.plusDays(1).toString())
                .param("includeFinancial","true"),admin,null,200).at("/rows/0");
        assertThat(group.path("completedOrders").asLong()).isOne();
        assertThat(new BigDecimal(group.at("/commercial/amount").asText())).isEqualByComparingTo("900");
        assertThat(new BigDecimal(group.at("/postingValue/amount").asText())).isEqualByComparingTo("900");
        call(get(path).param("groupBy","ORDER").param("cursor",cursor),admin,null,400);
    }

    @Test
    void phase112RejectsIneligibleDatesAndWarehouses() throws Exception {
        confirmedOrder(20);
        String path = "/api/v1/reports/sales";
        long manager = account("WAREHOUSE_MANAGER");
        jdbc.update("insert into user_warehouse_access(user_id,warehouse_id,assigned_by) values (?,?,?)",manager,warehouse,manager);
        String scoped = login(manager);
        call(get(path).param("warehouseId",Long.toString(transferWarehouse())),scoped,null,403);
        call(get(path).param("includeFinancial","true"),scoped,null,403);
        call(get(path).param("dateBasis","POSTED_AT"),admin,null,400);
        call(get(path).param("from","2025-02-29").param("to","2025-03-03"),admin,null,400);
        call(get(path).param("from","2024-01-01").param("to","2025-01-02"),admin,null,400);
        assertThat(call(get(path).param("from","2000-01-01").param("to","2000-01-02"),admin,null,200)
                .path("rows").isEmpty()).isTrue();
    }

    @Test
    void phase112PreservesFrozenOrderTermsAndCancelledDemand() throws Exception {
        long pack = id("insert into units(code,name) values (?, 'Report pack') returning id",code());
        long conversion = id("""
                insert into unit_conversions(product_id,from_unit_id,to_unit_id,factor)
                values (?,?,?,12) returning id
                """,product,pack,unit);
        long order = call(post(PATH),admin,Map.of("warehouseId",warehouse,"customerId",customer,"lines",
                List.of(Map.of("productId",product,"orderUnitId",pack,"quantity",3,"unitPrice",new BigDecimal("0.123456")))),
                201).at("/order/id").asLong();
        step(order,"submit",0,200);
        step(order,"approve",1,200);
        jdbc.update("update unit_conversions set factor=13,version=version+1 where id=?",conversion);
        cancel(order,2,admin,200);
        var row = call(get("/api/v1/reports/sales").param("warehouseId",Long.toString(warehouse))
                .param("status","CANCELLED").param("groupBy","LINE").param("includeFinancial","true"),
                admin,null,200).at("/rows/0");
        assertThat(row.path("baseUnitId").asLong()).isEqualTo(unit);
        assertThat(row.path("ordered").decimalValue()).isEqualByComparingTo("36");
        assertThat(row.has("outstanding")).isFalse();
        assertThat(row.has("allocationCapacity")).isFalse();
        assertThat(new BigDecimal(row.at("/commercial/amount").asText())).isEqualByComparingTo("0.370368");
        assertThat(new BigDecimal(row.at("/postingValue/amount").asText())).isZero();
    }

    @Test
    void phase111QuantityAndValuationUseScopedAuthoritativeFacts() throws Exception {
        long balance = valuedBalance();
        long location = balanceLocation(balance);
        jdbc.update("update stock_balances set quantity_reserved=7 where id=?",balance);
        jdbc.update("update inventory_valuations set inventory_value=5000000.000000000001 where warehouse_id=? and product_id=?",warehouse,product);
        long otherUnit = id("insert into units(code,name) values (?, 'Other') returning id", code());
        long otherProduct = id("insert into products(sku,name,base_unit_id) values (?, 'Other', ?) returning id",code(),otherUnit);
        jdbc.update("insert into stock_balances(warehouse_id,location_id,product_id) values (?,?,?)",warehouse,location,otherProduct);
        String selected = Long.toString(warehouse);
        var page = call(get(REPORTS+"/quantities").param("warehouseId",selected).param("limit","1"),admin,null,200);
        assertThat(page.at("/rows/0/available").decimalValue()).isEqualByComparingTo("93");
        String cursor = page.path("nextCursor").asText();
        var next = call(get(REPORTS+"/quantities").param("warehouseId",selected).param("cursor",cursor),admin,null,200);
        assertThat(next.at("/rows/0/baseUnitId").asLong()).isEqualTo(otherUnit);
        assertThat(next.at("/rows/0/physical").decimalValue()).isZero();
        call(get(REPORTS+"/quantities").param("cursor",cursor),admin,null,400);
        var grouped = call(get(REPORTS+"/quantities").param("warehouseId",selected).param("groupBy","WAREHOUSE"),admin,null,200);
        assertThat(grouped.at("/rows/0/stockedSkuCount").asLong()).isOne();
        assertThat(grouped.at("/rows/0").has("physical")).isFalse();
        var values = call(get(REPORTS+"/valuations").param("warehouseId",selected),admin,null,200);
        assertThat(values.at("/rows/0/inventoryValue").asText()).isEqualTo("5000000.000000000001");
        assertThat(values.at("/rows/1/evidence").asText()).isEqualTo("ABSENT");
        assertThat(call(get(REPORTS+"/valuations").param("warehouseId",selected).param("groupBy","WAREHOUSE"),
                admin,null,200).at("/rows/0").has("inventoryValue")).isFalse();
        jdbc.update("update inventory_valuations set physical_quantity=99 where warehouse_id=? and product_id=?",warehouse,product);
        assertThat(call(get(REPORTS+"/valuations").param("warehouseId",selected).param("groupBy","WAREHOUSE"),
                admin,null,200).at("/rows/0/evidence").asText()).isEqualTo("DISCREPANCY");
        long manager = account("WAREHOUSE_MANAGER");
        jdbc.update("insert into user_warehouse_access(user_id,warehouse_id,assigned_by) values (?,?,?)",manager,warehouse,manager);
        String scoped = login(manager);
        call(get(REPORTS+"/valuations"),scoped,null,403);
        call(get(REPORTS+"/quantities").param("warehouseId",Long.toString(transferWarehouse())),scoped,null,403);
        call(get(REPORTS+"/quantities"),login(account("STOREKEEPER")),null,403);
    }

    @Test
    void phase111MovementReportsEnforceDatesTransferAndFinancialBoundaries() throws Exception {
        long source = location();
        postPurchaseReceipt(source,100,50000);
        long other = transferWarehouse();
        long transfer = confirmedTransfer(warehouse,other,List.of(postingLine(source,transferLocation(other),2)));
        postTransfer(transfer,UUID.randomUUID(),admin,2,200);
        long legacy = id("""
                insert into stock_movements(warehouse_id,location_id,product_id,posting_key,ref_type,ref_id,
                    ref_line_id,movement_type,quantity,unit_cost,created_by,created_at)
                select ?,?,?,?,'GOODS_ISSUE',9223372036854775806,1,'ISSUE',-1,1,id,'2001-01-01T00:00:00Z'
                from users order by id limit 1 returning id
                """,warehouse,source,product,code());
        long manager = account("WAREHOUSE_MANAGER");
        jdbc.update("insert into user_warehouse_access(user_id,warehouse_id,assigned_by) values (?,?,?)",manager,warehouse,manager);
        String scoped = login(manager);
        var now = java.time.Instant.now().truncatedTo(java.time.temporal.ChronoUnit.MICROS);
        String from = now.minusSeconds(86400).toString();
        String until = now.plusSeconds(600).toString();
        String pr = Long.toString(product);
        var restricted = call(get(REPORTS+"/movements").param("postedFrom",from).param("postedBefore",until)
                .param("productId",pr),scoped,null,200);
        assertThat(restricted.path("rows").size()).isOne();
        assertThat(restricted.at("/rows/0").has("valueDelta")).isFalse();
        call(get(REPORTS+"/movements").param("postedFrom",from).param("postedBefore",until)
                .param("includeFinancial","true"),scoped,null,403);
        var full = call(get(REPORTS+"/movements").param("postedFrom",from).param("postedBefore",until)
                .param("productId",pr).param("includeFinancial","true"),admin,null,200);
        assertThat(full.path("rows").size()).isEqualTo(3);
        assertThat(full.at("/rows/0").has("valueDelta")).isTrue();
        var old = call(get(REPORTS+"/movements").param("postedFrom","2001-01-01T00:00:00Z")
                .param("postedBefore","2001-04-01T00:00:00Z").param("productId",pr),admin,null,200);
        assertThat(old.at("/rows/0/movementId").asLong()).isEqualTo(legacy);
        assertThat(old.at("/rows/0/evidence").asText()).isEqualTo("UNSUPPORTED");
        assertThat(old.at("/rows/0").has("baseUnitId")).isFalse();
        assertThat(call(get(REPORTS+"/movements").param("postedFrom","2000-12-31T00:00:00Z")
                .param("postedBefore","2001-01-01T00:00:00Z").param("productId",pr),admin,null,200).path("rows").size()).isZero();
        call(get(REPORTS+"/movements").param("postedFrom","2001-01-01T00:00:00Z")
                .param("postedBefore","2001-04-01T00:00:00.000001Z"),admin,null,400);
    }

    @Test
    void phase111ReportSnapshotRemainsConsistentDuringReceiptPosting() throws Exception {
        long source = location();
        postPurchaseReceipt(source,100,50000);
        long receipt = prepareReceipt(List.of(line(unit,5,50000)),List.of(source),List.of(5));
        var snapshot = new org.springframework.transaction.support.TransactionTemplate(transactions.getTransactionManager());
        snapshot.setReadOnly(true);
        snapshot.setIsolationLevel(org.springframework.transaction.TransactionDefinition.ISOLATION_REPEATABLE_READ);
        String selected = Long.toString(warehouse);
        try(var executor = Executors.newSingleThreadExecutor()){
            snapshot.executeWithoutResult(tx -> {
                try {
                    var before = call(get(REPORTS+"/quantities").param("warehouseId",selected),admin,null,200);
                    executor.submit(() -> postReceipt(receipt,UUID.randomUUID())).get(15,TimeUnit.SECONDS);
                    var during = call(get(REPORTS+"/valuations").param("warehouseId",selected),admin,null,200);
                    assertThat(during.at("/rows/0/physical").decimalValue()).isEqualByComparingTo(before.at("/rows/0/physical").decimalValue());
                } catch(Exception e) {
                    throw new IllegalStateException(e);
                }
            });
        }
        assertThat(call(get(REPORTS+"/quantities").param("warehouseId",selected),admin,null,200)
                .at("/rows/0/physical").decimalValue()).isEqualByComparingTo("105");
    }
    @Test
    void phase111SeparatesHistoricalUnitsAndProbesScopedMovementPlan() throws Exception {
        long loc = location();
        long historicalUnit = id("insert into units(code,name) values (?, 'Historical') returning id",code());
        long owner = account("ADMIN");
        long unrelated = id("insert into products(sku,name,base_unit_id) values (?, 'Other', ?) returning id",code(),unit);
        jdbc.update("insert into inventory_valuation_currency(currency) values ('VND') on conflict do nothing");
        String fixture = code();
        jdbc.update("""
                insert into stock_movements(warehouse_id,location_id,product_id,posting_key,ref_type,ref_id,
                    ref_line_id,movement_type,quantity,unit_cost,created_by,created_at)
                select ?,?,?,?||n,'GOODS_ISSUE',9223372036854775805,n,'ISSUE',-1,1,?,'2002-01-01T00:00:00Z'
                from generate_series(1,2) n
                """,warehouse,loc,product,fixture,owner);
        jdbc.update("""
                insert into stock_posting_evidence(movement_id,original_quantity,original_unit_id,base_unit_id,
                    factor,direction,currency,value_delta)
                select id,1,case when ref_line_id=1 then ? else ? end,
                    case when ref_line_id=1 then ? else ? end,1,'IDENTITY','VND',-1
                from stock_movements where posting_key like ?
                """,unit,historicalUnit,unit,historicalUnit,fixture+"%");
        jdbc.update("""
                insert into stock_movements(warehouse_id,location_id,product_id,posting_key,ref_type,ref_id,
                    ref_line_id,movement_type,quantity,unit_cost,created_by,created_at)
                select ?,?,?,?||n,'GOODS_ISSUE',9223372036854775804,n,'ISSUE',-1,1,?,'2002-01-01T00:00:00Z'
                from generate_series(1,3000) n
                """,warehouse,loc,unrelated,code(),owner);
        var page = call(get(REPORTS+"/movements").param("groupBy","PRODUCT").param("productId",Long.toString(product))
                .param("postedFrom","2002-01-01T00:00:00Z").param("postedBefore","2002-01-02T00:00:00Z"),admin,null,200);
        assertThat(page.path("rows").size()).isEqualTo(2);
        assertThat(page.at("/rows/0/baseUnitId").asLong()).isEqualTo(unit);
        assertThat(page.at("/rows/1/baseUnitId").asLong()).isEqualTo(historicalUnit);
        assertThat(page.at("/rows/1/signedQuantity").decimalValue()).isEqualByComparingTo("-1");
        jdbc.execute("ANALYZE stock_movements");
        var plan = json.readTree(jdbc.queryForObject("""
                EXPLAIN (ANALYZE, BUFFERS, FORMAT JSON)
                SELECT m.id,e.base_unit_id FROM stock_movements m
                LEFT JOIN stock_posting_evidence e ON e.movement_id=m.id
                WHERE m.warehouse_id=? AND m.product_id=?
                  AND m.created_at>=timestamptz '2002-01-01T00:00:00Z'
                  AND m.created_at<timestamptz '2002-01-02T00:00:00Z'
                """,String.class,warehouse,product)).get(0);
        var indexes = new ArrayList<String>();
        collectPlanIndexes(plan.path("Plan"),indexes);
        assertThat(plan.at("/Plan/Actual Rows").asInt()).isEqualTo(2);
        assertThat(indexes).isNotEmpty();
        System.out.printf(java.util.Locale.ROOT,"PHASE111 scoped movement fact probe rows=2 unrelated=3000 execution_ms=%.3f indexes=%s%n",
                plan.path("Execution Time").asDouble(),indexes);
    }
    private static final String ADJUSTMENTS = "/api/v1/stock-adjustments";

    @Test
    void adjustmentIncreaseRequiresCostAuthorityAndTwoIndependentAdministrators() throws Exception {
        long manager = account("WAREHOUSE_MANAGER");
        long accountant = account("ACCOUNTANT");
        long submitter = account("ADMIN");
        long checker = account("ADMIN");
        for (long user : List.of(manager, accountant)) {
            jdbc.update("insert into user_warehouse_access(user_id,warehouse_id,assigned_by) values (?,?,?)",
                    user, warehouse, submitter);
        }
        String managerToken = login(manager);
        String accountantToken = login(accountant);
        String submitterToken = login(submitter);
        String checkerToken = login(checker);
        String outside = login(account("WAREHOUSE_MANAGER"));
        String viewer = login(account("VIEWER"));
        var increase = adjustmentLine(location(), unit, "INCREASE");
        increase.put("positiveUnitCost", new BigDecimal("42.123456"));
        var beforeInventory = inventory();
        call(post(ADJUSTMENTS), managerToken, adjustmentDraft(increase), 403);
        var created = call(post(ADJUSTMENTS), admin, adjustmentDraft(increase), 201);
        String path = ADJUSTMENTS + "/" + created.at("/document/id").asLong();
        long lineId = created.at("/lines/0/id").asLong();
        assertThat(created.at("/lines/0/financial/positiveUnitCost").decimalValue()).isEqualByComparingTo("42.123456");
        assertThat(call(get(path), managerToken, null, 200).at("/lines/0").has("financial")).isFalse();
        assertThat(call(get(path), accountantToken, null, 200).at("/lines/0").has("financial")).isTrue();
        call(get(path), outside, null, 404);
        call(get(ADJUSTMENTS).param("warehouseId", Long.toString(warehouse)), outside, null, 403);
        call(get(ADJUSTMENTS), viewer, null, 403);
        assertThat(call(get(ADJUSTMENTS), outside, null, 200).at("/totalElements").asLong()).isZero();
        var replacement = adjustmentLine(((Number) increase.get("locationId")).longValue(), unit, "DECREASE");
        replacement.put("id", lineId);
        call(patch(path), managerToken, Map.of("version", 0, "lines", List.of(replacement)), 403);
        call(patch(path), managerToken, Map.of("version", 0, "removeLineIds", List.of(lineId)), 403);
        assertThat(call(patch(path), managerToken, Map.of("version", 0, "note", "Operational note"), 200)
                .at("/lines/0").has("financial")).isFalse();
        call(post(path + "/submit"), managerToken, Map.of("version", 1), 403);
        call(post(path + "/submit"), submitterToken, Map.of("version", 1), 200);
        call(post(path + "/approve"), admin, Map.of("version", 2), 403);
        call(post(path + "/approve"), submitterToken, Map.of("version", 2), 403);
        call(post(path + "/approve"), managerToken, Map.of("version", 2), 403);
        assertThat(call(post(path + "/approve"), checkerToken, Map.of("version", 2), 200)
                .at("/document/approvedBy").asLong()).isEqualTo(checker);
        assertThat(inventory()).isEqualTo(beforeInventory);
        assertThat(id("""
                select count(*) from audit_logs where entity_type='STOCK_ADJUSTMENT' and entity_id=?
                and to_jsonb(audit_logs)::text like '%42.123456%'
                """, path.substring(path.lastIndexOf('/') + 1))).isZero();
    }

    @Test
    void adjustmentValidatesSignedLineTermsAndKeepsLegacyCountedStock() throws Exception {
        long location = location();
        var decrease = adjustmentLine(location, unit, "DECREASE");
        var invalid = new java.util.HashMap<>(decrease);
        invalid.put("positiveUnitCost", BigDecimal.ONE);
        call(post(ADJUSTMENTS), admin, adjustmentDraft(invalid), 400);
        invalid.put("positiveUnitCost", null);
        call(post(ADJUSTMENTS), admin, adjustmentDraft(invalid), 400);
        invalid.remove("positiveUnitCost");
        invalid.put("direction", "INCREASE");
        call(post(ADJUSTMENTS), admin, adjustmentDraft(invalid), 400);
        invalid.put("positiveUnitCost", BigDecimal.ZERO);
        call(post(ADJUSTMENTS), admin, adjustmentDraft(invalid), 400);
        invalid = new java.util.HashMap<>(decrease);
        invalid.put("enteredQuantity", 0);
        call(post(ADJUSTMENTS), admin, adjustmentDraft(invalid), 400);
        invalid.put("enteredQuantity", -1);
        call(post(ADJUSTMENTS), admin, adjustmentDraft(invalid), 400);
        invalid.remove("evidenceReference");
        invalid.put("enteredQuantity", 1);
        call(post(ADJUSTMENTS), admin, adjustmentDraft(invalid), 400);
        call(post(ADJUSTMENTS), admin, Map.of("warehouseId", warehouse, "lines", List.of(decrease)), 400);
        long legacy = id("insert into stock_adjustments(code,warehouse_id,reason) values (?,?,'Legacy count') returning id",
                code(), warehouse);
        long legacyLine = id("""
                insert into stock_adjustment_items(stock_adjustment_id,warehouse_id,location_id,product_id,
                    system_quantity,counted_quantity) values (?,?,?,?,8,6) returning id
                """, legacy, warehouse, location, product);
        String legacyPath = ADJUSTMENTS + "/" + legacy;
        call(get(legacyPath), admin, null, 404);
        call(patch(legacyPath), admin, Map.of("version", 0, "reason", "Replace"), 404);
        assertThat(id("""
                select count(*) from stock_adjustment_items where id=? and system_quantity=8 and counted_quantity=6
                and direction is null and evidence_reference is null and entered_unit_id is null
                """, legacyLine)).isEqualTo(1);
        var created = call(post(ADJUSTMENTS), admin, adjustmentDraft(decrease), 201);
        assertThat(created.at("/lines/0/direction").asText()).isEqualTo("DECREASE");
        assertThat(created.at("/lines/0/baseQuantity").decimalValue()).isEqualByComparingTo("2");
        assertThat(created.at("/lines/0").has("financial")).isFalse();
        assertThat(id("""
                select count(*) from stock_adjustment_items where id=? and system_quantity is null and counted_quantity is null
                """, created.at("/lines/0/id").asLong())).isEqualTo(1);
    }

    @Test
    void adjustmentRevalidatesConversionAndDatabaseFreezesSubmittedEvidence() throws Exception {
        long pack = id("insert into units(code,name) values (?, 'Adjustment pack') returning id", code());
        long conversion = id("""
                insert into unit_conversions(product_id,from_unit_id,to_unit_id,factor)
                values (?,?,?,12) returning id
                """, product, pack, unit);
        var line = adjustmentLine(location(), pack, "DECREASE");
        var created = call(post(ADJUSTMENTS), admin, adjustmentDraft(line), 201);
        long document = created.at("/document/id").asLong();
        long lineId = created.at("/lines/0/id").asLong();
        String path = ADJUSTMENTS + "/" + document;
        assertThat(created.at("/lines/0/baseQuantity").decimalValue()).isEqualByComparingTo("24");
        jdbc.update("update unit_conversions set factor=13,version=version+1 where id=?", conversion);
        call(post(path + "/submit"), admin, Map.of("version", 0), 409);
        line.put("id", lineId);
        call(patch(path), admin, Map.of("version", 0, "lines", List.of(line), "reason", "Recount"), 200);
        call(post(path + "/submit"), admin, Map.of("version", 0), 409);
        call(post(path + "/submit"), admin, Map.of("version", 1.5), 400);
        call(post(path + "/submit"), admin, Map.of("version", 1), 200);
        assertThatThrownBy(() -> jdbc.update("update stock_adjustments set reason='altered' where id=?", document))
                .hasStackTraceContaining("Submitted and terminal adjustments are immutable");
        assertThatThrownBy(() -> jdbc.update("update stock_adjustment_items set evidence_reference='other' where id=?", lineId))
                .hasStackTraceContaining("Frozen adjustment lines are immutable");
        assertThatThrownBy(() -> jdbc.update("delete from stock_adjustment_items where id=?", lineId))
                .hasStackTraceContaining("Frozen adjustment lines are immutable");
        assertThatThrownBy(() -> jdbc.update("""
                update stock_adjustments set status='CONFIRMED', version=version+1, approved_at=statement_timestamp(),
                    approved_by=submitted_by, updated_by=submitted_by where id=?
                """, document)).hasStackTraceContaining("ck_adjustment_workflow");
        jdbc.update("update unit_conversions set factor=14,version=version+1 where id=?", conversion);
        long manager = account("WAREHOUSE_MANAGER");
        jdbc.update("insert into user_warehouse_access(user_id,warehouse_id,assigned_by) values (?,?,?)", manager, warehouse, manager);
        String checker = login(manager);
        call(post(path + "/approve"), checker, Map.of("version", 2), 409);
        var cancelled = call(post(path + "/cancel"), checker, Map.of("version", 2, "reason", "Conversion changed"), 200);
        assertThat(cancelled.at("/lines/0/baseQuantity").decimalValue()).isEqualByComparingTo("26");
    }

    @Test
    void adjustmentLifecycleSerializesCompetingWritesAndRollsBackRequiredAudit() throws Exception {
        var created = call(post(ADJUSTMENTS), admin, adjustmentDraft(adjustmentLine(location(), unit, "DECREASE")), 201);
        String path = ADJUSTMENTS + "/" + created.at("/document/id").asLong();
        var tables = List.of("stock_adjustments", "stock_adjustment_items", "document_sequences", "audit_logs");
        var before = fingerprints(tables);
        var economicBefore = inventory();
        jdbc.execute("""
                create function reject_adjustment_submission_audit() returns trigger language plpgsql as $$
                begin
                    if new.action = 'STOCK_ADJUSTMENT_SUBMITTED' then
                        raise exception 'isolated adjustment audit failure';
                    end if;
                    return new;
                end;
                $$;
                create trigger reject_adjustment_submission_audit before insert on audit_logs
                for each row execute function reject_adjustment_submission_audit();
                """);
        try {
            assertThatThrownBy(() -> call(post(path + "/submit"), admin, Map.of("version", 0), 200))
                    .hasStackTraceContaining("isolated adjustment audit failure");
        } finally {
            jdbc.execute("drop trigger reject_adjustment_submission_audit on audit_logs");
            jdbc.execute("drop function reject_adjustment_submission_audit()");
        }
        assertThat(fingerprints(tables)).isEqualTo(before);
        assertThat(raceTransferWrites(
                post(path + "/submit"), admin, Map.of("version", 0),
                patch(path), admin, Map.of("version", 0, "note", "Competing edit")))
                .containsExactlyInAnyOrder(200, 409);
        var current = call(get(path), admin, null, 200);
        long version = current.at("/document/version").asLong();
        if (current.at("/document/status").asText().equals("DRAFT")) {
            call(post(path + "/submit"), admin, Map.of("version", version), 200);
            version++;
        }
        String checker = login(account("ADMIN"));
        assertThat(raceTransferWrites(
                post(path + "/approve"), checker, Map.of("version", version),
                post(path + "/cancel"), admin, Map.of("version", version, "reason", "Competing cancellation")))
                .containsExactlyInAnyOrder(200, 409);
        assertThat(call(get(path), admin, null, 200).at("/document/version").asLong()).isEqualTo(version + 1);
        assertThat(inventory()).isEqualTo(economicBefore);
    }

    @Test
    void adjustmentPostingAppliesApprovedIncreaseAndWeightedDecreaseWithExactDepletion() throws Exception {
        long balance = valuedBalance();
        long location = balanceLocation(balance);
        long mixed = confirmedAdjustment(List.of(adjustmentPostingLine(location, 20, "75000"),
                adjustmentPostingLine(location, 30, null)));
        var key = UUID.randomUUID();
        var receipt = postAdjustment(mixed, key, admin, 2, 200);
        assertThat(receipt.at("/status").asText()).isEqualTo("COMPLETED");
        assertThat(receipt.at("/lines/0/movements/0/signedBaseQuantity").asInt()).isEqualTo(20);
        assertThat(receipt.at("/lines/1/movements/0/signedBaseQuantity").asInt()).isEqualTo(-30);
        assertThat(receipt.toString()).doesNotContain("75000", "currency", "unitCost", "valueDelta");
        assertTransferPool(warehouse, "90", "4875000");
        assertThat(jdbc.queryForList("""
                select e.value_delta from stock_posting_evidence e join stock_movements m on m.id=e.movement_id
                where m.ref_type='STOCK_ADJUSTMENT' and m.ref_id=? order by m.ref_line_id
                """, BigDecimal.class, mixed)).containsExactly(new BigDecimal("1500000.000000000000"),
                new BigDecimal("-1625000.000000000000"));
        assertThat(postAdjustment(mixed, key, admin, 2, 200)).isEqualTo(receipt);
        postAdjustment(mixed, key, admin, 3, 409);
        long depletion = confirmedAdjustment(List.of(adjustmentPostingLine(location, 90, null)));
        postAdjustment(depletion, key, admin, 2, 409);
        postAdjustment(depletion, UUID.randomUUID(), admin, 2, 200);
        assertTransferPool(warehouse, "0", "0");
        long firstPoolWarehouse = transferWarehouse();
        long firstLocation = transferLocation(firstPoolWarehouse);
        long first = confirmedAdjustment(firstPoolWarehouse, List.of(adjustmentPostingLine(firstLocation, 3, "0.333333")));
        postAdjustment(first, UUID.randomUUID(), admin, 2, 200);
        assertTransferPool(firstPoolWarehouse, "3", "0.999999");
    }

    @Test
    void adjustmentPostingProtectsReservationsAndRechecksScopedReplayAuthority() throws Exception {
        long balance = valuedBalance();
        long location = balanceLocation(balance);
        long order = confirmedOrder(20);
        allocate(order, firstLine(order), balance, 20, UUID.randomUUID(), 200);
        long unsafe = confirmedAdjustment(List.of(adjustmentPostingLine(location, 5, "75000"),
                adjustmentPostingLine(location, 81, null)));
        var before = inventory();
        postAdjustment(unsafe, UUID.randomUUID(), admin, 2, 422);
        assertThat(inventory()).isEqualTo(before);

        long manager = account("WAREHOUSE_MANAGER");
        jdbc.update("insert into user_warehouse_access(user_id,warehouse_id,assigned_by) values (?,?,?)",
                manager, warehouse, manager);
        String token = login(manager);
        long increase = confirmedAdjustment(List.of(adjustmentPostingLine(location, 2, "75000")));
        var key = UUID.randomUUID();
        postAdjustment(increase, key, token, 2, 403);
        var posted = postAdjustment(increase, key, admin, 2, 200);
        assertThat(postAdjustment(increase, key, token, 2, 200)).isEqualTo(posted);

        long decrease = confirmedAdjustment(List.of(adjustmentPostingLine(location, 82, null)));
        postAdjustment(decrease, UUID.randomUUID(), token, 2, 200);
        assertThat(jdbc.queryForObject("select quantity_on_hand from stock_balances where id=?", BigDecimal.class, balance))
                .isEqualByComparingTo("20");
        assertThat(jdbc.queryForObject("select quantity_reserved from stock_balances where id=?", BigDecimal.class, balance))
                .isEqualByComparingTo("20");
        jdbc.update("delete from user_warehouse_access where user_id=? and warehouse_id=?", manager, warehouse);
        postAdjustment(increase, key, token, 2, 404);
        call(post("/api/v1/auth/logout"), token, null, 200);
        postAdjustment(increase, key, token, 2, 401);
    }

    @Test
    void adjustmentPostingSerializesReplayAndSharedReceiptValuation() throws Exception {
        long opening = valuedBalance();
        long location = balanceLocation(opening);
        long adjustment = confirmedAdjustment(List.of(adjustmentPostingLine(location, 20, "75000")));
        var key = UUID.randomUUID();
        assertThat(raceTransferPosting(adjustmentPostRequest(adjustment, key), adjustmentPostRequest(adjustment, key)))
                .containsExactly(200, 200);
        assertThat(id("select count(*) from stock_movements where ref_type='STOCK_ADJUSTMENT' and ref_id=?", adjustment))
                .isEqualTo(1);
        long next = confirmedAdjustment(List.of(adjustmentPostingLine(location, 2, "25000")));
        long receipt = prepareReceipt(List.of(line(unit, 5, 70000)), List.of(location), List.of(5));
        var purchase = post("/api/v1/goods-receipts/" + receipt + "/post").header("Idempotency-Key", UUID.randomUUID().toString());
        assertThat(raceTransferPosting(adjustmentPostRequest(next, UUID.randomUUID()), purchase))
                .containsExactly(200, 200);
        assertTransferPool(warehouse, "127", "6900000");
    }

    @Test
    void adjustmentPostingRollsBackInjectedFailuresAndRejectsIncompleteDatabaseEvidence() throws Exception {
        long location = balanceLocation(valuedBalance());
        long adjustment = confirmedAdjustment(List.of(adjustmentPostingLine(location, 2, "75000"),
                adjustmentPostingLine(location, 1, null)));
        var key = UUID.randomUUID();
        var tables = List.of("stock_adjustments", "stock_adjustment_items", "audit_logs",
                "stock_adjustment_posting_operations");
        var before = fingerprints(tables);
        var economicBefore = inventory();
        assertThatThrownBy(() -> jdbc.update("""
                update stock_adjustments set status='COMPLETED', version=version+1,
                    updated_by=approved_by, updated_at=statement_timestamp() where id=?
                """, adjustment)).hasStackTraceContaining("Incomplete supported adjustment posting");

        jdbc.execute("""
                create function reject_adjustment_test_effect() returns trigger language plpgsql as $$
                begin
                    if tg_table_name='stock_posting_evidence' then
                        if new.value_delta < 0 then raise exception 'isolated adjustment posting failure'; end if;
                    elsif tg_table_name='stock_adjustment_posting_operations' then
                        raise exception 'isolated adjustment posting failure';
                    elsif new.action='STOCK_ADJUSTMENT_POSTED' then
                        raise exception 'isolated adjustment posting failure';
                    end if;
                    return new;
                end;
                $$;
                """);
        try {
            for (String table : List.of("stock_posting_evidence", "stock_adjustment_posting_operations", "audit_logs")) {
                jdbc.execute("create trigger reject_adjustment_test_effect before insert on " + table
                        + " for each row execute function reject_adjustment_test_effect()");
                try {
                    assertThatThrownBy(() -> postAdjustment(adjustment, key, admin, 2, 200))
                            .hasStackTraceContaining("isolated adjustment posting failure");
                } finally {
                    jdbc.execute("drop trigger reject_adjustment_test_effect on " + table);
                }
                assertThat(fingerprints(tables)).isEqualTo(before);
                assertThat(inventory()).isEqualTo(economicBefore);
            }
        } finally {
            jdbc.execute("drop function reject_adjustment_test_effect()");
        }
        postAdjustment(adjustment, key, admin, 2, 200);
        assertThatThrownBy(() -> jdbc.update("delete from stock_adjustment_posting_operations where adjustment_id=?", adjustment))
                .isInstanceOf(org.springframework.dao.DataAccessException.class);
    }

    private Map<String, Object> adjustmentPostingLine(long location, int quantity, String cost) {
        var line = adjustmentLine(location, unit, cost == null ? "DECREASE" : "INCREASE");
        line.put("enteredQuantity", quantity);
        if (cost != null) {
            line.put("positiveUnitCost", new BigDecimal(cost));
        }
        return line;
    }

    private long confirmedAdjustment(List<Map<String, Object>> lines) throws Exception {
        return confirmedAdjustment(warehouse, lines);
    }

    private long confirmedAdjustment(long owner, List<Map<String, Object>> lines) throws Exception {
        long document = call(post(ADJUSTMENTS), admin,
                Map.of("warehouseId", owner, "reason", "Posting test count", "lines", lines), 201)
                .at("/document/id").asLong();
        String path = ADJUSTMENTS + "/" + document;
        call(post(path + "/submit"), admin, Map.of("version", 0), 200);
        call(post(path + "/approve"), login(account("ADMIN")), Map.of("version", 1), 200);
        return document;
    }

    private MockHttpServletRequestBuilder adjustmentPostRequest(long adjustment, UUID key) {
        return post(ADJUSTMENTS + "/" + adjustment + "/post").header("Idempotency-Key", key.toString());
    }

    private JsonNode postAdjustment(long adjustment, UUID key, String token, long version, int expected) throws Exception {
        return call(adjustmentPostRequest(adjustment, key), token, Map.of("version", version), expected);
    }

    @Test
    void task9ReconciliationChecksCompleteTransfersAndSignedAdjustmentsBeforePaging() throws Exception {
        long source = balanceLocation(valuedBalance());
        long destinationWarehouse = transferWarehouse();
        long destination = transferLocation(destinationWarehouse);
        long transfer = confirmedTransfer(warehouse, destinationWarehouse, List.of(postingLine(source, destination, 10)));
        postTransfer(transfer, UUID.randomUUID(), admin, 2, 200);
        String route = TRANSFERS + "/" + transfer + "/reconciliation";
        var before = task9ReconciliationFingerprints();
        var first = call(get(route).param("limit", "1"), admin, null, 200);
        assertThat(first.path("reconciliationStatus").asText()).isEqualTo("VERIFIED");
        assertThat(first.at("/lines/0/legs/0/verifiedSignedQuantity").asInt()).isEqualTo(-10);
        assertThat(first.at("/lines/0/legs/1/verifiedSignedQuantity").asInt()).isEqualTo(10);
        assertThat(first.at("/lines/0/legs/0/financial/valueDelta").decimalValue()).isEqualByComparingTo("-500000");
        assertThat(first.at("/lines/0/legs/1/financial/valueDelta").decimalValue()).isEqualByComparingTo("500000");
        var second = call(get(route).param("limit", "1").param("afterMovementId", first.path("nextAfterId").asText()),
                admin, null, 200);
        assertThat(second.path("lines")).isEqualTo(first.path("lines"));
        assertThat(second.path("movements").size()).isEqualTo(1);
        assertThat(second.path("nextAfterId").isNull()).isTrue();
        long manager = account("WAREHOUSE_MANAGER");
        jdbc.update("insert into user_warehouse_access(user_id,warehouse_id,assigned_by) values (?,?,?)",
                manager, warehouse, manager);
        String scoped = login(manager);
        call(get(route), scoped, null, 404);
        jdbc.update("insert into user_warehouse_access(user_id,warehouse_id,assigned_by) values (?,?,?)",
                manager, destinationWarehouse, manager);
        var redacted = call(get(route), scoped, null, 200);
        assertThat(redacted.path("reconciliationStatus")).isEqualTo(first.path("reconciliationStatus"));
        assertThat(redacted.at("/lines/0/legs/0").has("financial")).isFalse();
        call(get(route).param("financial", "true"), scoped, null, 400);
        call(get(route).param("limit", "1", "2"), scoped, null, 400);
        call(get(route).param("afterMovementId", "0"), scoped, null, 400);
        call(get(route), login(account("VIEWER")), null, 403);
        assertThat(task9ReconciliationFingerprints()).isEqualTo(before);

        long same = confirmedTransfer(warehouse, warehouse, List.of(postingLine(source, location(), 2)));
        postTransfer(same, UUID.randomUUID(), admin, 2, 200);
        var neutral = call(get(TRANSFERS + "/" + same + "/reconciliation"), admin, null, 200);
        assertThat(neutral.at("/lines/0/legs/0/financial/valueDelta").decimalValue()).isEqualByComparingTo("0");
        assertThat(neutral.at("/lines/0/legs/1/financial/valueDelta").decimalValue()).isEqualByComparingTo("0");

        long adjustment = confirmedAdjustment(List.of(adjustmentPostingLine(source, 2, "20000"),
                adjustmentPostingLine(source, 1, null)));
        postAdjustment(adjustment, UUID.randomUUID(), admin, 2, 200);
        var adjusted = call(get(ADJUSTMENTS + "/" + adjustment + "/reconciliation"), admin, null, 200);
        assertThat(adjusted.path("reconciliationStatus").asText()).isEqualTo("VERIFIED");
        assertThat(adjusted.at("/lines/0/legs/0/financial/valueDelta").decimalValue()).isEqualByComparingTo("40000");
        assertThat(adjusted.at("/lines/1/legs/0/verifiedSignedQuantity").asInt()).isEqualTo(-1);
    }

    @Test
    void task9ReconciliationSeparatesMissingContradictoryAndMonetaryEvidence() throws Exception {
        long source = balanceLocation(valuedBalance());
        long destinationWarehouse = transferWarehouse();
        long destination = transferLocation(destinationWarehouse);
        long transfer = confirmedTransfer(warehouse, destinationWarehouse, List.of(postingLine(source, destination, 10)));
        var posted = postTransfer(transfer, UUID.randomUUID(), admin, 2, 200);
        long outgoing = posted.at("/lines/0/movements/0/movementId").asLong();
        long incoming = posted.at("/lines/0/movements/1/movementId").asLong();
        String route = TRANSFERS + "/" + transfer + "/reconciliation";
        jdbc.execute("alter table stock_posting_evidence disable trigger stock_posting_evidence_append_only");
        try {
            jdbc.update("update stock_posting_evidence set value_delta=value_delta+1 where movement_id=?", incoming);
            var monetary = call(get(route), admin, null, 200);
            assertThat(monetary.path("reconciliationStatus").asText()).isEqualTo("VERIFIED");
            assertThat(monetary.at("/lines/0/legs/1/financial/financialEvidenceStatus").asText()).isEqualTo("DISCREPANCY");
            jdbc.update("delete from stock_posting_evidence where movement_id=?", outgoing);
        } finally {
            jdbc.execute("alter table stock_posting_evidence enable trigger stock_posting_evidence_append_only");
        }
        var missing = call(get(route).param("afterMovementId", Long.toString(incoming)), admin, null, 200);
        assertThat(missing.path("reconciliationStatus").asText()).isEqualTo("INSUFFICIENT_EVIDENCE");
        assertThat(missing.path("movements").isEmpty()).isTrue();
        assertThat(missing.at("/lines/0/legs/0/verifiedSignedQuantity").isNull()).isTrue();

        jdbc.execute("alter table stock_movements disable trigger stock_movements_append_only");
        try {
            jdbc.update("update stock_movements set quantity=quantity+1 where id=?", incoming);
            assertThat(call(get(route).param("limit", "1"), admin, null, 200)
                    .path("reconciliationStatus").asText()).isEqualTo("DISCREPANCY");
        } finally {
            jdbc.execute("alter table stock_movements enable trigger stock_movements_append_only");
        }

        long adjustment = confirmedAdjustment(List.of(adjustmentPostingLine(source, 2, "20000")));
        postAdjustment(adjustment, UUID.randomUUID(), admin, 2, 200);
        jdbc.execute("alter table stock_adjustment_posting_operations disable trigger stock_adjustment_posting_operations_append_only");
        try {
            jdbc.update("delete from stock_adjustment_posting_operations where adjustment_id=?", adjustment);
            assertThat(call(get(ADJUSTMENTS + "/" + adjustment + "/reconciliation"), admin, null, 200)
                    .path("reconciliationStatus").asText()).isEqualTo("INSUFFICIENT_EVIDENCE");
        } finally {
            jdbc.execute("alter table stock_adjustment_posting_operations enable trigger stock_adjustment_posting_operations_append_only");
        }
    }

    @Test
    void task9ReconciliationUsesOneReadOnlySnapshotDuringPosting() throws Exception {
        long source = balanceLocation(valuedBalance());
        long adjustment = confirmedAdjustment(List.of(adjustmentPostingLine(source, 2, "20000")));
        String route = ADJUSTMENTS + "/" + adjustment + "/reconciliation";
        var snapshot = new org.springframework.transaction.support.TransactionTemplate(transactions.getTransactionManager());
        snapshot.setReadOnly(true);
        snapshot.setIsolationLevel(org.springframework.transaction.TransactionDefinition.ISOLATION_REPEATABLE_READ);
        try (var pool = Executors.newSingleThreadExecutor()) {
            snapshot.executeWithoutResult(tx -> {
                assertThat(jdbc.queryForObject("show transaction_read_only", String.class)).isEqualTo("on");
                assertThat(jdbc.queryForObject("select status from stock_adjustments where id=?", String.class, adjustment))
                        .isEqualTo("CONFIRMED");
                try {
                    pool.submit(() -> postAdjustment(adjustment, UUID.randomUUID(), admin, 2, 200)).get(10, TimeUnit.SECONDS);
                    var view = call(get(route), admin, null, 200);
                    assertThat(view.path("status").asText()).isEqualTo("CONFIRMED");
                    assertThat(view.path("reconciliationStatus").asText()).isEqualTo("VERIFIED");
                    assertThat(view.path("movements").isEmpty()).isTrue();
                    assertThat(view.at("/lines/0/legs/0/verifiedSignedQuantity").asInt()).isZero();
                } catch (Exception error) {
                    throw new IllegalStateException(error);
                }
            });
        }
        var current = call(get(route), admin, null, 200);
        assertThat(current.path("status").asText()).isEqualTo("COMPLETED");
        assertThat(current.path("movements").size()).isEqualTo(1);
    }

    @Test
    void task9ReconciliationUsesTargetKeysWithDeepLegacyAndUnrelatedHistory() {
        transactions.executeWithoutResult(tx -> {
            int targetRows = 1200;
            int unrelatedRows = 25000;
            long location = location();
            long actor = account("ADMIN");
            long legacy = id("insert into stock_adjustments(code,warehouse_id,reason) values (?,?,'Historical count') returning id",
                    code(), warehouse);
            long unrelated = id("insert into stock_adjustments(code,warehouse_id,reason) values (?,?,'Unrelated count') returning id",
                    code(), warehouse);
            jdbc.update("""
                    insert into stock_movements(warehouse_id,location_id,product_id,movement_type,quantity,unit_cost,
                        ref_type,ref_id,ref_line_id,posting_key,created_by)
                    select ?,?,?,'ADJUSTMENT',1,0,'STOCK_ADJUSTMENT',?,n,'phase96-other:' || ? || ':' || n,?
                    from generate_series(1,?) n
                    """, warehouse, location, product, unrelated, unrelated, actor, unrelatedRows);
            jdbc.update("""
                    with lines as (
                        insert into stock_adjustment_items(stock_adjustment_id,warehouse_id,location_id,product_id,
                            system_quantity,counted_quantity)
                        select ?,?,?,?,3,4 from generate_series(1,?) returning id
                    )
                    insert into stock_movements(warehouse_id,location_id,product_id,movement_type,quantity,unit_cost,
                        ref_type,ref_id,ref_line_id,posting_key,created_by)
                    select ?,?,?,'ADJUSTMENT',1,0,'STOCK_ADJUSTMENT',?,id,'phase96-target:' || id,? from lines
                    """, legacy, warehouse, location, product, targetRows, warehouse, location, product, legacy, actor);
            jdbc.update("insert into inventory_valuation_currency(currency) values ('VND') on conflict do nothing");
            jdbc.update("""
                    insert into stock_posting_evidence(movement_id,original_quantity,original_unit_id,base_unit_id,
                        factor,direction,currency,value_delta)
                    select id,1,?,?,1,'IDENTITY','VND',0 from stock_movements
                    where ref_type='STOCK_ADJUSTMENT' and ref_id=?
                    """, unit, unit, unrelated);
            jdbc.execute("analyze stock_movements, stock_posting_evidence");
            long cursor = id("""
                    select id from stock_movements where ref_type='STOCK_ADJUSTMENT' and ref_id=?
                    order by id offset 600 limit 1
                    """, legacy);
            String evidencePlan = jdbc.queryForObject("""
                    explain (analyze,buffers,format json)
                    select m.id,e.original_quantity from stock_movements m left join stock_posting_evidence e on e.movement_id=m.id
                    where m.ref_type='STOCK_ADJUSTMENT' and m.ref_id=?
                    """, String.class, legacy);
            assertThat(evidencePlan).contains("uq_stock_movements_2");
            String pagePlan = jdbc.queryForObject("""
                    explain (analyze,buffers,format json)
                    select id,ref_line_id,movement_type,warehouse_id,location_id,quantity,created_at
                    from stock_movements where ref_type='STOCK_ADJUSTMENT' and ref_id=? and warehouse_id=?
                        and id>? order by id limit 21
                    """, String.class, legacy, warehouse, cursor);
            var evidence = json.readTree(evidencePlan).get(0);
            var page = json.readTree(pagePlan).get(0);
            assertThat(evidence.at("/Plan/Actual Rows").asInt()).isEqualTo(targetRows);
            assertThat(page.at("/Plan/Actual Rows").asInt()).isEqualTo(21);
            System.out.printf("PHASE96 target=%d unrelated=%d evidence_ms=%.3f page_ms=%.3f page_rows=%d%n",
                    targetRows, unrelatedRows, evidence.path("Execution Time").asDouble(), page.path("Execution Time").asDouble(),
                    page.at("/Plan/Actual Rows").asInt());
            try {
                var view = call(get(ADJUSTMENTS + "/" + legacy + "/reconciliation").param("afterMovementId", Long.toString(cursor)),
                        admin, null, 200);
                assertThat(view.path("reconciliationStatus").asText()).isEqualTo("INSUFFICIENT_EVIDENCE");
                assertThat(view.path("lines").size()).isEqualTo(targetRows);
                assertThat(view.path("movements").size()).isEqualTo(20);
                assertThat(view.at("/lines/0/legs/0/expectedSignedQuantity").isNull()).isTrue();
                assertThat(view.at("/lines/0/legs/0/financial/valueDelta").isNull()).isTrue();
            } catch (Exception error) {
                throw new IllegalStateException(error);
            }
            tx.setRollbackOnly();
        });
    }

    private List<String> task9ReconciliationFingerprints() {
        var states = new ArrayList<>(fingerprints(List.of("stock_transfers", "stock_transfer_items", "stock_adjustments", "stock_adjustment_items",
                "stock_movements", "stock_posting_evidence", "stock_balances", "stock_reservations", "inventory_valuations",
                "stock_transfer_posting_operations", "stock_adjustment_posting_operations")));
        states.add(jdbc.queryForObject("""
                select md5(coalesce(string_agg(to_jsonb(a)::text,'' order by id),'')) from audit_logs a
                where entity_type in ('STOCK_TRANSFER','STOCK_ADJUSTMENT')
                """, String.class));
        return states;
    }

    @Test
    void task9SecurityMatrixChecksEveryRouteForAllSixRoles() throws Exception {
        long source = balanceLocation(valuedBalance());
        long otherWarehouse = transferWarehouse();
        long target = transferLocation(otherWarehouse);
        long transferred = confirmedTransfer(warehouse, otherWarehouse, List.of(postingLine(source, target, 5)));
        long adjusted = confirmedAdjustment(List.of(adjustmentPostingLine(source, 2, "12345.654321")));
        UUID transferKey = UUID.randomUUID();
        UUID adjustmentKey = UUID.randomUUID();
        var transferReceipt = postTransfer(transferred, transferKey, admin, 2, 200);
        var adjustmentReceipt = postAdjustment(adjusted, adjustmentKey, admin, 2, 200);
        String transferPath = TRANSFERS + "/" + transferred;
        String adjustmentPath = ADJUSTMENTS + "/" + adjusted;
        String missingTransfer = TRANSFERS + "/" + Long.MAX_VALUE;
        String missingAdjustment = ADJUSTMENTS + "/" + Long.MAX_VALUE;
        var version = Map.of("version", 0);
        var cancel = Map.of("version", 0, "reason", "Audit probe");
        Set<String> read = Set.of("ADMIN", "WAREHOUSE_MANAGER", "STOREKEEPER", "WAREHOUSE_STAFF", "ACCOUNTANT");
        Set<String> create = Set.of("ADMIN", "WAREHOUSE_MANAGER", "STOREKEEPER", "WAREHOUSE_STAFF");
        Set<String> check = Set.of("ADMIN", "WAREHOUSE_MANAGER");
        Set<String> transferComplete = Set.of("ADMIN", "WAREHOUSE_MANAGER", "STOREKEEPER");
        record Probe(java.util.function.Supplier<MockHttpServletRequestBuilder> request, Object body,
                     Set<String> admitted, int expected) {}
        var probes = List.of(
                new Probe(() -> get(TRANSFERS), null, read, 200),
                new Probe(() -> get(transferPath), null, read, 200),
                new Probe(() -> post(TRANSFERS), Map.of("sourceWarehouseId", warehouse, "destinationWarehouseId", otherWarehouse,
                        "lines", List.of(transferLine(Long.MAX_VALUE, target, unit))), create, 422),
                new Probe(() -> patch(missingTransfer), version, create, 404),
                new Probe(() -> post(missingTransfer + "/submit"), version, create, 404),
                new Probe(() -> post(missingTransfer + "/approve"), version, check, 404),
                new Probe(() -> post(missingTransfer + "/cancel"), cancel, create, 404),
                new Probe(() -> transferPostRequest(transferred, transferKey), Map.of("version", 2), transferComplete, 200),
                new Probe(() -> get(transferPath + "/reconciliation"), null, read, 200),
                new Probe(() -> get(ADJUSTMENTS), null, read, 200),
                new Probe(() -> get(adjustmentPath), null, read, 200),
                new Probe(() -> post(ADJUSTMENTS), adjustmentDraft(adjustmentLine(Long.MAX_VALUE, unit, "DECREASE")), create, 422),
                new Probe(() -> patch(missingAdjustment), version, create, 404),
                new Probe(() -> post(missingAdjustment + "/submit"), version, create, 404),
                new Probe(() -> post(missingAdjustment + "/approve"), version, check, 404),
                new Probe(() -> post(missingAdjustment + "/cancel"), cancel, create, 404),
                new Probe(() -> adjustmentPostRequest(adjusted, adjustmentKey), Map.of("version", 2), check, 200),
                new Probe(() -> get(adjustmentPath + "/reconciliation"), null, read, 200));
        var before = task9ReconciliationFingerprints();
        var economicBefore = inventory();
        for (var probe : probes) {
            call(probe.request().get(), null, probe.body(), 401);
        }
        long assigner = account("ADMIN");
        for (String role : List.of("ADMIN", "WAREHOUSE_MANAGER", "STOREKEEPER", "WAREHOUSE_STAFF", "ACCOUNTANT", "VIEWER")) {
            long user = account(role);
            for (long scoped : List.of(warehouse, otherWarehouse)) {
                jdbc.update("insert into user_warehouse_access(user_id,warehouse_id,assigned_by) values (?,?,?)",
                        user, scoped, assigner);
            }
            String token = login(user);
            for (var probe : probes) {
                call(probe.request().get(), token, probe.body(), probe.admitted().contains(role) ? probe.expected() : 403);
            }
            long movement = transferReceipt.at("/lines/0/movements/0/movementId").asLong();
            var inventoryMovement = call(get("/api/v1/inventory/movements/" + movement), token, null, 200);
            assertThat(inventoryMovement.path("sourceId").asLong()).isEqualTo(read.contains(role) ? transferred : 0);
            assertThat(inventoryMovement.has("unitCost")).isFalse();
            long adjustmentMovement = adjustmentReceipt.at("/lines/0/movements/0/movementId").asLong();
            var inventoryAdjustment = call(get("/api/v1/inventory/movements/" + adjustmentMovement), token, null, 200);
            assertThat(inventoryAdjustment.path("sourceId").asLong()).isEqualTo(read.contains(role) ? adjusted : 0);
            assertThat(inventoryAdjustment.has("unitCost")).isFalse();
            if (read.contains(role)) {
                boolean financial = role.equals("ADMIN") || role.equals("ACCOUNTANT");
                assertThat(call(get(adjustmentPath), token, null, 200).at("/lines/0").has("financial")).isEqualTo(financial);
                assertThat(call(get(adjustmentPath + "/reconciliation"), token, null, 200)
                        .at("/lines/0/legs/0").has("financial")).isEqualTo(financial);
            }
            if (check.contains(role)) {
                assertThat(postAdjustment(adjusted, adjustmentKey, token, 2, 200)).isEqualTo(adjustmentReceipt);
                String mismatch = adjustmentConflictBody(adjusted, adjustmentKey, token, 3);
                String fresh = adjustmentConflictBody(adjusted, UUID.randomUUID(), token, 2);
                assertThat(json.readTree(mismatch).path("message")).isEqualTo(json.readTree(fresh).path("message"));
            }
            if (role.equals("WAREHOUSE_MANAGER")) {
                long roleId = id("select id from roles where code='WAREHOUSE_MANAGER'");
                long grantId = id("select id from permissions where code='STOCK_TRANSFER_READ'");
                jdbc.update("delete from role_permissions where role_id=? and permission_id=?", roleId, grantId);
                try {
                    call(get(transferPath), token, null, 403);
                    call(get(transferPath + "/reconciliation"), token, null, 403);
                    assertThat(call(get("/api/v1/inventory/movements/" + movement), token, null, 200)
                            .path("sourceId").asLong()).isZero();
                } finally {
                    jdbc.update("insert into role_permissions(role_id,permission_id) values (?,?)", roleId, grantId);
                }
                jdbc.update("delete from user_warehouse_access where user_id=? and warehouse_id=?", user, otherWarehouse);
                call(get(transferPath), token, null, 404);
                call(get(transferPath + "/reconciliation"), token, null, 404);
                postTransfer(transferred, transferKey, token, 2, 404);
                postTransfer(transferred, UUID.randomUUID(), token, 2, 404);
            }
        }
        assertThat(task9ReconciliationFingerprints()).isEqualTo(before);
        assertThat(inventory()).isEqualTo(economicBefore);
    }

    private String adjustmentConflictBody(long id, UUID operation, String token, int version) throws Exception {
        return mvc.perform(adjustmentPostRequest(id, operation).header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(Map.of("version", version))))
                .andExpect(status().isConflict()).andReturn().getResponse().getContentAsString();
    }

    @Test
    void task9SecurityRechecksRevokedSessionsAfterDocumentAdmissionWait() throws Exception {
        long source = location();
        long target = location();
        long transfer = call(post(TRANSFERS), admin, Map.of("sourceWarehouseId", warehouse,
                "destinationWarehouseId", warehouse, "lines", List.of(transferLine(source, target, unit))), 201)
                .at("/document/id").asLong();
        long adjustment = call(post(ADJUSTMENTS), admin, adjustmentDraft(adjustmentLine(source, unit, "DECREASE")), 201)
                .at("/document/id").asLong();
        var before = task9ReconciliationFingerprints();
        var economicBefore = inventory();
        for (var fixture : Map.of("stock_transfers", transfer, "stock_adjustments", adjustment).entrySet()) {
            String table = fixture.getKey();
            long document = fixture.getValue();
            String route = (table.equals("stock_transfers") ? TRANSFERS : ADJUSTMENTS) + "/" + document;
            long actor = account("WAREHOUSE_MANAGER");
            jdbc.update("insert into user_warehouse_access(user_id,warehouse_id,assigned_by) values (?,?,?)",
                    actor, warehouse, actor);
            String token = login(actor);
            try (var pool = Executors.newSingleThreadExecutor()) {
                var start = new CountDownLatch(1);
                var waiting = pool.submit(() -> transferRaceStatus(start, post(route + "/submit"), token, Map.of("version", 0)));
                transactions.executeWithoutResult(tx -> {
                    jdbc.queryForObject("select id from " + table + " where id=? for update", Long.class, document);
                    start.countDown();
                    awaitTransferLock("%FROM " + table + "%FOR UPDATE%", 1);
                    jdbc.update("update refresh_tokens set revoked_at=now() where user_id=? and revoked_at is null", actor);
                });
                assertThat(waiting.get(10, TimeUnit.SECONDS)).isEqualTo(403);
            }
            call(get(route), token, null, 401);
        }
        assertThat(task9ReconciliationFingerprints()).isEqualTo(before);
        assertThat(inventory()).isEqualTo(economicBefore);
    }

    @Test
    void task9SecurityRejectsAmbiguousAndCoercedMutationInputs() throws Exception {
        long start = location();
        long end = location();
        String transferBody = json.writeValueAsString(Map.of("sourceWarehouseId", warehouse,
                "destinationWarehouseId", warehouse, "lines", List.of(transferLine(start, end, unit))));
        var line = adjustmentPostingLine(start, 2, "17.500001");
        String adjustmentBody = json.writeValueAsString(adjustmentDraft(line));
        var before = task9ReconciliationFingerprints();
        var economicBefore = inventory();
        for (String malformed : List.of(
                transferBody.replace("\"enteredQuantity\":1", "\"enteredQuantity\":\"1\""),
                transferBody.replace("\"enteredQuantity\":1", "\"enteredQuantity\":1,\"enteredQuantity\":2"),
                transferBody.replace("\"enteredQuantity\":1", "\"enteredQuantity\":0.0000001"),
                transferBody.replace("\"enteredQuantity\":1", "\"enteredQuantity\":-1"),
                transferBody.replace("\"sourceWarehouseId\":" + warehouse, "\"sourceWarehouseId\":1.5"))) {
            rejectTask9Request(post(TRANSFERS), malformed);
        }
        for (String malformed : List.of(
                adjustmentBody.replace("\"enteredQuantity\":2", "\"enteredQuantity\":\"2\""),
                adjustmentBody.replace("\"direction\":\"INCREASE\"", "\"direction\":0"),
                adjustmentBody.replace("\"direction\":\"INCREASE\"", "\"direction\":\"0\""),
                adjustmentBody.replace("\"positiveUnitCost\":17.500001", "\"positiveUnitCost\":\"17.500001\""),
                adjustmentBody.replace("\"positiveUnitCost\":17.500001", "\"positiveUnitCost\":17.5000001"),
                adjustmentBody.replace("\"positiveUnitCost\":17.500001", "\"positiveUnitCost\":null"))) {
            rejectTask9Request(post(ADJUSTMENTS), malformed);
        }
        for (String family : List.of(TRANSFERS, ADJUSTMENTS)) {
            rejectTask9Request(patch(family + "/1"), "{\"version\":0,\"version\":1}");
            rejectTask9Request(patch(family + "/1"), "{\"version\":9223372036854775808}");
            rejectTask9Request(post(family + "/1/post").header("Idempotency-Key", "00000000-0000-0000-0000-000000000000"),
                    "{\"version\":0}");
            String key = UUID.randomUUID().toString();
            rejectTask9Request(post(family + "/1/post").header("Idempotency-Key", key, key), "{\"version\":0}");
            rejectTask9Request(post(family + "/1/post").header("Idempotency-Key", key), "{\"version\":0.0}");
        }
        assertThat(task9ReconciliationFingerprints()).isEqualTo(before);
        assertThat(inventory()).isEqualTo(economicBefore);
    }

    private void rejectTask9Request(MockHttpServletRequestBuilder request, String body) throws Exception {
        mvc.perform(request.header("Authorization", "Bearer " + admin).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.data").isEmpty());
    }

    @Test
    void task9SecurityMasksHistoricalAdjustmentReferencesOutsideDocumentScope() throws Exception {
        long otherWarehouse = transferWarehouse();
        long local = location();
        long actor = account("WAREHOUSE_STAFF");
        long document = id("insert into stock_adjustments(code,warehouse_id,reason) values (?,?,'Historical count') returning id",
                code(), otherWarehouse);
        String key = "historical-adjustment-" + document;
        long movement = id("""
                insert into stock_movements(warehouse_id,location_id,product_id,movement_type,quantity,unit_cost,
                    ref_type,ref_id,ref_line_id,posting_key,created_by)
                values (?,?,?,'ADJUSTMENT',1,0,'STOCK_ADJUSTMENT',?,1,?,?) returning id
                """, warehouse, local, product, document, key, actor);
        jdbc.update("insert into user_warehouse_access(user_id,warehouse_id,assigned_by) values (?,?,?)", actor, warehouse, actor);
        String token = login(actor);
        String path = "/api/v1/inventory/movements";
        var localMovement = call(get(path + "/" + movement), token, null, 200);
        assertThat(localMovement.path("quantity").asInt()).isEqualTo(1);
        assertThat(localMovement.path("sourceId").asLong()).isZero();
        assertThat(localMovement.path("postingKey").asText("")).isEmpty();
        assertThat(call(get(path).param("sourceType", "STOCK_ADJUSTMENT").param("sourceId", Long.toString(document)),
                token, null, 200).path("totalElements").asLong()).isZero();
        assertThat(call(get(path).param("postingKey", key), token, null, 200).path("totalElements").asLong()).isZero();
        call(get(ADJUSTMENTS + "/" + document + "/reconciliation"), token, null, 404);
    }

    @Test
    void phase98FirstAdjustmentAndReceiptShareInitialPoolAndBalance() throws Exception {
        long coordinate = location();
        long adjustment = confirmedAdjustment(List.of(adjustmentPostingLine(coordinate, 3, "0.333333")));
        long receipt = prepareReceipt(List.of(line(unit, 2, 11)), List.of(coordinate), List.of(2));
        UUID adjustmentKey = UUID.randomUUID();
        UUID receiptKey = UUID.randomUUID();
        assertThat(id("select count(*) from inventory_valuations where warehouse_id=? and product_id=?", warehouse, product))
                .isZero();
        whileProductWaits(() -> {
            var posted = postAdjustment(adjustment, adjustmentKey, admin, 2, 200);
            assertTransferPool(warehouse, "3", "0.999999");
            return posted;
        }, () -> postReceipt(receipt, receiptKey));
        assertTransferPool(warehouse, "5", "22.999999");
        assertThat(id("select count(*) from stock_balances where warehouse_id=? and product_id=? and location_id=?",
                warehouse, product, coordinate)).isEqualTo(1);
        assertThat(id("select count(*) from inventory_valuations where warehouse_id=? and product_id=?", warehouse, product))
                .isEqualTo(1);
        System.out.println("PHASE98 first adjustment and receipt: observed product wait, one pool and balance, quantity 5");
    }

    @Test
    void phase98OppositeDirectionTransfersUseCanonicalProductOrderForOppositeLines() throws Exception {
        long firstProduct = product;
        long firstOpening = valuedBalance();
        long firstSource = balanceLocation(firstOpening);
        long otherWarehouse = transferWarehouse();
        long firstTarget = transferLocation(otherWarehouse);
        seedTransferOpening(otherWarehouse, firstTarget, "30", "1000000.000000000003");
        product = id("insert into products(sku,name,base_unit_id) values (?, 'Second audit product', ?) returning id", code(), unit);
        long secondSource = balanceLocation(valuedBalance());
        long secondTarget = transferLocation(otherWarehouse);
        seedTransferOpening(otherWarehouse, secondTarget, "40", "2000000.000000000007");
        var outboundLines = List.of(task98TransferLine(firstSource, firstTarget, firstProduct, 13),
                task98TransferLine(secondSource, secondTarget, product, 17));
        var inboundLines = List.of(task98TransferLine(secondTarget, secondSource, product, 4),
                task98TransferLine(firstTarget, firstSource, firstProduct, 3));
        long outbound = confirmedTransfer(warehouse, otherWarehouse, outboundLines);
        long inbound = confirmedTransfer(otherWarehouse, warehouse, inboundLines);
        UUID outboundKey = UUID.randomUUID();
        UUID inboundKey = UUID.randomUUID();
        whileProductWaits(() -> postTransfer(outbound, outboundKey, admin, 2, 200),
                () -> postTransfer(inbound, inboundKey, admin, 2, 200));
        assertTask98CombinedPool(firstProduct, "130", "6000000.000000000003");
        assertTask98CombinedPool(product, "140", "7000000.000000000007");
        assertThat(id("""
                select count(*) from stock_movements where ref_type='STOCK_TRANSFER' and ref_id in (?,?)
                """, outbound, inbound)).isEqualTo(8);
        System.out.println("PHASE98 reverse multiline transfers: observed product wait, eight movements, exact pool totals");
    }

    @Test
    void phase98ReservationAndIssueSerializeAgainstAdjustmentDeductions() throws Exception {
        long balance = valuedBalance();
        long coordinate = balanceLocation(balance);
        long order = confirmedOrder(20);
        long line = firstLine(order);
        long blocked = confirmedAdjustment(List.of(adjustmentPostingLine(coordinate, 85, null)));
        UUID key = UUID.randomUUID();
        whileProductWaits(() -> allocate(order, line, balance, 20, key, 200),
                () -> postAdjustment(blocked, UUID.randomUUID(), admin, 2, 422));
        assertBalance(balance, "20");
        assertThat(id("select count(*) from stock_adjustment_posting_operations where adjustment_id=?", blocked)).isZero();
        long reservation = allocate(order, line, balance, 20, key, 200).at("/reservation/id").asLong();
        long owner = account("ADMIN");
        String preparer = login(owner);
        long issue = approvedIssue(order, owner, preparer, List.of(reservation), List.of(20));
        long adjustment = confirmedAdjustment(List.of(adjustmentPostingLine(coordinate, 75, null)));
        whileProductWaits(() -> issuePost(issue, UUID.randomUUID(), preparer, 2, 200),
                () -> postAdjustment(adjustment, UUID.randomUUID(), admin, 2, 200));
        assertIssueValue(balance, "5", "0", "250000");
        System.out.println("PHASE98 reservations and issue versus adjustment: observed product waits, rejection then quantity 5");
    }

    @Test
    void phase98DisjointDocumentsContendOnEachTask9ReplayNamespace() throws Exception {
        long firstWarehouse = warehouse;
        long firstSource = balanceLocation(valuedBalance());
        long firstDestination = transferWarehouse();
        long firstTransfer = confirmedTransfer(firstWarehouse, firstDestination,
                List.of(postingLine(firstSource, transferLocation(firstDestination), 10)));
        long firstAdjustment = confirmedAdjustment(List.of(adjustmentPostingLine(firstSource, 3, "15000")));

        warehouse = transferWarehouse();
        product = id("insert into products(sku,name,base_unit_id) values (?, 'Other UUID product', ?) returning id", code(), unit);
        long balance = valuedBalance();
        long secondSource = balanceLocation(balance);
        long secondDestination = transferWarehouse();
        long secondTransfer = confirmedTransfer(warehouse, secondDestination,
                List.of(postingLine(secondSource, transferLocation(secondDestination), 10)));
        long secondAdjustment = confirmedAdjustment(List.of(adjustmentPostingLine(secondSource, 4, "20000")));

        UUID key = UUID.randomUUID();
        whileLockWaits(() -> postTransfer(firstTransfer, key, admin, 2, 200),
                () -> postTransfer(secondTransfer, key, admin, 2, 409), "%insert into stock_transfer_posting_operations%");
        whileLockWaits(() -> postAdjustment(firstAdjustment, key, admin, 2, 200),
                () -> postAdjustment(secondAdjustment, key, admin, 2, 409), "%insert into stock_adjustment_posting_operations%");
        assertBalance(balance, "0");
        assertThat(id("select count(*) from inventory_valuations where warehouse_id=?", secondDestination)).isZero();
        assertThat(id("select version from stock_transfers where id=?", secondTransfer)).isEqualTo(2);
        assertThat(id("select version from stock_adjustments where id=?", secondAdjustment)).isEqualTo(2);
        assertThat(id("""
                select count(*) from stock_movements
                where (ref_type='STOCK_TRANSFER' and ref_id=?) or (ref_type='STOCK_ADJUSTMENT' and ref_id=?)
                """, secondTransfer, secondAdjustment)).isZero();
        assertThat(id("select count(*) from stock_transfer_posting_operations where operation_uuid=?", key)).isEqualTo(1);
        assertThat(id("select count(*) from stock_adjustment_posting_operations where operation_uuid=?", key)).isEqualTo(1);
        System.out.println("PHASE98 observed V38 and V40 unique-insert waits, one winner per namespace and rolled-back losers");
    }

    @Test
    void phase98ReceiptRechecksSessionGrantAndScopeAfterWarehouseWait() throws Exception {
        long coordinate = location();
        long receipt = prepareReceipt(List.of(line(unit, 2, 100)), List.of(coordinate), List.of(2));
        var before = inventory();
        var documents = List.of("purchase_orders", "goods_receipts", "goods_receipt_posting_operations");
        var documentBefore = fingerprints(documents);
        long role = id("select id from roles where code='WAREHOUSE_MANAGER'");
        long grantId = id("select id from permissions where code='GOODS_RECEIPT_COMPLETE'");
        for (String revocation : List.of("session", "grant", "scope")) {
            long operator = account("WAREHOUSE_MANAGER");
            jdbc.update("insert into user_warehouse_access(user_id,warehouse_id,assigned_by) values (?,?,?)",
                    operator, warehouse, operator);
            String token = login(operator);
            var request = post("/api/v1/goods-receipts/{id}/post", receipt)
                    .header("Idempotency-Key", UUID.randomUUID().toString());
            try (var executor = Executors.newSingleThreadExecutor()) {
                var start = new CountDownLatch(1);
                var future = executor.submit(() -> transferRaceStatus(start, request, token, Map.of("version", 2)));
                transactions.executeWithoutResult(tx -> {
                    jdbc.queryForObject("select id from warehouses where id=? for update", Long.class, warehouse);
                    start.countDown();
                    awaitTransferLock("%from warehouses%for update%", 1);
                    switch (revocation) {
                        case "session" -> jdbc.update("update refresh_tokens set revoked_at=now() where user_id=? and revoked_at is null",
                                operator);
                        case "grant" -> jdbc.update("delete from role_permissions where role_id=? and permission_id=?", role, grantId);
                        case "scope" -> jdbc.update("delete from user_warehouse_access where user_id=? and warehouse_id=?", operator, warehouse);
                        default -> throw new IllegalStateException(revocation);
                    }
                });
                assertThat(future.get(10, TimeUnit.SECONDS)).isEqualTo(403);
            } finally {
                if (revocation.equals("grant")) {
                    jdbc.update("insert into role_permissions(role_id,permission_id) values (?,?) on conflict do nothing", role, grantId);
                }
            }
            assertThat(inventory()).isEqualTo(before);
            assertThat(fingerprints(documents)).isEqualTo(documentBefore);
        }
        System.out.println("PHASE98 receipt warehouse wait: session, COMPLETE and scope revocations each denied with zero effects");
    }

    @Test
    void phase98Task9PostingRollsBackAtEveryEconomicAndDocumentBoundary() throws Exception {
        long coordinate = balanceLocation(valuedBalance());
        long toWarehouse = transferWarehouse();
        long toLocation = transferLocation(toWarehouse);
        seedTransferOpening(toWarehouse, toLocation, "20", "3000000");
        long transfer = confirmedTransfer(warehouse, toWarehouse, List.of(postingLine(coordinate, toLocation, 3)));
        long adjustment = confirmedAdjustment(List.of(adjustmentPostingLine(coordinate, 2, "15000")));
        jdbc.execute("""
                create function phase98_reject_effect() returns trigger language plpgsql as $$
                begin
                    raise exception 'phase98 injected boundary failure';
                end;
                $$;
                """);
        record Boundary(String table, String event) {}
        try {
            for (boolean isTransfer : List.of(true, false)) {
                String header = isTransfer ? "stock_transfers" : "stock_adjustments";
                String operation = isTransfer ? "stock_transfer_posting_operations" : "stock_adjustment_posting_operations";
                UUID key = UUID.randomUUID();
                var before = task9ReconciliationFingerprints();
                var inventoryBefore = inventory();
                for (var boundary : List.of(new Boundary("stock_movements", "insert"),
                        new Boundary("inventory_valuations", "update"), new Boundary("stock_posting_evidence", "insert"),
                        new Boundary(header, "update"), new Boundary("audit_logs", "insert"), new Boundary(operation, "insert"))) {
                    jdbc.execute("create trigger phase98_reject_effect before " + boundary.event() + " on " + boundary.table()
                            + " for each row execute function phase98_reject_effect()");
                    try {
                        assertThatThrownBy(() -> {
                            if (isTransfer) {
                                postTransfer(transfer, key, admin, 2, 200);
                            } else {
                                postAdjustment(adjustment, key, admin, 2, 200);
                            }
                        }).hasStackTraceContaining("phase98 injected boundary failure");
                    } finally {
                        jdbc.execute("drop trigger phase98_reject_effect on " + boundary.table());
                    }
                    assertThat(task9ReconciliationFingerprints()).isEqualTo(before);
                    assertThat(inventory()).isEqualTo(inventoryBefore);
                }
                if (isTransfer) {
                    postTransfer(transfer, key, admin, 2, 200);
                } else {
                    postAdjustment(adjustment, key, admin, 2, 200);
                }
            }
        } finally {
            jdbc.execute("drop function phase98_reject_effect()");
        }
        System.out.println("PHASE98 V38/V40: 12 injected failures preserved fingerprints and left both UUIDs reusable");
    }

    @Test
    void phase98TransferAndAdjustmentWaitOnI6701BeforeProduct() throws Exception {
        long source = balanceLocation(valuedBalance());
        long destination = transferWarehouse();
        long transfer = confirmedTransfer(warehouse, destination,
                List.of(postingLine(source, transferLocation(destination), 10)));
        long adjustment = confirmedAdjustment(List.of(adjustmentPostingLine(source, 3, "50000")));
        try (var executor = Executors.newFixedThreadPool(2)) {
            var start = new CountDownLatch(1);
            var first = executor.submit(() -> transferRaceStatus(start,
                    transferPostRequest(transfer, UUID.randomUUID()), admin, Map.of("version", 2)));
            var second = executor.submit(() -> transferRaceStatus(start,
                    adjustmentPostRequest(adjustment, UUID.randomUUID()), admin, Map.of("version", 2)));
            transactions.executeWithoutResult(tx -> {
                jdbc.execute("select pg_advisory_xact_lock(941401, 2)");
                start.countDown();
                awaitTransferLock("%pg_advisory_xact_lock_shared(941401, 2)%", 2);
                assertThat(id("select id from products where id=? for update nowait", product)).isEqualTo(product);
            });
            assertThat(first.get(10, TimeUnit.SECONDS)).isEqualTo(200);
            assertThat(second.get(10, TimeUnit.SECONDS)).isEqualTo(200);
        }
        assertTransferPool(warehouse, "93", "4650000");
        assertTransferPool(destination, "10", "500000");
        System.out.println("PHASE98 both Task 9 posters observed waiting on I67-01 before product acquisition");
    }

    @Test
    void phase98WarehouseDeactivationRechecksTask9DocumentDependencyAfterWait() throws Exception {
        long destination = transferWarehouse();
        var before = inventory();
        whileLockWaits(() -> call(post(TRANSFERS), admin,
                        Map.of("sourceWarehouseId", warehouse, "destinationWarehouseId", destination), 201),
                () -> call(patch("/api/v1/warehouses/{id}/status", destination), admin,
                        Map.of("version", 0, "status", "INACTIVE"), 409), "%from warehouses%for update%");
        assertThat(jdbc.queryForObject("select status from warehouses where id=?", String.class, destination)).isEqualTo("ACTIVE");
        assertThat(id("select count(*) from stock_transfers where destination_warehouse_id=? and status='DRAFT'", destination))
                .isEqualTo(1);
        assertThat(inventory()).isEqualTo(before);
        System.out.println("PHASE98 warehouse deactivation waited for bilateral draft admission and rejected the open dependency");
    }

    @Test
    void phase98SalesAllocationRechecksReserveGrantAfterSourceWait() throws Exception {
        long order = confirmedOrder(20);
        long line = firstLine(order);
        long balance = valuedBalance();
        long operator = account("WAREHOUSE_MANAGER");
        jdbc.update("insert into user_warehouse_access(user_id,warehouse_id,assigned_by) values (?,?,?)",
                operator, warehouse, operator);
        String token = login(operator);
        long role = id("select id from roles where code='WAREHOUSE_MANAGER'");
        long grant = id("select id from permissions where code='INVENTORY_RESERVE'");
        UUID key = UUID.randomUUID();
        var before = inventory();
        var request = post(PATH + "/{id}/reservations", order).header("Idempotency-Key", key.toString());
        var body = Map.of("salesOrderLineId", line, "balanceId", balance, "baseQuantity", 20);
        try (var executor = Executors.newSingleThreadExecutor()) {
            var start = new CountDownLatch(1);
            var future = executor.submit(() -> transferRaceStatus(start, request, token, body));
            transactions.executeWithoutResult(tx -> {
                jdbc.queryForObject("select id from sales_orders where id=? for update", Long.class, order);
                start.countDown();
                awaitTransferLock("%from sales_orders%for update%", 1);
                jdbc.update("delete from role_permissions where role_id=? and permission_id=?", role, grant);
            });
            assertThat(future.get(10, TimeUnit.SECONDS)).isEqualTo(403);
        } finally {
            jdbc.update("insert into role_permissions(role_id,permission_id) values (?,?) on conflict do nothing", role, grant);
        }
        assertThat(inventory()).isEqualTo(before);
        allocate(order, line, balance, 20, key, 200);
        assertBalance(balance, "20");
        System.out.println("PHASE98 allocation source wait: revoked reserve grant denied with zero effects and UUID remained reusable");
    }

    @Test
    void phase98LateReplayWaitRechecksTheSessionBeforeCommit() throws Exception {
        for (String table : List.of("stock_transfer_posting_operations", "stock_adjustment_posting_operations",
                "goods_issue_posting_operations")) {
            long first = task98ConfirmedPosting(table);
            warehouse = transferWarehouse();
            product = id("insert into products(sku,name,base_unit_id) values (?, 'Late replay product', ?) returning id", code(), unit);
            long second = task98ConfirmedPosting(table);
            long operator = account("ADMIN");
            String token = login(operator);
            UUID key = UUID.randomUUID();
            var before = inventory();
            var documents = List.of("stock_transfers", "stock_adjustments", "sales_orders", "goods_issues",
                    "goods_issue_items", "audit_logs", table);
            var documentBefore = fingerprints(documents);
            whileLockWaits(() -> task98Post(table, first, key, admin, 200),
                    () -> task98Post(table, second, key, token, 403), "%insert into " + table + "%", true,
                    () -> java.util.concurrent.CompletableFuture.runAsync(() ->
                            jdbc.update("update refresh_tokens set revoked_at=now() where user_id=? and revoked_at is null", operator))
                            .orTimeout(5, TimeUnit.SECONDS).join());
            assertThat(inventory()).isEqualTo(before);
            assertThat(fingerprints(documents)).isEqualTo(documentBefore);
            task98Post(table, second, key, admin, 200);
            warehouse = transferWarehouse();
            product = id("insert into products(sku,name,base_unit_id) values (?, 'Other posting product', ?) returning id", code(), unit);
        }
        System.out.println("PHASE98 V35/V38/V40 late UUID waits: revoked contenders rolled back after winner rollback and keys remained reusable");
    }

    private long task98ConfirmedPosting(String table) throws Exception {
        long balance = valuedBalance();
        long coordinate = balanceLocation(balance);
        return switch (table) {
            case "stock_transfer_posting_operations" -> {
                long destination = transferWarehouse();
                yield confirmedTransfer(warehouse, destination, List.of(postingLine(coordinate, transferLocation(destination), 5)));
            }
            case "stock_adjustment_posting_operations" ->
                confirmedAdjustment(List.of(adjustmentPostingLine(coordinate, 5, "15000")));
            case "goods_issue_posting_operations" -> {
                long order = confirmedOrder(20);
                long reserved = allocate(order, firstLine(order), balance, 20, UUID.randomUUID(), 200).at("/reservation/id").asLong();
                long actor = account("ADMIN");
                yield approvedIssue(order, actor, login(actor), List.of(reserved), List.of(20));
            }
            default -> throw new IllegalArgumentException(table);
        };
    }

    private JsonNode task98Post(String table, long id, UUID key, String token, int status) throws Exception {
        return switch (table) {
            case "stock_transfer_posting_operations" -> postTransfer(id, key, token, 2, status);
            case "stock_adjustment_posting_operations" -> postAdjustment(id, key, token, 2, status);
            case "goods_issue_posting_operations" -> issuePost(id, key, token, 2, status);
            default -> throw new IllegalArgumentException(table);
        };
    }

    private Map<String, Object> task98TransferLine(long source, long destination, long productId, int quantity) {
        var line = new java.util.HashMap<>(postingLine(source, destination, quantity));
        line.put("productId", productId);
        return line;
    }

    private void assertTask98CombinedPool(long productId, String quantity, String value) {
        var pool = jdbc.queryForMap("""
                select sum(physical_quantity) as quantity,sum(inventory_value) as value
                from inventory_valuations where product_id=?
                """, productId);
        assertThat((BigDecimal) pool.get("quantity")).isEqualByComparingTo(quantity);
        assertThat((BigDecimal) pool.get("value")).isEqualByComparingTo(value);
    }

    @Test
    void phase99IntegratedTransferAndAdjustmentJourneysPreserveEconomicAndSecurityEvidence() throws Exception {
        long source = location();
        long local = location();
        long destinationWarehouse = transferWarehouse();
        long destination = transferLocation(destinationWarehouse);
        postPurchaseReceipt(source, 100, 50000);
        long balance = id("select id from stock_balances where warehouse_id=? and location_id=? and product_id=?",
                warehouse, source, product);
        long order = confirmedOrder(20);
        allocate(order, firstLine(order), balance, 20, UUID.randomUUID(), 200);
        String checker = login(account("ADMIN"));

        long same = phase99Approve(TRANSFERS, Map.of("sourceWarehouseId", warehouse, "destinationWarehouseId", warehouse,
                "lines", List.of(postingLine(source, local, 10))), checker);
        long cross = phase99Approve(TRANSFERS, Map.of("sourceWarehouseId", warehouse, "destinationWarehouseId", destinationWarehouse,
                "lines", List.of(postingLine(source, destination, 30))), checker);
        UUID sameKey = UUID.randomUUID();
        UUID crossKey = UUID.randomUUID();
        var sameReceipt = postTransfer(same, sameKey, admin, 3, 200);
        assertTransferPool(warehouse, "100", "5000000");
        var crossReceipt = postTransfer(cross, crossKey, admin, 3, 200);
        assertTask98CombinedPool(product, "100", "5000000");

        long blocked = confirmedAdjustment(List.of(adjustmentPostingLine(source, 41, null)));
        var beforeRejection = inventory();
        postAdjustment(blocked, UUID.randomUUID(), admin, 2, 422);
        assertThat(inventory()).isEqualTo(beforeRejection);

        long adjustment = phase99Approve(ADJUSTMENTS, Map.of("warehouseId", warehouse, "reason", "Integrated cycle count",
                "lines", List.of(adjustmentPostingLine(source, 20, "75000"), adjustmentPostingLine(source, 30, null))), checker);
        UUID adjustmentKey = UUID.randomUUID();
        var adjustedReceipt = postAdjustment(adjustment, adjustmentKey, admin, 3, 200);
        assertIssueValue(balance, "50", "20", "3333333.333333333333");
        assertTransferPool(destinationWarehouse, "30", "1500000");
        assertTask98CombinedPool(product, "90", "4833333.333333333333");

        long scopedUser = account("WAREHOUSE_MANAGER");
        jdbc.update("insert into user_warehouse_access(user_id,warehouse_id,assigned_by) values (?,?,?)",
                scopedUser, warehouse, scopedUser);
        String scoped = login(scopedUser);
        long legacy = id("insert into stock_adjustments(code,warehouse_id,reason) values (?,?,'Legacy counted stock') returning id",
                code(), warehouse);
        jdbc.update("""
                insert into stock_adjustment_items(stock_adjustment_id,warehouse_id,location_id,product_id,
                    system_quantity,counted_quantity) values (?,?,?,?,100,101)
                """, legacy, warehouse, source, product);
        var before = task9ReconciliationFingerprints();
        var economicBefore = inventory();
        assertThat(postTransfer(same, sameKey, admin, 3, 200)).isEqualTo(sameReceipt);
        assertThat(postTransfer(cross, crossKey, admin, 3, 200)).isEqualTo(crossReceipt);
        assertThat(postAdjustment(adjustment, adjustmentKey, scoped, 3, 200)).isEqualTo(adjustedReceipt);
        postTransfer(cross, crossKey, scoped, 3, 404);
        var sameView = call(get(TRANSFERS + "/" + same + "/reconciliation"), admin, null, 200);
        assertThat(sameView.path("reconciliationStatus").asText()).isEqualTo("VERIFIED");
        for (var leg : sameView.at("/lines/0/legs")) {
            assertThat(leg.at("/financial/valueDelta").decimalValue()).isZero();
        }
        var crossView = call(get(TRANSFERS + "/" + cross + "/reconciliation"), admin, null, 200);
        assertThat(crossView.path("reconciliationStatus").asText()).isEqualTo("VERIFIED");
        assertThat(crossView.at("/lines/0/legs/0/financial/valueDelta").decimalValue()
                .add(crossView.at("/lines/0/legs/1/financial/valueDelta").decimalValue())).isZero();
        var adjustedView = call(get(ADJUSTMENTS + "/" + adjustment + "/reconciliation"), scoped, null, 200);
        assertThat(adjustedView.path("reconciliationStatus").asText()).isEqualTo("VERIFIED");
        assertThat(adjustedView.at("/lines/0/legs/0").has("financial")).isFalse();
        assertThat(adjustedView.at("/lines/1/legs/0/verifiedSignedQuantity").asInt()).isEqualTo(-30);
        call(get(ADJUSTMENTS + "/" + legacy), scoped, null, 404);
        var historical = call(get(ADJUSTMENTS + "/" + legacy + "/reconciliation"), scoped, null, 200);
        assertThat(historical.path("reconciliationStatus").asText()).isEqualTo("INSUFFICIENT_EVIDENCE");
        assertThat(historical.at("/lines/0/legs/0/verifiedSignedQuantity").isNull()).isTrue();
        call(patch("/api/v1/warehouses/{id}/status", destinationWarehouse), admin,
                Map.of("version", 0, "status", "INACTIVE"), 409);
        assertThat(task9ReconciliationFingerprints()).isEqualTo(before);
        assertThat(inventory()).isEqualTo(economicBefore);
        System.out.println("PHASE99 integrated journey: 90 units, 20 reserved, value 4833333.333333333333, all reconciliation and replay assertions passed");
    }

    @Test
    void phase99MeasuresRepresentativePostingReconciliationAndContention() throws Exception {
        long balance = valuedBalance();
        long source = balanceLocation(balance);
        long target = location();
        var transferTimes = new ArrayList<Long>();
        var adjustmentTimes = new ArrayList<Long>();
        for (int sample = 0; sample < 25; sample++) {
            long transfer = confirmedTransfer(warehouse, warehouse, List.of(postingLine(source, target, 1)));
            long adjustment = confirmedAdjustment(List.of(adjustmentPostingLine(source, 1, "50000")));
            UUID transferKey = UUID.randomUUID();
            UUID adjustmentKey = UUID.randomUUID();
            phase99Time(transferTimes, sample >= 5, () -> postTransfer(transfer, transferKey, admin, 2, 200));
            phase99Time(adjustmentTimes, sample >= 5, () -> postAdjustment(adjustment, adjustmentKey, admin, 2, 200));
        }
        phase99Report("single-line-transfer-post", 5, transferTimes);
        phase99Report("single-line-adjustment-post", 5, adjustmentTimes);

        var lines = java.util.stream.IntStream.range(0, 20).mapToObj(i -> postingLine(source, target, 1)).toList();
        long deepTransfer = confirmedTransfer(warehouse, warehouse, lines);
        postTransfer(deepTransfer, UUID.randomUUID(), admin, 2, 200);
        String route = TRANSFERS + "/" + deepTransfer + "/reconciliation";
        var first = call(get(route), admin, null, 200);
        long cursor = first.path("nextAfterId").asLong();
        assertThat(first.path("lines").size()).isEqualTo(20);
        assertThat(first.path("movements").size()).isEqualTo(20);
        var beforeRead = task9ReconciliationFingerprints();
        var reconciliationTimes = new ArrayList<Long>();
        var latePageTimes = new ArrayList<Long>();
        for (int sample = 0; sample < 25; sample++) {
            boolean capture = sample >= 5;
            phase99Time(reconciliationTimes, capture, () -> call(get(route), admin, null, 200));
            var late = phase99Time(latePageTimes, capture, () ->
                    call(get(route).param("afterMovementId", Long.toString(cursor)), admin, null, 200));
            assertThat(late.path("lines")).isEqualTo(first.path("lines"));
            assertThat(late.path("movements").size()).isEqualTo(20);
            assertThat(late.path("nextAfterId").isNull()).isTrue();
        }
        phase99Report("reconciliation-20-lines-first-page", 5, reconciliationTimes);
        phase99Report("reconciliation-20-lines-late-page", 5, latePageTimes);
        assertThat(task9ReconciliationFingerprints()).isEqualTo(beforeRead);
        phase99Plan("posting-pool-lock", """
                select currency,physical_quantity,inventory_value from inventory_valuations
                where warehouse_id=? and product_id=? for update
                """, warehouse, product);
        phase99Plan("posting-balance-lock", """
                select id,quantity_on_hand,quantity_reserved from stock_balances
                where warehouse_id=? and location_id=? and product_id=? and batch_id is null for update
                """, warehouse, source, product);
        phase99Plan("reconciliation-late-page", """
                select id,ref_line_id,movement_type,warehouse_id,location_id,quantity,created_at
                from stock_movements where ref_type='STOCK_TRANSFER' and ref_id=? and warehouse_id=?
                    and id>? order by id limit 21
                """, deepTransfer, warehouse, cursor);

        var contentionTimes = new ArrayList<Long>();
        for (int sample = 0; sample < 12; sample++) {
            long adjustment = confirmedAdjustment(List.of(adjustmentPostingLine(source, 3, "50000")));
            long receipt = prepareReceipt(List.of(line(unit, 2, 50000)), List.of(source), List.of(2));
            UUID adjustmentKey = UUID.randomUUID();
            UUID receiptKey = UUID.randomUUID();
            phase99Time(contentionTimes, sample >= 2, () -> {
                whileProductWaits(() -> postAdjustment(adjustment, adjustmentKey, admin, 2, 200),
                        () -> postReceipt(receipt, receiptKey));
                return null;
            });
        }
        phase99Report("adjustment-receipt-shared-pool-pair", 2, contentionTimes);
        assertTransferPool(warehouse, "185", "9250000");
    }

    private long phase99Approve(String family, Map<String, Object> body, String checker) throws Exception {
        long id = call(post(family), admin, body, 201).at("/document/id").asLong();
        String route = family + "/" + id;
        call(patch(route), admin, Map.of("version", 0, "note", "Final acceptance"), 200);
        assertThat(call(post(route + "/submit"), admin, Map.of("version", 1), 200)
                .at("/document/status").asText()).isEqualTo("PENDING_APPROVAL");
        assertThat(call(post(route + "/approve"), checker, Map.of("version", 2), 200)
                .at("/document/status").asText()).isEqualTo("CONFIRMED");
        return id;
    }

    private JsonNode phase99Time(List<Long> times, boolean capture, java.util.concurrent.Callable<JsonNode> action) throws Exception {
        long start = System.nanoTime();
        var result = action.call();
        if (capture) {
            times.add(System.nanoTime() - start);
        }
        return result;
    }

    private static void phase99Report(String scenario, int warmups, List<Long> times) {
        reportPhaseTiming("PHASE99", scenario, warmups, times);
    }

    private static void reportPhaseTiming(String phase, String scenario, int warmups, List<Long> times) {
        times.sort(Long::compareTo);
        int size = times.size();
        double median = (times.get((size - 1) / 2) + times.get(size / 2)) / 2_000_000.0;
        double p95 = times.get((int) Math.ceil(size * 0.95) - 1) / 1_000_000.0;
        System.out.printf(java.util.Locale.ROOT, "%s PERF %s warmups=%d samples=%d median_ms=%.3f p95_ms=%.3f%n",
                phase, scenario, warmups, size, median, p95);
    }

    private void phase99Plan(String label, String query, Object... args) {
        var plan = json.readTree(jdbc.queryForObject("explain (analyze,buffers,format json) " + query, String.class, args)).get(0);
        var root = plan.path("Plan");
        System.out.printf(java.util.Locale.ROOT, "PHASE99 PLAN %s rows=%d buffers=%d execution_ms=%.3f shape=%s%n",
                label, root.path("Actual Rows").asInt(), root.path("Shared Hit Blocks").asInt(),
                plan.path("Execution Time").asDouble(), phase99PlanShape(root));
    }

    private String phase99PlanShape(JsonNode node) {
        var result = new java.util.StringJoiner(" -> ");
        var index = node.path("Index Name");
        result.add(node.path("Node Type").asText() + (index.isMissingNode() ? "" : "[" + index.asText() + "]"));
        node.path("Plans").forEach(child -> result.add(phase99PlanShape(child)));
        return result.toString();
    }

    private Map<String, Object> adjustmentDraft(Map<String, Object> line) {
        return Map.of("warehouseId", warehouse, "reason", "Cycle count variance", "lines", List.of(line));
    }

    private Map<String, Object> adjustmentLine(long location, long enteredUnit, String direction) {
        return new java.util.HashMap<>(Map.of("locationId", location, "productId", product,
                "enteredUnitId", enteredUnit, "enteredQuantity", 2, "direction", direction, "evidenceReference", "COUNT-12"));
    }

    private static final String TRANSFERS = "/api/v1/stock-transfers";

    @Test
    void transferDraftUsesBothActiveScopesAndImmutableCreator() throws Exception {
        long destination = id("insert into warehouses(code,name) values (?, 'Destination') returning id", code());
        long staff = account("WAREHOUSE_STAFF");
        long creator = account("ADMIN");
        jdbc.update("insert into user_warehouse_access(user_id,warehouse_id,assigned_by) values (?,?,?)",
                staff, warehouse, creator);
        String token = login(staff);
        String maker = login(creator);
        var before = inventory();
        var request = Map.of("sourceWarehouseId", warehouse, "destinationWarehouseId", destination);
        call(post(TRANSFERS), token, request, 403);
        long transfer = call(post(TRANSFERS), maker, request, 201).at("/document/id").asLong();
        String path = TRANSFERS + "/" + transfer;
        call(get(path), token, null, 404);
        call(patch(path), token, Map.of("version", 0), 404);
        assertThat(call(get(TRANSFERS).param("sourceWarehouseId", Long.toString(warehouse)), token, null, 200)
                .path("content").isEmpty()).isTrue();
        call(get(TRANSFERS).param("destinationWarehouseId", Long.toString(destination)), token, null, 403);
        jdbc.update("insert into user_warehouse_access(user_id,warehouse_id,assigned_by) values (?,?,?)",
                staff, destination, creator);
        call(get(path), token, null, 200);
        call(patch(path), token, Map.of("version", 0, "note", "Edited"), 200);
        call(patch(path), token, Map.of("version", 0), 409);
        call(patch(path), token, Map.of("version", 1.5), 400);
        call(patch(path), token, Map.of("version", 1, "sourceWarehouseId", destination), 400);
        assertThat(id("select created_by from stock_transfers where id=?", transfer)).isEqualTo(creator);
        assertThatThrownBy(() -> jdbc.update("update stock_transfers set created_by=? where id=?", staff, transfer))
                .hasStackTraceContaining("Transfer identity is immutable");
        assertThat(id("select count(*) from audit_logs where entity_type='STOCK_TRANSFER' and entity_id=?",
                Long.toString(transfer))).isEqualTo(2);
        jdbc.update("delete from user_warehouse_access where user_id=? and warehouse_id=?", staff, destination);
        call(get(path), token, null, 404);
        call(patch(path), token, Map.of("version", 1), 404);
        assertThat(inventory()).isEqualTo(before);
    }

    @Test
    void transferDraftPreservesHistoricalConversionsAndChecksCoordinates() throws Exception {
        long source = location();
        long destination = location();
        long pack = id("insert into units(code,name) values (?, 'Pack') returning id", code());
        long conversion = id("""
                insert into unit_conversions(product_id,from_unit_id,to_unit_id,factor)
                values (?,?,?,12) returning id
                """, product, pack, unit);
        long otherWarehouse = id("insert into warehouses(code,name) values (?, 'Other') returning id", code());
        long wrongLocation = id("insert into locations(code,name,warehouse_id) values (?, 'Other', ?) returning id",
                code(), otherWarehouse);
        long trackedProduct = id("""
                insert into products(sku,name,base_unit_id,track_batch)
                values (?, 'Tracked', ?, true) returning id
                """, code(), unit);
        long batch = id("insert into batches(product_id,batch_number) values (?,?) returning id", trackedProduct, code());
        var line = Map.of("sourceLocationId", source, "destinationLocationId", destination,
                "productId", product, "enteredUnitId", pack, "enteredQuantity", 2);
        var header = new java.util.HashMap<String, Object>(Map.of("sourceWarehouseId", warehouse,
                "destinationWarehouseId", warehouse));
        var fingerprints = inventory();
        var invalid = new java.util.HashMap<String, Object>(line);
        invalid.put("destinationLocationId", source);
        header.put("lines", List.of(invalid));
        call(post(TRANSFERS), admin, header, 422);
        invalid.put("destinationLocationId", wrongLocation);
        call(post(TRANSFERS), admin, header, 422);
        invalid.put("destinationLocationId", destination + 0.5);
        call(post(TRANSFERS), admin, header, 400);
        invalid.put("destinationLocationId", destination);
        invalid.put("batchId", batch);
        call(post(TRANSFERS), admin, header, 422);
        invalid.put("productId", trackedProduct);
        invalid.put("enteredUnitId", unit);
        var tracked = call(post(TRANSFERS), admin, header, 201);
        assertThat(tracked.at("/lines/0/batchId").asLong()).isEqualTo(batch);
        assertThat(tracked.at("/lines/0/conversion/direction").asText()).isEqualTo("IDENTITY");
        header.put("lines", List.of(line));
        var created = call(post(TRANSFERS), admin, header, 201);
        long lineId = created.at("/lines/0/id").asLong();
        String path = TRANSFERS + "/" + created.at("/document/id").asLong();
        assertThat(created.at("/lines/0/baseQuantity").asInt()).isEqualTo(24);
        jdbc.update("update unit_conversions set factor=13, version=version+1 where id=?", conversion);
        var unchanged = call(patch(path), admin, Map.of("version", 0, "note", "Retain snapshot"), 200);
        assertThat(unchanged.path("lines")).isEqualTo(created.path("lines"));
        var replacement = new java.util.HashMap<String, Object>(line);
        replacement.put("id", lineId);
        var refreshed = call(patch(path), admin, Map.of("version", 1, "lines", List.of(replacement)), 200);
        assertThat(refreshed.at("/lines/0/id").asLong()).isEqualTo(lineId);
        assertThat(refreshed.at("/lines/0/baseQuantity").asInt()).isEqualTo(26);
        call(patch(path), admin, Map.of("version", 2, "removeLineIds", List.of(lineId + 0.5)), 400);
        call(patch(path), admin, Map.of("version", 2, "removeLineIds", List.of(Long.MAX_VALUE)), 404);
        assertThat(call(patch(path), admin, Map.of("version", 2, "removeLineIds", List.of(lineId)), 200)
                .path("lines").isEmpty()).isTrue();
        assertThat(inventory()).isEqualTo(fingerprints);
    }

    @Test
    void transferDraftRollsBackWithAuditAndKeepsLegacyRowsInvisible() throws Exception {
        long legacy = id("""
                insert into stock_transfers(code,source_warehouse_id,destination_warehouse_id)
                values (?,?,?) returning id
                """, code(), warehouse, warehouse);
        call(get(TRANSFERS + "/" + legacy), admin, null, 404);
        var tables = List.of("stock_transfers", "stock_transfer_items", "document_sequences");
        var before = fingerprints(tables);
        var beforeInventory = inventory();
        jdbc.execute("""
                create function reject_transfer_test_audit() returns trigger language plpgsql as $$
                begin
                    if new.entity_type = 'STOCK_TRANSFER' then
                        raise exception 'isolated transfer audit failure';
                    end if;
                    return new;
                end;
                $$
                """);
        jdbc.execute("""
                create trigger reject_transfer_test_audit before insert on audit_logs
                for each row execute function reject_transfer_test_audit()
                """);
        try {
            assertThatThrownBy(() -> call(post(TRANSFERS), admin,
                    Map.of("sourceWarehouseId", warehouse, "destinationWarehouseId", warehouse), 201))
                    .hasStackTraceContaining("isolated transfer audit failure");
        } finally {
            jdbc.execute("drop trigger reject_transfer_test_audit on audit_logs");
            jdbc.execute("drop function reject_transfer_test_audit()");
        }
        assertThat(fingerprints(tables)).isEqualTo(before);
        assertThat(inventory()).isEqualTo(beforeInventory);
    }

    @Test
    void transferLifecycleRequiresBothScopesAndDistinctCreatorSubmitterAndChecker() throws Exception {
        long other = id("insert into warehouses(code,name) values (?, 'Transfer destination') returning id", code());
        long target = id("insert into locations(code,name,warehouse_id) values (?, 'Transfer destination', ?) returning id",
                code(), other);
        long maker = account("ADMIN");
        long submitter = account("ADMIN");
        long checker = account("WAREHOUSE_MANAGER");
        long staff = account("WAREHOUSE_STAFF");
        for (long user : List.of(checker, staff)) {
            jdbc.update("insert into user_warehouse_access(user_id,warehouse_id,assigned_by) values (?,?,?)",
                    user, warehouse, maker);
        }
        String makerToken = login(maker);
        String submitterToken = login(submitter);
        String checkerToken = login(checker);
        String staffToken = login(staff);
        var economicBefore = inventory();
        var created = call(post(TRANSFERS), makerToken, Map.of("sourceWarehouseId", warehouse,
                "destinationWarehouseId", other, "lines", List.of(transferLine(location(), target, unit))), 201);
        String path = TRANSFERS + "/" + created.at("/document/id").asLong();
        call(post(path + "/submit"), staffToken, Map.of("version", 0), 404);
        call(post(path + "/submit"), submitterToken, Map.of("version", 0.5), 400);
        call(post(path + "/approve"), checkerToken, Map.of("version", 0), 404);
        var submitted = call(post(path + "/submit"), submitterToken, Map.of("version", 0), 200);
        assertThat(submitted.at("/document/submittedBy").asLong()).isEqualTo(submitter);
        assertThat(submitted.at("/document/submittedAt").isNull()).isFalse();
        call(post(path + "/approve"), makerToken, Map.of("version", 1), 403);
        call(post(path + "/approve"), submitterToken, Map.of("version", 1), 403);
        call(post(path + "/approve"), checkerToken, Map.of("version", 1), 404);
        for (long user : List.of(checker, staff)) {
            jdbc.update("insert into user_warehouse_access(user_id,warehouse_id,assigned_by) values (?,?,?)", user, other, maker);
        }
        call(post(path + "/cancel"), staffToken, Map.of("version", 1, "reason", "Rejected request"), 403);
        var approved = call(post(path + "/approve"), checkerToken, Map.of("version", 1), 200);
        assertThat(approved.at("/document/approvedBy").asLong()).isEqualTo(checker);
        assertThat(approved.at("/document/status").asText()).isEqualTo("CONFIRMED");
        call(post(path + "/cancel"), checkerToken, Map.of("version", 2, "reason", "   "), 400);
        call(post(path + "/cancel"), checkerToken, Map.of("version", 1, "reason", "Stale"), 409);
        var cancelled = call(post(path + "/cancel"), checkerToken, Map.of("version", 2, "reason", "  Change of plan  "), 200);
        assertThat(cancelled.at("/document/version").asLong()).isEqualTo(3);
        assertThat(cancelled.at("/document/cancellationReason").asText()).isEqualTo("Change of plan");
        assertThat(cancelled.at("/document/cancelledBy").asLong()).isEqualTo(checker);
        assertThat(cancelled.at("/document/cancelledAt").isNull()).isFalse();
        call(post(path + "/cancel"), checkerToken, Map.of("version", 3, "reason", "Again"), 409);
        assertThat(inventory()).isEqualTo(economicBefore);
    }

    @Test
    void transferLifecycleRequiresExplicitSnapshotReplacementAndDatabaseFreezesSubmittedTerms() throws Exception {
        long pack = id("insert into units(code,name) values (?, 'Pack') returning id", code());
        long conversion = id("""
                insert into unit_conversions(product_id,from_unit_id,to_unit_id,factor)
                values (?,?,?,12) returning id
                """, product, pack, unit);
        var line = transferLine(location(), location(), pack);
        var created = createLifecycleTransfer(line);
        long document = created.at("/document/id").asLong();
        long lineId = created.at("/lines/0/id").asLong();
        String path = TRANSFERS + "/" + document;
        jdbc.update("update unit_conversions set factor=13,version=version+1 where id=?", conversion);
        call(post(path + "/submit"), admin, Map.of("version", 0), 409);
        var replacement = new java.util.HashMap<String, Object>(line);
        replacement.put("id", lineId);
        call(patch(path), admin, Map.of("version", 0, "lines", List.of(replacement)), 200);
        call(post(path + "/submit"), admin, Map.of("version", 1), 200);
        call(patch(path), admin, Map.of("version", 2, "note", "Edit after submission"), 409);
        assertThatThrownBy(() -> jdbc.update("update stock_transfers set note='changed' where id=?", document))
                .hasStackTraceContaining("Submitted and terminal transfers are immutable");
        assertThatThrownBy(() -> jdbc.update("delete from stock_transfer_items where id=?", lineId))
                .hasStackTraceContaining("Frozen transfer lines are immutable");
        assertThatThrownBy(() -> jdbc.update("update stock_transfer_items set quantity=quantity where id=?", lineId))
                .hasStackTraceContaining("Frozen transfer lines are immutable");
        assertThatThrownBy(() -> jdbc.update("""
                update stock_transfers set status='CONFIRMED', version=version+1, approved_at=now(),
                approved_by=submitted_by, updated_by=submitted_by where id=?
                """, document)).hasStackTraceContaining("ck_transfer_lifecycle_evidence");
        jdbc.update("update unit_conversions set factor=14,version=version+1 where id=?", conversion);
        call(post(path + "/approve"), login(account("ADMIN")), Map.of("version", 2), 409);
        var recovery = call(post(path + "/cancel"), admin, Map.of("version", 2, "reason", "Catalog changed"), 200);
        assertThat(recovery.at("/lines/0/baseQuantity").asInt()).isEqualTo(13);
    }

    @Test
    void transferLifecycleRollsBackWhenRequiredAuditFails() throws Exception {
        var created = createLifecycleTransfer(transferLine(location(), location(), unit));
        String path = TRANSFERS + "/" + created.at("/document/id").asLong();
        var tables = List.of("stock_transfers", "stock_transfer_items", "document_sequences", "audit_logs");
        var before = fingerprints(tables);
        var economicBefore = inventory();
        jdbc.execute("""
                create function reject_transfer_lifecycle_audit() returns trigger language plpgsql as $$
                begin
                    if new.action = 'STOCK_TRANSFER_SUBMITTED' then
                        raise exception 'isolated transfer submission audit failure';
                    end if;
                    return new;
                end;
                $$
                """);
        jdbc.execute("""
                create trigger reject_transfer_lifecycle_audit before insert on audit_logs
                for each row execute function reject_transfer_lifecycle_audit()
                """);
        try {
            assertThatThrownBy(() -> call(post(path + "/submit"), admin, Map.of("version", 0), 200))
                    .hasStackTraceContaining("isolated transfer submission audit failure");
        } finally {
            jdbc.execute("drop trigger reject_transfer_lifecycle_audit on audit_logs");
            jdbc.execute("drop function reject_transfer_lifecycle_audit()");
        }
        assertThat(fingerprints(tables)).isEqualTo(before);
        assertThat(inventory()).isEqualTo(economicBefore);
        call(post(path + "/submit"), admin, Map.of("version", 0), 200);
    }

    @Test
    void transferLifecycleSerializesDraftEditAgainstSubmitAndApprovalAgainstCancel() throws Exception {
        var created = createLifecycleTransfer(transferLine(location(), location(), unit));
        String path = TRANSFERS + "/" + created.at("/document/id").asLong();
        var economicBefore = inventory();
        assertThat(raceTransferWrites(
                post(path + "/submit"), admin, Map.of("version", 0),
                patch(path), admin, Map.of("version", 0, "note", "Competing edit")))
                .containsExactlyInAnyOrder(200, 409);
        var current = call(get(path), admin, null, 200);
        if (current.at("/document/status").asText().equals("DRAFT")) {
            call(post(path + "/submit"), admin, Map.of("version", 1), 200);
            current = call(get(path), admin, null, 200);
        }
        long version = current.at("/document/version").asLong();
        String checker = login(account("ADMIN"));
        assertThat(raceTransferWrites(
                post(path + "/approve"), checker, Map.of("version", version),
                post(path + "/cancel"), admin, Map.of("version", version, "reason", "Competing cancellation")))
                .containsExactlyInAnyOrder(200, 409);
        assertThat(call(get(path), admin, null, 200).at("/document/version").asLong()).isEqualTo(version + 1);
        assertThat(inventory()).isEqualTo(economicBefore);
    }

    private List<Integer> raceTransferWrites(MockHttpServletRequestBuilder first, String firstToken, Object firstBody,
                                              MockHttpServletRequestBuilder second, String secondToken, Object secondBody) throws Exception {
        try (var pool = Executors.newFixedThreadPool(2)) {
            var start = new CountDownLatch(1);
            var left = pool.submit(() -> transferRaceStatus(start, first, firstToken, firstBody));
            var right = pool.submit(() -> transferRaceStatus(start, second, secondToken, secondBody));
            transactions.executeWithoutResult(tx -> {
                jdbc.queryForObject("select id from warehouses where id=? for update", Long.class, warehouse);
                start.countDown();
                long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
                while (System.nanoTime() < deadline) {
                    jdbc.execute("select pg_stat_clear_snapshot()");
                    Long waiting = jdbc.queryForObject("""
                            select count(*) from pg_stat_activity
                            where wait_event_type='Lock' and query ilike '%FROM warehouses WHERE id IN%'
                            """, Long.class);
                    if (waiting != null && waiting >= 2) {
                        return;
                    }
                    java.util.concurrent.locks.LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(20));
                }
                throw new AssertionError("Both transfer writers must wait on the shared warehouse");
            });
            return List.of(left.get(10, TimeUnit.SECONDS), right.get(10, TimeUnit.SECONDS));
        }
    }

    private int transferRaceStatus(CountDownLatch start, MockHttpServletRequestBuilder request, String token,
                                   Object body) throws Exception {
        assertThat(start.await(10, TimeUnit.SECONDS)).isTrue();
        return mvc.perform(request.header("Authorization", "Bearer " + token).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(body))).andReturn().getResponse().getStatus();
    }

    private JsonNode createLifecycleTransfer(Map<String, Object> line) throws Exception {
        return call(post(TRANSFERS), admin, Map.of("sourceWarehouseId", warehouse, "destinationWarehouseId", warehouse,
                "lines", List.of(line)), 201);
    }

    private Map<String, Object> transferLine(long source, long destination, long enteredUnit) {
        return Map.of("sourceLocationId", source, "destinationLocationId", destination,
                "productId", product, "enteredUnitId", enteredUnit, "enteredQuantity", 1);
    }

    @Test
    void transferPostingConservesExactCrossWarehouseValueAndReplaysOnlyWithCurrentScope() throws Exception {
        long balance = valuedBalance();
        long source = balanceLocation(balance);
        long targetWarehouse = transferWarehouse();
        long target = transferLocation(targetWarehouse);
        seedTransferOpening(targetWarehouse, target, "40", "4000000");
        jdbc.update("update inventory_valuations set inventory_value=5000000.000000000003 where warehouse_id=? and product_id=?",
                warehouse, product);
        long transfer = confirmedTransfer(warehouse, targetWarehouse, List.of(postingLine(source, target, 40)));
        UUID key = UUID.randomUUID();
        var receipt = postTransfer(transfer, key, admin, 2, 200);
        assertThat(receipt.path("status").asText()).isEqualTo("COMPLETED");
        assertThat(receipt.path("version").asLong()).isEqualTo(3);
        assertThat(receipt.path("postedAt").asText()).endsWith("Z");
        var legs = receipt.at("/lines/0/movements");
        assertThat(legs.get(0).path("movementType").asText()).isEqualTo("TRANSFER_OUT");
        assertThat(legs.get(1).path("movementType").asText()).isEqualTo("TRANSFER_IN");
        assertTransferPool(warehouse, "60", "3000000.000000000002");
        assertTransferPool(targetWarehouse, "80", "6000000.000000000001");
        assertThat(jdbc.queryForList("""
                select e.value_delta from stock_posting_evidence e join stock_movements m on m.id=e.movement_id
                where m.ref_type='STOCK_TRANSFER' and m.ref_id=? order by m.movement_type desc
                """, BigDecimal.class, transfer)).containsExactly(
                new BigDecimal("-2000000.000000000001"), new BigDecimal("2000000.000000000001"));
        var tables = List.of("stock_transfer_posting_operations", "stock_transfers", "audit_logs");
        var after = fingerprints(tables);
        var economicAfter = inventory();
        assertThat(postTransfer(transfer, key, admin, 2, 200)).isEqualTo(receipt);
        postTransfer(transfer, key, admin, 3, 409);
        postTransfer(transfer, UUID.randomUUID(), admin, 2, 409);
        long other = confirmedTransfer(warehouse, targetWarehouse, List.of(postingLine(source, target, 1)));
        postTransfer(other, key, admin, 2, 409);
        assertThat(inventory()).isEqualTo(economicAfter);
        long keeper = account("STOREKEEPER");
        long assigner = account("ADMIN");
        jdbc.update("insert into user_warehouse_access(user_id,warehouse_id,assigned_by) values (?,?,?)", keeper, warehouse, assigner);
        String keeperToken = login(keeper);
        postTransfer(transfer, key, keeperToken, 2, 404);
        long movement = legs.get(0).path("movementId").asLong();
        var local = call(get("/api/v1/inventory/movements/" + movement), keeperToken, null, 200);
        assertThat(local.path("warehouseId").asLong()).isEqualTo(warehouse);
        assertThat(local.path("sourceId").asLong()).isZero();
        var restricted = call(get("/api/v1/inventory/movements").param("sourceType", "STOCK_TRANSFER")
                .param("sourceId", Long.toString(transfer)), keeperToken, null, 200);
        assertThat(restricted.path("totalElements").asLong()).isZero();
        jdbc.update("insert into user_warehouse_access(user_id,warehouse_id,assigned_by) values (?,?,?)",
                keeper, targetWarehouse, assigner);
        assertThat(postTransfer(transfer, key, keeperToken, 2, 200)).isEqualTo(receipt);
        assertThat(fingerprints(tables).getFirst()).isEqualTo(after.getFirst());
        try (var pool = Executors.newSingleThreadExecutor()) {
            var start = new CountDownLatch(1);
            var replay = pool.submit(() -> transferRaceStatus(start, transferPostRequest(transfer, key),
                    keeperToken, Map.of("version", 2)));
            transactions.executeWithoutResult(tx -> {
                jdbc.queryForObject("select id from warehouses where id=? for update", Long.class, warehouse);
                start.countDown();
                awaitTransferLock("%FROM warehouses WHERE id IN%", 1);
                jdbc.update("update refresh_tokens set revoked_at=now() where user_id=? and revoked_at is null", keeper);
            });
            assertThat(replay.get(10, TimeUnit.SECONDS)).isEqualTo(403);
        }
    }

    @Test
    void transferPostingEnforcesGrossAvailabilityAndSameWarehouseMultilineValueNeutrality() throws Exception {
        long balance = valuedBalance();
        long source = balanceLocation(balance);
        long target = location();
        jdbc.update("""
                insert into stock_balances(warehouse_id,location_id,product_id,quantity_on_hand,average_unit_cost)
                values (?,?,?,10,50000)
                """, warehouse, target, product);
        jdbc.update("""
                update inventory_valuations set physical_quantity=110,inventory_value=5500000 where warehouse_id=? and product_id=?
                """, warehouse, product);
        long order = confirmedOrder(80);
        allocate(order, firstLine(order), balance, 80, UUID.randomUUID(), 200);
        long rejected = confirmedTransfer(warehouse, warehouse, List.of(postingLine(source, target, 15),
                postingLine(source, target, 10), postingLine(target, source, 10)));
        var before = inventory();
        postTransfer(rejected, UUID.randomUUID(), admin, 2, 422);
        assertThat(inventory()).isEqualTo(before);
        long accepted = confirmedTransfer(warehouse, warehouse, List.of(postingLine(source, target, 12),
                postingLine(source, target, 8), postingLine(target, source, 10)));
        var poolBefore = fingerprints(List.of("inventory_valuations", "stock_reservations", "stock_reservation_operations"));
        var receipt = postTransfer(accepted, UUID.randomUUID(), admin, 2, 200);
        assertThat(receipt.path("lines").size()).isEqualTo(3);
        assertThat(fingerprints(List.of("inventory_valuations", "stock_reservations", "stock_reservation_operations")))
                .isEqualTo(poolBefore);
        assertThat(jdbc.queryForObject("select quantity_on_hand from stock_balances where id=?", BigDecimal.class, balance))
                .isEqualByComparingTo("90");
        assertThat(jdbc.queryForObject("""
                select count(*) from stock_posting_evidence e join stock_movements m on m.id=e.movement_id
                where m.ref_type='STOCK_TRANSFER' and m.ref_id=? and e.value_delta=0
                """, Long.class, accepted)).isEqualTo(6);
    }

    @Test
    void transferPostingRollsBackAllLegsAndRejectsIncompleteDatabaseEvidence() throws Exception {
        long balance = valuedBalance();
        long source = balanceLocation(balance);
        long targetWarehouse = transferWarehouse();
        long transfer = confirmedTransfer(warehouse, targetWarehouse,
                List.of(postingLine(source, transferLocation(targetWarehouse), 10),
                        postingLine(source, transferLocation(targetWarehouse), 5)));
        var tables = List.of("stock_transfers", "stock_transfer_posting_operations", "audit_logs");
        var before = fingerprints(tables);
        var economicBefore = inventory();
        assertThatThrownBy(() -> transactions.executeWithoutResult(tx -> jdbc.update("""
                update stock_transfers set status='COMPLETED',version=version+1,updated_at=statement_timestamp()
                where id=?
                """, transfer))).hasStackTraceContaining("Incomplete supported transfer posting");
        UUID key = UUID.randomUUID();
        jdbc.execute("""
                create function reject_transfer_post_audit() returns trigger language plpgsql as $$
                begin
                    if new.action = 'STOCK_TRANSFER_POSTED' then
                        raise exception 'isolated transfer posting audit failure';
                    end if;
                    return new;
                end;
                $$
                """);
        jdbc.execute("""
                create trigger reject_transfer_post_audit before insert on audit_logs
                for each row execute function reject_transfer_post_audit()
                """);
        try {
            assertThatThrownBy(() -> postTransfer(transfer, key, admin, 2, 200))
                    .hasStackTraceContaining("isolated transfer posting audit failure");
        } finally {
            jdbc.execute("drop trigger reject_transfer_post_audit on audit_logs");
            jdbc.execute("drop function reject_transfer_post_audit()");
        }
        assertThat(fingerprints(tables)).isEqualTo(before);
        assertThat(inventory()).isEqualTo(economicBefore);
        postTransfer(transfer, key, admin, 2, 200);
        assertThatThrownBy(() -> jdbc.update("delete from stock_transfer_posting_operations where transfer_id=?", transfer))
                .isInstanceOf(org.springframework.dao.DataAccessException.class);
    }

    @Test
    void transferPostingSerializesOppositeTransfersAndSharedReceiptValuation() throws Exception {
        long opening = valuedBalance();
        long source = balanceLocation(opening);
        long targetWarehouse = transferWarehouse();
        long target = transferLocation(targetWarehouse);
        seedTransferOpening(targetWarehouse, target, "40", "4000000");
        long outbound = confirmedTransfer(warehouse, targetWarehouse, List.of(postingLine(source, target, 20)));
        long inbound = confirmedTransfer(targetWarehouse, warehouse, List.of(postingLine(target, source, 10)));
        var statuses = raceTransferPosting(transferPostRequest(outbound, UUID.randomUUID()),
                transferPostRequest(inbound, UUID.randomUUID()));
        assertThat(statuses).containsExactly(200, 200);
        long receipt = prepareReceipt(List.of(line(unit, 5, 70000)), List.of(source), List.of(5));
        long extra = confirmedTransfer(warehouse, targetWarehouse, List.of(postingLine(source, target, 10)));
        var purchase = post("/api/v1/goods-receipts/" + receipt + "/post").header("Idempotency-Key", UUID.randomUUID().toString());
        assertThat(raceTransferPosting(transferPostRequest(extra, UUID.randomUUID()), purchase,
                Map.of("version", 2), Map.of("version", 2))).containsExactly(200, 200);
        assertThat(jdbc.queryForObject("select sum(inventory_value) from inventory_valuations where product_id=?",
                BigDecimal.class, product)).isEqualByComparingTo("9350000");
        assertThat(jdbc.queryForObject("select sum(physical_quantity) from inventory_valuations where product_id=?",
                BigDecimal.class, product)).isEqualByComparingTo("145");
        long duplicate = confirmedTransfer(warehouse, targetWarehouse, List.of(postingLine(source, target, 1)));
        UUID key = UUID.randomUUID();
        assertThat(raceTransferPosting(transferPostRequest(duplicate, key), transferPostRequest(duplicate, key)))
                .containsExactly(200, 200);
        assertThat(jdbc.queryForObject("""
                select count(*) from stock_movements where ref_type='STOCK_TRANSFER' and ref_id=?
                """, Long.class, duplicate)).isEqualTo(2);
    }

    private List<Integer> raceTransferPosting(MockHttpServletRequestBuilder first, MockHttpServletRequestBuilder second)
            throws Exception {
        return raceTransferPosting(first, second, Map.of("version", 2), Map.of("version", 2));
    }

    private List<Integer> raceTransferPosting(MockHttpServletRequestBuilder first, MockHttpServletRequestBuilder second,
                                            Object firstBody, Object secondBody) throws Exception {
        try (var pool = Executors.newFixedThreadPool(2)) {
            var start = new CountDownLatch(1);
            var left = pool.submit(() -> transferRaceStatus(start, first, admin, firstBody));
            var right = pool.submit(() -> transferRaceStatus(start, second, admin, secondBody));
            transactions.executeWithoutResult(tx -> {
                jdbc.queryForObject("select id from products where id=? for update", Long.class, product);
                start.countDown();
                awaitTransferLock("%products%", 2);
            });
            return List.of(left.get(10, TimeUnit.SECONDS), right.get(10, TimeUnit.SECONDS));
        }
    }

    private void awaitTransferLock(String queryPattern, long expected) {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (System.nanoTime() < deadline) {
            jdbc.execute("select pg_stat_clear_snapshot()");
            Long waiting = jdbc.queryForObject("""
                    select count(*) from pg_stat_activity where wait_event_type='Lock' and query ilike ?
                    """, Long.class, queryPattern);
            if (waiting != null && waiting >= expected) {
                return;
            }
            java.util.concurrent.locks.LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(20));
        }
        throw new AssertionError("Expected transfer posting transactions to wait on the admitted resource");
    }

    private long transferWarehouse() {
        return id("insert into warehouses(code,name) values (?, 'Transfer warehouse') returning id", code());
    }

    private long transferLocation(long owner) {
        return id("insert into locations(code,name,warehouse_id) values (?, 'Transfer', ?) returning id", code(), owner);
    }

    private long balanceLocation(long balance) {
        return id("select location_id from stock_balances where id=?", balance);
    }

    private void seedTransferOpening(long owner, long location, String quantity, String value) {
        jdbc.update("""
                insert into inventory_valuations(warehouse_id,product_id,physical_quantity,inventory_value,currency)
                values (?,?,?,?,'VND')
                """, owner, product, new BigDecimal(quantity), new BigDecimal(value));
        jdbc.update("""
                insert into stock_balances(warehouse_id,location_id,product_id,quantity_on_hand,average_unit_cost)
                values (?,?,?,?,?)
                """, owner, location, product, new BigDecimal(quantity),
                new BigDecimal(value).divide(new BigDecimal(quantity), 6, java.math.RoundingMode.HALF_UP));
    }

    private void assertTransferPool(long owner, String quantity, String value) {
        var pool = jdbc.queryForMap("select physical_quantity,inventory_value from inventory_valuations where warehouse_id=? and product_id=?",
                owner, product);
        assertThat((BigDecimal) pool.get("physical_quantity")).isEqualByComparingTo(quantity);
        assertThat((BigDecimal) pool.get("inventory_value")).isEqualByComparingTo(value);
    }

    private Map<String, Object> postingLine(long source, long target, int quantity) {
        var input = new java.util.HashMap<>(transferLine(source, target, unit));
        input.put("enteredQuantity", quantity);
        return input;
    }

    private long confirmedTransfer(long source, long destination, List<Map<String, Object>> lines) throws Exception {
        long transfer = call(post(TRANSFERS), admin, Map.of("sourceWarehouseId", source,
                "destinationWarehouseId", destination, "lines", lines), 201).at("/document/id").asLong();
        call(post(TRANSFERS + "/" + transfer + "/submit"), admin, Map.of("version", 0), 200);
        call(post(TRANSFERS + "/" + transfer + "/approve"), login(account("ADMIN")), Map.of("version", 1), 200);
        return transfer;
    }

    private MockHttpServletRequestBuilder transferPostRequest(long transfer, UUID key) {
        return post(TRANSFERS + "/" + transfer + "/post").header("Idempotency-Key", key.toString());
    }

    private JsonNode postTransfer(long transfer, UUID key, String token, long version, int expected) throws Exception {
        return call(transferPostRequest(transfer, key), token, Map.of("version", version), expected);
    }

    private long task8AuditCount() {
        return jdbc.queryForObject("""
                select count(*) from audit_logs
                where entity_type in ('SALES_ORDER','GOODS_ISSUE','GOODS_ISSUE_PRESELECTION')
                """, Long.class);
    }

    @Test
    void task8FulfillmentSeparatesTraceAndFinancialPermissions() throws Exception {
        long order = confirmedOrder(20);
        long column = firstLine(order);
        allocate(order, column, valuedBalance(), 20, UUID.randomUUID(), 200);
        String route = PATH + "/" + order + "/fulfillment";
        var grants = List.of(
                Set.<String>of(),
                Set.of("INVENTORY_READ"),
                Set.of("INVENTORY_RESERVE"),
                Set.of("INVENTORY_READ", "INVENTORY_RESERVE"),
                Set.of("GOODS_ISSUE_READ", "INVENTORY_COST_READ"),
                Set.of("GOODS_ISSUE_READ", "INVENTORY_READ"),
                Set.of("GOODS_ISSUE_READ", "INVENTORY_READ", "INVENTORY_COST_READ"),
                Set.of("SALES_PRICE_READ"),
                Set.of("INVENTORY_READ", "INVENTORY_COST_READ"),
                Set.of("INVENTORY_READ", "INVENTORY_RESERVE", "GOODS_ISSUE_READ", "INVENTORY_COST_READ", "SALES_PRICE_READ"));
        for (var permissions : grants) {
            long user = account("VIEWER");
            jdbc.update("delete from user_roles where user_id=?", user);
            var assigned = new ArrayList<>(permissions);
            assigned.add("SALES_ORDER_READ");
            grant(user, assigned.toArray(String[]::new));
            jdbc.update("insert into user_warehouse_access(user_id,warehouse_id,assigned_by) values (?,?,?)",
                    user, warehouse, user);
            String token = login(user);
            boolean inventoryRead = permissions.contains("INVENTORY_READ");
            boolean reservationTrace = inventoryRead && permissions.contains("INVENTORY_RESERVE");
            boolean issueTrace = permissions.contains("GOODS_ISSUE_READ");
            var line = call(get(route), token, null, 200).at("/lines/0");
            assertThat(line.has("commercial")).isEqualTo(permissions.contains("SALES_PRICE_READ"));
            assertThat(line.has("issueCost")).isEqualTo(issueTrace && inventoryRead
                    && permissions.contains("INVENTORY_COST_READ"));
            assertThat(line.has("claimedReservedBaseQuantity")).isEqualTo(reservationTrace && issueTrace);
            assertThat(line.has("unclaimedReservedBaseQuantity")).isEqualTo(reservationTrace && issueTrace);
            call(get(route + "?reservationTrace=true"), token, null, reservationTrace ? 200 : 403);
            call(get(route + "?issueTrace=true"), token, null, issueTrace ? 200 : 403);
            call(get(route + "?issueTrace=true&reservationTrace=true"), token, null,
                    reservationTrace && issueTrace ? 200 : 403);
        }
    }

    @Test
    void task8CredentialRemainsRedeemedAfterDraftLineRemoval() throws Exception {
        long order = confirmedOrder(20);
        long reservation = allocate(order, firstLine(order), valuedBalance(), 20, UUID.randomUUID(), 200)
                .at("/reservation/id").asLong();
        long recipient = account("WAREHOUSE_STAFF");
        jdbc.update("insert into user_warehouse_access(user_id,warehouse_id,assigned_by) values (?,?,?)",
                recipient, warehouse, recipient);
        String token = login(recipient);
        String credential = selectIssue(order, reservation, recipient, 200);
        call(get("/api/v1/auth/me"), credential, null, 401);
        var input = issueInput(order, credential, 20);
        var response = call(post("/api/v1/goods-issues"), token, input, 201);
        long issue = response.at("/issue/id").asLong();
        long line = response.at("/lines/0/id").asLong();
        call(patch("/api/v1/goods-issues/{id}", issue), token,
                Map.of("version", 0, "removeLineIds", List.of(line)), 200);
        long audit = task8AuditCount();
        var before = inventory();
        call(post("/api/v1/goods-issues"), token, input, 409);
        assertThat(task8AuditCount()).isEqualTo(audit);
        assertThat(inventory()).isEqualTo(before);
        assertThat(jdbc.queryForObject("""
                select count(*) from audit_logs where entity_type='GOODS_ISSUE_PRESELECTION'
                and after_values->>'issueId'=?
                """, Long.class, Long.toString(issue))).isEqualTo(1);
        call(post("/api/v1/goods-issues"), token,
                issueInput(order, selectIssue(order, reservation, recipient, 200), 20), 201);
    }

    @Test
    void task8ConcurrentRedemptionOfTheSameCredentialCommitsOneClaimAndAudit() throws Exception {
        long order = confirmedOrder(20);
        long reservation = allocate(order, firstLine(order), valuedBalance(), 20, UUID.randomUUID(), 200)
                .at("/reservation/id").asLong();
        long recipient = account("ADMIN");
        String token = login(recipient);
        var input = issueInput(order, selectIssue(order, reservation, recipient, 200), 20);
        long audits = task8AuditCount();
        var before = inventory();
        whileProductWaits(() -> call(post("/api/v1/goods-issues"), token, input, 201),
                () -> call(post("/api/v1/goods-issues"), token, input, 409));
        assertThat(jdbc.queryForObject("select count(*) from goods_issue_items where reservation_id=? and live_claim",
                Long.class, reservation)).isEqualTo(1);
        assertThat(task8AuditCount()).isEqualTo(audits + 2);
        assertThat(inventory()).isEqualTo(before);
    }

    @Test
    void task8RedemptionRechecksIssuerWarehouseAndAllocatorGrant() throws Exception {
        long order = confirmedOrder(20);
        long reservation = allocate(order, firstLine(order), valuedBalance(), 20, UUID.randomUUID(), 200)
                .at("/reservation/id").asLong();
        long issuer = account("STOREKEEPER");
        long recipient = account("WAREHOUSE_STAFF");
        for (long user : List.of(issuer, recipient)) {
            jdbc.update("insert into user_warehouse_access(user_id,warehouse_id,assigned_by) values (?,?,?)",
                    user, warehouse, user);
        }
        String issuerToken = login(issuer);
        String recipientToken = login(recipient);
        var selection = call(post(PATH + "/{id}/reservations/{reservationId}/preselection", order, reservation),
                issuerToken, Map.of("recipientUserId", recipient), 200);
        var input = issueInput(order, selection.path("credential").asText(), 20);
        long audit = task8AuditCount();
        var stock = inventory();
        jdbc.update("delete from user_warehouse_access where user_id=? and warehouse_id=?", issuer, warehouse);
        call(post("/api/v1/goods-issues"), recipientToken, input, 403);
        jdbc.update("insert into user_warehouse_access(user_id,warehouse_id,assigned_by) values (?,?,?)",
                issuer, warehouse, issuer);
        jdbc.update("delete from user_roles where user_id=?", issuer);
        grant(issuer, "SALES_ORDER_READ");
        call(post("/api/v1/goods-issues"), recipientToken, input, 403);
        assertThat(task8AuditCount()).isEqualTo(audit);
        assertThat(inventory()).isEqualTo(stock);
        assertThat(jdbc.queryForObject("select count(*) from goods_issues where sales_order_id=?",
                Long.class, order)).isZero();
    }

    @Test
    void task8LifecycleRejectsFractionalVersionsWithoutBusinessWrites() throws Exception {
        long order = confirmedOrder(20);
        String sales = PATH + "/" + order;
        long issueId = call(post("/api/v1/goods-issues"), admin, Map.of("salesOrderId", order), 201)
                .at("/issue/id").asLong();
        String issue = "/api/v1/goods-issues/" + issueId;
        BigDecimal fraction = new BigDecimal("0.5");
        var before = fingerprints(List.of("sales_orders", "sales_order_items", "goods_issues",
                "goods_issue_items", "goods_issue_posting_operations", "audit_logs"));
        var stock = inventory();
        for (String path : List.of(sales, issue)) {
            call(patch(path), admin, Map.of("version", fraction), 400);
            call(post(path + "/submit"), admin, Map.of("version", fraction), 400);
            call(post(path + "/approve"), admin, Map.of("version", fraction), 400);
            call(post(path + "/cancel"), admin, Map.of("version", fraction, "reason", "Version validation"), 400);
        }
        call(post(issue + "/post").header("Idempotency-Key", UUID.randomUUID().toString()),
                admin, Map.of("version", fraction), 400);
        assertThat(fingerprints(List.of("sales_orders", "sales_order_items", "goods_issues",
                "goods_issue_items", "goods_issue_posting_operations", "audit_logs"))).isEqualTo(before);
        assertThat(inventory()).isEqualTo(stock);
    }

    @Test
    void task8RejectsFractionalBodyIdentifiersBeforeLookupOrMutation() throws Exception {
        long order = confirmedOrder(20);
        long source = firstLine(order);
        long balance = valuedBalance();
        long reservation = allocate(order, source, balance, 10, UUID.randomUUID(), 200)
                .at("/reservation/id").asLong();
        long recipient = account("ADMIN");
        String recipientToken = login(recipient);
        String credential = selectIssue(order, reservation, recipient, 200);
        long issue = call(post("/api/v1/goods-issues"), recipientToken, issueInput(order, credential, 10), 201)
                .at("/issue/id").asLong();
        String issuePath = "/api/v1/goods-issues/" + issue;
        String sales = PATH + "/" + order;
        var tables = List.of("sales_orders", "sales_order_items", "goods_issues", "goods_issue_items",
                "goods_issue_posting_operations", "document_sequences", "audit_logs");
        var before = fingerprints(tables);
        var stock = inventory();
        var half = new BigDecimal("0.5");
        call(post(PATH), admin, Map.of("warehouseId", BigDecimal.valueOf(warehouse).add(half), "customerId", customer), 400);
        call(patch(sales), admin, Map.of("version", 2, "removeLineIds", List.of(BigDecimal.valueOf(source).add(half))), 400);
        call(patch(sales), admin, Map.of("version", 2, "lines",
                List.of(Map.of("id", BigDecimal.valueOf(source).add(half), "quantity", 20))), 400);
        call(post(sales + "/reservations").header("Idempotency-Key", UUID.randomUUID().toString()), admin,
                Map.of("salesOrderLineId", source, "balanceId", BigDecimal.valueOf(balance).add(half), "baseQuantity", 1), 400);
        call(post(sales + "/reservations/" + reservation + "/preselection"), admin,
                Map.of("recipientUserId", BigDecimal.valueOf(recipient).add(half)), 400);
        call(post("/api/v1/goods-issues"), recipientToken,
                Map.of("salesOrderId", BigDecimal.valueOf(order).add(half)), 400);
        call(patch(issuePath), recipientToken, Map.of("version", 0, "lines",
                List.of(Map.of("enteredUnitId", BigDecimal.valueOf(unit).add(half), "enteredQuantity", 10))), 400);
        call(post(issuePath + "/submit"), recipientToken,
                Map.of("version", 0, "reviewedPackagingLineIds", List.of(new BigDecimal("1.5"))), 400);
        assertThat(fingerprints(tables)).isEqualTo(before);
        assertThat(inventory()).isEqualTo(stock);
    }

    @Test
    void task8ScopesPopulatedListsAndDeniesTheSameBearerAfterRevocation() throws Exception {
        long visible = confirmedOrder(20);
        long otherWarehouse = id("insert into warehouses(code,name) values (?, 'Other') returning id", code());
        long hidden = call(post(PATH), admin, Map.of("warehouseId", otherWarehouse, "customerId", customer,
                "lines", List.of(line(unit, 20, 120))), 201).at("/order/id").asLong();
        step(hidden, "submit", 0, 200);
        step(hidden, "approve", 1, 200);
        long hiddenIssue = call(post("/api/v1/goods-issues"), admin, Map.of("salesOrderId", hidden), 201)
                .at("/issue/id").asLong();
        long user = account("STOREKEEPER");
        jdbc.update("insert into user_warehouse_access(user_id,warehouse_id,assigned_by) values (?,?,?)",
                user, warehouse, user);
        String token = login(user);
        var page = call(get(PATH), token, null, 200);
        assertThat(page.path("totalElements").asLong()).isEqualTo(1);
        assertThat(page.at("/content/0/id").asLong()).isEqualTo(visible);
        call(get(PATH).param("warehouseId", Long.toString(otherWarehouse)), token, null, 403);
        call(get(PATH + "/" + hidden), token, null, 404);
        call(get(PATH + "/" + hidden + "/fulfillment"), token, null, 404);
        call(get(PATH + "/" + hidden + "/reservations"), token, null, 404);
        String issueRoute = "/api/v1/goods-issues/" + hiddenIssue;
        call(get(issueRoute), token, null, 404);
        var documents = List.of("sales_orders", "sales_order_items", "goods_issues", "goods_issue_items",
                "goods_issue_posting_operations", "goods_receipt_posting_operations", "document_sequences");
        var before = fingerprints(documents);
        var stock = inventory();
        long audit = task8AuditCount();
        call(patch(issueRoute), token, Map.of("version", 0), 404);
        call(post(issueRoute + "/cancel"), token, Map.of("version", 0, "reason", "Scoped check"), 404);
        issuePost(hiddenIssue, UUID.randomUUID(), token, 0, 404);
        jdbc.update("delete from user_warehouse_access where user_id=? and warehouse_id=?", user, warehouse);
        call(get(PATH + "/" + visible + "/fulfillment"), token, null, 404);
        jdbc.update("delete from user_roles where user_id=?", user);
        call(get(PATH + "/" + visible + "/fulfillment"), token, null, 403);
        call(post("/api/v1/auth/logout"), token, null, 200);
        call(get(PATH + "/" + visible + "/fulfillment"), token, null, 401);
        assertThat(fingerprints(documents)).isEqualTo(before);
        assertThat(inventory()).isEqualTo(stock);
        assertThat(task8AuditCount()).isEqualTo(audit);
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
    void phase88DistinctBalancesCannotExceedOneLineDemand() throws Exception {
        long order = confirmedOrder(60);
        long source = firstLine(order);
        long first = valuedBalance();
        long second = id("""
                insert into stock_balances(warehouse_id,location_id,product_id,quantity_on_hand,average_unit_cost)
                values (?,?,?,100,50000) returning id
                """, warehouse, location(), product);
        jdbc.update("update inventory_valuations set physical_quantity=200, inventory_value=10000000 where warehouse_id=? and product_id=?",
                warehouse, product);
        UUID winner = UUID.randomUUID();
        UUID loser = UUID.randomUUID();
        long audits = reservationAudits("RESERVATION_CREATE");
        whileProductWaits(() -> allocate(order, source, first, 40, winner, 200),
                () -> allocate(order, source, second, 40, loser, 422));
        assertThat(jdbc.queryForList("""
                select quantity_reserved from stock_balances where id in (?,?) order by id
                """, BigDecimal.class, first, second)).usingElementComparator(BigDecimal::compareTo)
                .containsExactly(new BigDecimal("40"), BigDecimal.ZERO);
        assertThat(jdbc.queryForList("""
                select op.operation_id from stock_reservations r join stock_reservation_operations op on op.reservation_id=r.id
                where r.sales_order_item_id=?
                """, UUID.class, source)).containsExactly(winner);
        assertThat(reservationAudits("RESERVATION_CREATE")).isEqualTo(audits + 1);
        assertThat(jdbc.queryForObject("select inventory_value from inventory_valuations where warehouse_id=? and product_id=?",
                BigDecimal.class, warehouse, product)).isEqualByComparingTo("10000000");
    }

    @Test
    void phase88AllocationFirstForcesCancellationToReplan() throws Exception {
        long order = confirmedOrder(60);
        long source = firstLine(order);
        long balance = valuedBalance();
        allocate(order, source, balance, 20, UUID.randomUUID(), 200);
        long releaseAudits = reservationAudits("RESERVATION_RELEASE");
        whileLockWaits(() -> allocate(order, source, balance, 40, UUID.randomUUID(), 200),
                () -> cancel(order, 2, admin, 409), "%from products%for update%");
        assertBalance(balance, "60");
        assertThat(reservationAudits("RESERVATION_RELEASE")).isEqualTo(releaseAudits);
        cancel(order, 2, admin, 200);
        assertBalance(balance, "0");
        assertThat(reservationAudits("RESERVATION_RELEASE")).isEqualTo(releaseAudits + 2);
        assertThat(jdbc.queryForObject("""
                select count(*) from stock_reservations r join stock_reservation_operations op on op.reservation_id=r.id
                where r.sales_order_item_id=? and r.status='RELEASED' and op.action='RELEASE'
                """, Long.class, source)).isEqualTo(2);
        allocate(order, source, balance, 1, UUID.randomUUID(), 409);
    }

    @Test
    void phase88ClaimFirstPreventsWaitingRelease() throws Exception {
        long order = confirmedOrder(20);
        long balance = valuedBalance();
        long reservation = allocate(order, firstLine(order), balance, 20, UUID.randomUUID(), 200).at("/reservation/id").asLong();
        long owner = account("ADMIN");
        String token = login(owner);
        var input = issueInput(order, selectIssue(order, reservation, owner, 200), 20);
        var stock = inventory();
        whileProductWaits(() -> call(post("/api/v1/goods-issues"), token, input, 201),
                () -> releaseAllocation(order, reservation, UUID.randomUUID(), admin, 409));
        assertThat(jdbc.queryForObject("select count(*) from goods_issue_items where reservation_id=? and live_claim",
                Long.class, reservation)).isEqualTo(1);
        assertThat(inventory()).isEqualTo(stock);
    }

    @Test
    void phase88IssueCancellationFirstPreventsWaitingPosting() throws Exception {
        long order = confirmedOrder(20);
        long balance = valuedBalance();
        long reservation = allocate(order, firstLine(order), balance, 20, UUID.randomUUID(), 200).at("/reservation/id").asLong();
        long owner = account("ADMIN");
        String token = login(owner);
        long issue = approvedIssue(order, owner, token, List.of(reservation), List.of(20));
        var stock = inventory();
        var posting = fingerprints(List.of("sales_orders", "sales_order_items", "goods_issue_posting_operations"));
        whileProductWaits(() -> call(post("/api/v1/goods-issues/{id}/cancel", issue), token,
                        Map.of("version", 2, "reason", "Shipment cancelled"), 200),
                () -> issuePost(issue, UUID.randomUUID(), token, 2, 409));
        assertThat(inventory()).isEqualTo(stock);
        assertThat(fingerprints(List.of("sales_orders", "sales_order_items", "goods_issue_posting_operations"))).isEqualTo(posting);
        var detail = call(get("/api/v1/goods-issues/{id}", issue), token, null, 200);
        assertThat(detail.at("/issue/status").asText()).isEqualTo("CANCELLED");
        assertThat(detail.at("/lines/0/liveClaim").asBoolean()).isFalse();
        assertThat(jdbc.queryForObject("select status from stock_reservations where id=?", String.class, reservation)).isEqualTo("ACTIVE");
    }

    private long reservationAudits(String action) {
        return jdbc.queryForObject("select count(*) from audit_logs where action=?", Long.class, action);
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"products", "customers"})
    void phase88PostingRechecksCommittedCatalogDeactivation(String resource) throws Exception {
        long order = confirmedOrder(20);
        long balance = valuedBalance();
        long reservation = allocate(order, firstLine(order), balance, 20, UUID.randomUUID(), 200).at("/reservation/id").asLong();
        long owner = account("ADMIN");
        String token = login(owner);
        long issue = approvedIssue(order, owner, token, List.of(reservation), List.of(20));
        var stock = inventory();
        var documents = List.of("sales_orders", "sales_order_items", "goods_issues", "goods_issue_items", "goods_issue_posting_operations");
        var before = fingerprints(documents);
        long key = resource.equals("products") ? product : customer;
        String wait = resource.equals("products") ? "%pg_advisory_xact_lock_shared%" : "%from customers%for share%";
        whileLockWaits(() -> call(patch("/api/v1/" + resource + "/{id}/status", key), admin,
                        Map.of("version", 0, "status", "INACTIVE"), 200),
                () -> issuePost(issue, UUID.randomUUID(), token, 2, 422), wait);
        assertThat(inventory()).isEqualTo(stock);
        assertThat(fingerprints(documents)).isEqualTo(before);
    }

    @Test
    void phase88PostingWaitsForConversionAndPreservesTheFrozenSnapshot() throws Exception {
        long carton = id("insert into units(code,name) values (?, 'Carton') returning id", code());
        long conversion = id("""
                insert into unit_conversions(product_id,from_unit_id,to_unit_id,factor)
                values (?,?,?,10) returning id
                """, product, carton, unit);
        long order = call(post(PATH), admin, Map.of("warehouseId", warehouse, "customerId", customer,
                "lines", List.of(line(carton, 2, 120))), 201).at("/order/id").asLong();
        step(order, "submit", 0, 200);
        step(order, "approve", 1, 200);
        long reservation = allocate(order, firstLine(order), valuedBalance(), 20, UUID.randomUUID(), 200)
                .at("/reservation/id").asLong();
        long owner = account("ADMIN");
        String token = login(owner);
        String credential = selectIssue(order, reservation, owner, 200);
        long issue = call(post("/api/v1/goods-issues"), token, Map.of("salesOrderId", order, "lines", List.of(
                Map.of("credential", credential, "enteredUnitId", carton, "enteredQuantity", 2))), 201)
                .at("/issue/id").asLong();
        call(post("/api/v1/goods-issues/{id}/submit", issue), token, Map.of("version", 0), 200);
        call(post("/api/v1/goods-issues/{id}/approve", issue), token, Map.of("version", 1), 200);
        var stock = inventory();
        var documents = List.of("sales_orders", "sales_order_items", "goods_issues", "goods_issue_items", "goods_issue_posting_operations");
        var before = fingerprints(documents);
        whileLockWaits(() -> call(put("/api/v1/unit-conversions/{id}", conversion), admin,
                        Map.of("version", 0, "factor", 12), 200),
                () -> issuePost(issue, UUID.randomUUID(), token, 2, 409), "%pg_advisory_xact_lock_shared%");
        assertThat(inventory()).isEqualTo(stock);
        assertThat(fingerprints(documents)).isEqualTo(before);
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
        whileLockWaits(winner, contender, waitingSql, false);
    }

    private void whileLockWaits(java.util.concurrent.Callable<JsonNode> winner,
                                java.util.concurrent.Callable<JsonNode> contender, String waitingSql,
                                boolean rollbackWinner) throws Exception {
        whileLockWaits(winner, contender, waitingSql, rollbackWinner, () -> {});
    }

    private void whileLockWaits(java.util.concurrent.Callable<JsonNode> winner,
                                java.util.concurrent.Callable<JsonNode> contender, String waitingSql,
                                boolean rollbackWinner, Runnable beforeRelease) throws Exception {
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
                        beforeRelease.run();
                        if (rollbackWinner) {
                            tx.setRollbackOnly();
                        }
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

    @Test
    void trustedIssueLifecyclePreservesWholeReservationsAndInventory() throws Exception {
        long order = confirmedOrder(60);
        long source = firstLine(order);
        long balance = valuedBalance();
        long first = allocate(order, source, balance, 20, UUID.randomUUID(), 200).path("reservation").path("id").asLong();
        long second = allocate(order, source, balance, 40, UUID.randomUUID(), 200).path("reservation").path("id").asLong();
        long clerk = account("WAREHOUSE_STAFF");
        jdbc.update("insert into user_warehouse_access(user_id,warehouse_id,assigned_by) values (?,?,?)", clerk, warehouse, clerk);
        String operator = login(clerk);
        var before = inventory();
        String selection = selectIssue(order, first, clerk, 200);
        var input = issueInput(order, selection, 20);
        call(post("/api/v1/goods-issues"), admin, input, 404);
        call(post("/api/v1/goods-issues"), operator, issueInput(order, operator, 20), 404);
        call(post("/api/v1/goods-issues"), operator, issueInput(order, selection, 19), 409);
        var created = call(post("/api/v1/goods-issues"), operator, input, 201);
        long issue = created.path("issue").path("id").asLong();
        long line = created.path("lines").get(0).path("id").asLong();
        String issuePath = "/api/v1/goods-issues/{id}";
        assertThat(created.toString()).doesNotContain("unitCost", "unitPrice", "inventoryValue", selection);
        assertThat(created.path("lines").get(0).path("conversion").path("direction").asText()).isEqualTo("IDENTITY");
        call(get(issuePath, issue), operator, null, 200);
        assertThatThrownBy(() -> jdbc.update("""
                insert into goods_issue_items(goods_issue_id,warehouse_id,product_id,location_id,quantity,unit_cost,
                    sales_order_id,sales_order_item_id,reservation_id,live_claim,entered_unit_id,base_unit_id,
                    entered_quantity,conversion_factor,conversion_direction)
                select goods_issue_id,warehouse_id,product_id,location_id,quantity,unit_cost,
                    sales_order_id,sales_order_item_id,reservation_id,live_claim,entered_unit_id,base_unit_id,
                    entered_quantity,conversion_factor,conversion_direction from goods_issue_items where id=?
                """, line)).hasStackTraceContaining("uq_issue_live_reservation");
        var page = call(get("/api/v1/goods-issues").param("salesOrderId", Long.toString(order)).param("size","1"),
                operator, null, 200);
        assertThat(page.path("totalElements").asLong()).isEqualTo(1);
        call(post("/api/v1/goods-issues"), operator, input, 409);
        selectIssue(order, first, clerk, 409);
        call(patch(issuePath, issue), operator, Map.of("version", new BigDecimal("0.5")), 400);
        call(patch(issuePath, issue), operator, Map.of("version", 0, "lines",
                List.of(Map.of("id", line, "enteredUnitId", unit, "enteredQuantity", 20))), 200);
        call(post(issuePath + "/submit", issue), operator, Map.of("version", 0), 409);
        call(post(issuePath + "/submit", issue), operator, Map.of("version", 1), 200);
        call(post(issuePath + "/approve", issue), admin, Map.of("version", 2), 200);
        assertThatThrownBy(() -> jdbc.update("update goods_issue_items set unit_cost=1 where id=?", line))
                .hasStackTraceContaining("Issue lines are frozen");
        long claimedLocation = created.path("lines").get(0).path("locationId").asLong();
        call(patch("/api/v1/warehouses/{id}/locations/{location}/status", warehouse, claimedLocation),
                admin, Map.of("version", 0, "status", "INACTIVE"), 409);
        call(patch("/api/v1/warehouses/{id}/status", warehouse),
                admin, Map.of("version", 0, "status", "INACTIVE"), 409);
        releaseAllocation(order, first, UUID.randomUUID(), admin, 409);
        call(post(PATH + "/{id}/cancel", order), admin, Map.of("version", 2, "reason", "open issue"), 409);
        String otherSelection = selectIssue(order, second, clerk, 200);
        call(post("/api/v1/goods-issues"), operator, issueInput(order, otherSelection, 40), 201);
        assertThat(inventory()).isEqualTo(before);
        call(post(issuePath + "/cancel", issue), operator, Map.of("version", 3, "reason", "operator not approver"), 403);
        call(post(issuePath + "/cancel", issue), admin, Map.of("version", 3, "reason", "change shipment"), 200);
        assertThat(jdbc.queryForObject("select live_claim from goods_issue_items where id=?", Boolean.class, line)).isFalse();
        assertThat(jdbc.queryForObject("select reservation_id from goods_issue_items where id=?", Long.class, line)).isEqualTo(first);
        assertThat(inventory()).isEqualTo(before);
        call(post("/api/v1/goods-issues"), operator, input, 409);
        releaseAllocation(order, first, UUID.randomUUID(), admin, 200);
        releaseAllocation(order, second, UUID.randomUUID(), admin, 409);
    }

    @Test
    void goodsIssueCredentialFailsAfterWarehouseScopeRevocation() throws Exception {
        long order = confirmedOrder(20);
        long reservation = allocate(order, firstLine(order), valuedBalance(), 20, UUID.randomUUID(), 200)
                .path("reservation").path("id").asLong();
        long clerk = account("WAREHOUSE_STAFF");
        jdbc.update("insert into user_warehouse_access(user_id,warehouse_id,assigned_by) values (?,?,?)", clerk, warehouse, clerk);
        String operator = login(clerk);
        String selection = selectIssue(order, reservation, clerk, 200);
        String tampered = selection.substring(0, selection.lastIndexOf('.') + 1)
                + (selection.charAt(selection.lastIndexOf('.') + 1) == 'A' ? "B" : "A") + selection.substring(selection.lastIndexOf('.') + 2);
        call(post("/api/v1/goods-issues"), operator, issueInput(order, tampered, 20), 404);
        jdbc.update("delete from user_warehouse_access where user_id=? and warehouse_id=?", clerk, warehouse);
        call(post("/api/v1/goods-issues"), operator, issueInput(order, selection, 20), 404);
        assertThat(call(get("/api/v1/goods-issues"), operator, null, 200).path("totalElements").asLong()).isZero();
    }

    @Test
    void competingGoodsIssueClaimsCommitExactlyOneLineAndBlockRelease() throws Exception {
        long order = confirmedOrder(20);
        long reservation = allocate(order, firstLine(order), valuedBalance(), 20, UUID.randomUUID(), 200)
                .path("reservation").path("id").asLong();
        long preparer = account("ADMIN");
        String recipient = login(preparer);
        var winner = issueInput(order, selectIssue(order, reservation, preparer, 200), 20);
        var loser = issueInput(order, selectIssue(order, reservation, preparer, 200), 20);
        var before = inventory();
        whileProductWaits(() -> call(post("/api/v1/goods-issues"), recipient, winner, 201),
                () -> call(post("/api/v1/goods-issues"), recipient, loser, 409));
        assertThat(jdbc.queryForObject("select count(*) from goods_issue_items where reservation_id=? and live_claim",
                Long.class, reservation)).isEqualTo(1);
        releaseAllocation(order, reservation, UUID.randomUUID(), admin, 409);
        assertThat(inventory()).isEqualTo(before);
    }

    @Test
    void goodsIssuePackagingRequiresExplicitRefreshAndReviewAfterConversionDrift() throws Exception {
        long order = confirmedOrder(20);
        long reservation = allocate(order, firstLine(order), valuedBalance(), 20, UUID.randomUUID(), 200)
                .path("reservation").path("id").asLong();
        long preparer = account("ADMIN");
        String recipient = login(preparer);
        long carton = id("insert into units(code,name) values (?, 'Carton') returning id", code());
        long conversion = id("""
                insert into unit_conversions(product_id,from_unit_id,to_unit_id,factor)
                values (?,?,?,10) returning id
                """, product, carton, unit);
        String credential = selectIssue(order, reservation, preparer, 200);
        var created = call(post("/api/v1/goods-issues"), recipient, Map.of("salesOrderId", order, "lines", List.of(
                Map.of("credential", credential, "enteredUnitId", carton, "enteredQuantity", 2))), 201);
        long issue = created.path("issue").path("id").asLong();
        long line = created.path("lines").get(0).path("id").asLong();
        assertThat(created.path("packagingReviewRequired").get(0).asLong()).isEqualTo(line);
        jdbc.update("update unit_conversions set factor=5,version=version+1 where id=?", conversion);
        String path = "/api/v1/goods-issues/{id}";
        call(post(path + "/submit", issue), recipient, Map.of("version", 0, "reviewedPackagingLineIds", List.of(line)), 409);
        call(patch(path, issue), recipient, Map.of("version", 0, "lines", List.of(
                Map.of("id", line, "enteredUnitId", carton, "enteredQuantity", 4))), 200);
        call(post(path + "/submit", issue), recipient, Map.of("version", 1), 409);
        call(post(path + "/submit", issue), recipient, Map.of("version", 1, "reviewedPackagingLineIds", List.of(line)), 200);
        jdbc.update("update unit_conversions set factor=4,version=version+1 where id=?", conversion);
        var approved = call(post(path + "/approve", issue), admin, Map.of("version", 2), 200);
        assertThat(approved.path("lines").get(0).path("conversion").path("factor").decimalValue()).isEqualByComparingTo("5");
    }

    @Test
    void goodsIssueAuditFailureRollsBackClaimAndAllowsCredentialRetry() throws Exception {
        long order = confirmedOrder(20);
        long reservation = allocate(order, firstLine(order), valuedBalance(), 20, UUID.randomUUID(), 200)
                .path("reservation").path("id").asLong();
        long preparer = account("ADMIN");
        String recipient = login(preparer);
        var input = issueInput(order, selectIssue(order, reservation, preparer, 200), 20);
        var before = inventory();
        jdbc.execute("""
                create function reject_isolated_issue_audit() returns trigger language plpgsql as $$
                begin
                    if new.action = 'GOODS_ISSUE_CREATED' then
                        raise exception 'isolated issue audit failure';
                    end if;
                    return new;
                end
                $$
                """);
        jdbc.execute("create trigger reject_isolated_issue_audit before insert on audit_logs "
                + "for each row execute function reject_isolated_issue_audit()");
        try {
            assertThatThrownBy(() -> call(post("/api/v1/goods-issues"), recipient, input, 201))
                    .hasStackTraceContaining("isolated issue audit failure");
        } finally {
            jdbc.execute("drop trigger reject_isolated_issue_audit on audit_logs");
            jdbc.execute("drop function reject_isolated_issue_audit()");
        }
        assertThat(jdbc.queryForObject("select count(*) from goods_issues where sales_order_id=?", Long.class, order)).isZero();
        assertThat(inventory()).isEqualTo(before);
        call(post("/api/v1/goods-issues"), recipient, input, 201);
    }

    @Test
    void competingReleaseWinsAndLateClaimCannotAttachToTheReleasedReservation() throws Exception {
        long order = confirmedOrder(20);
        long balance = valuedBalance();
        long reservation = allocate(order, firstLine(order), balance, 20, UUID.randomUUID(), 200)
                .path("reservation").path("id").asLong();
        long preparer = account("ADMIN");
        String recipient = login(preparer);
        var input = issueInput(order, selectIssue(order, reservation, preparer, 200), 20);
        whileProductWaits(() -> releaseAllocation(order, reservation, UUID.randomUUID(), admin, 200),
                () -> call(post("/api/v1/goods-issues"), recipient, input, 422));
        assertThat(jdbc.queryForObject("select count(*) from goods_issues where sales_order_id=?", Long.class, order)).isZero();
        assertBalance(balance, "0");
    }

    @Test
    void goodsIssueRedemptionRechecksRecipientGrantAndIssuerSession() throws Exception {
        long order = confirmedOrder(20);
        long reservation = allocate(order, firstLine(order), valuedBalance(), 20, UUID.randomUUID(), 200)
                .path("reservation").path("id").asLong();
        long clerk = account("VIEWER");
        grant(clerk, "GOODS_ISSUE_CREATE");
        jdbc.update("insert into user_warehouse_access(user_id,warehouse_id,assigned_by) values (?,?,?)", clerk, warehouse, clerk);
        String operator = login(clerk);
        String selection = selectIssue(order, reservation, clerk, 200);
        jdbc.update("""
                delete from user_roles where user_id=? and role_id in (select id from roles where code <> 'VIEWER')
                """, clerk);
        call(post("/api/v1/goods-issues"), operator, issueInput(order, selection, 20), 403);
        grant(clerk, "GOODS_ISSUE_CREATE");
        call(post("/api/v1/auth/logout"), admin, null, 200);
        call(post("/api/v1/goods-issues"), operator, issueInput(order, selection, 20), 403);
        assertThat(jdbc.queryForObject("select count(*) from goods_issues where sales_order_id=?", Long.class, order)).isZero();
    }

    @Test
    void finalAcceptanceReconcilesPurchaseReceiptAndCompleteSalesJourney() throws Exception {
        long order = confirmedOrder(60);
        long source = firstLine(order);
        long balance = valuedBalance();
        long location = jdbc.queryForObject("select location_id from stock_balances where id=?", Long.class, balance);
        long temporary = allocate(order, source, balance, 10, UUID.randomUUID(), 200).at("/reservation/id").asLong();
        releaseAllocation(order, temporary, UUID.randomUUID(), admin, 200);
        postPurchaseReceipt(location, 50, 80000);
        assertIssueValue(balance, "150", "0", "9000000");
        long first = allocate(order, source, balance, 20, UUID.randomUUID(), 200).at("/reservation/id").asLong();
        long second = allocate(order, source, balance, 40, UUID.randomUUID(), 200).at("/reservation/id").asLong();
        long operator = account("WAREHOUSE_MANAGER");
        jdbc.update("insert into user_warehouse_access(user_id,warehouse_id,assigned_by) values (?,?,?)",
                operator, warehouse, operator);
        String token = login(operator);
        long issueA = approvedIssue(order, operator, token, List.of(first), List.of(20));
        long issueB = approvedIssue(order, operator, token, List.of(second), List.of(40));
        UUID key = UUID.randomUUID();
        var original = issuePost(issueA, key, token, 2, 200);
        assertThat(original.path("salesOrderStatus").asText()).isEqualTo("CONFIRMED");
        assertIssueValue(balance, "130", "40", "7800000");
        String route = PATH + "/" + order + "/fulfillment";
        var partial = call(get(route), token, null, 200);
        assertThat(partial.path("fulfillmentState").asText()).isEqualTo("PARTIALLY_ISSUED");
        assertThat(partial.at("/lines/0/outstandingBaseQuantity").decimalValue()).isEqualByComparingTo("40");
        assertThat(partial.at("/lines/0").has("commercial")).isFalse();
        assertThat(partial.at("/lines/0").has("issueCost")).isFalse();
        assertThat(issuePost(issueB, UUID.randomUUID(), token, 2, 200).path("salesOrderStatus").asText())
                .isEqualTo("COMPLETED");
        assertIssueValue(balance, "90", "0", "5400000");
        String unscopedToken = login(account("STOREKEEPER"));
        var inventoryAfter = inventory();
        var tables = List.of("sales_orders", "sales_order_items", "goods_issues", "goods_issue_items",
                "goods_issue_posting_operations", "goods_receipt_posting_operations", "audit_logs");
        var businessAfter = fingerprints(tables);
        assertThat(issuePost(issueA, key, token, 2, 200)).isEqualTo(original);
        call(get(route), unscopedToken, null, 404);
        issuePost(issueA, key, unscopedToken, 2, 404);
        var exact = call(get(route + "?issueTrace=true&reservationTrace=true"), admin, null, 200);
        assertThat(exact.path("fulfillmentState").asText()).isEqualTo("FULFILLED");
        assertThat(exact.path("reconciliationStatus").asText()).isEqualTo("VERIFIED");
        assertThat(exact.at("/lines/0/commercial/orderedAmount").decimalValue()).isEqualByComparingTo("7200");
        assertThat(exact.at("/lines/0/issueCost/historicalIssuedValue").decimalValue()).isEqualByComparingTo("3600000");
        assertThat(exact.at("/reservationTrace/items").size()).isEqualTo(3);
        assertThat(exact.at("/issueTrace/items").size()).isEqualTo(2);
        var ledger = jdbc.queryForMap("""
                select sum(m.quantity) quantity, sum(e.value_delta) value
                from stock_movements m join stock_posting_evidence e on e.movement_id=m.id
                where m.warehouse_id=? and m.product_id=?
                """, warehouse, product);
        assertThat((BigDecimal) ledger.get("quantity")).isEqualByComparingTo("-10");
        assertThat((BigDecimal) ledger.get("value")).isEqualByComparingTo("400000");
        assertThat(inventory()).isEqualTo(inventoryAfter);
        assertThat(fingerprints(tables)).isEqualTo(businessAfter);
    }

    @Test
    void fulfillmentReconcilesAllWholeReservationsAndIssuesAcrossCursorPages() throws Exception {
        long order = confirmedOrder(60);
        long source = firstLine(order);
        long balance = valuedBalance();
        long admin = account("ADMIN");
        String token = login(admin);
        String route = "/api/v1/sales-orders/" + order + "/fulfillment";
        assertFulfillment(route, token, 0, 0, 60, 60);
        call(get(route + "?issueLimit=1"), token, null, 400);
        call(get(route + "?reservationTrace=true&reservationLimit=101"), token, null, 400);
        long first = allocate(order, source, balance, 20, UUID.randomUUID(), 200).path("reservation").path("id").asLong();
        assertFulfillment(route, token, 20, 0, 60, 40);
        long second = allocate(order, source, balance, 40, UUID.randomUUID(), 200).path("reservation").path("id").asLong();
        assertFulfillment(route, token, 60, 0, 60, 0);
        long issueA = approvedIssue(order, admin, token, List.of(first), List.of(20));
        long issueB = approvedIssue(order, admin, token, List.of(second), List.of(40));
        UUID key = UUID.randomUUID();
        issuePost(issueA, key, token, 2, 200);
        assertFulfillment(route, token, 40, 20, 40, 0);
        issuePost(issueB, UUID.randomUUID(), token, 2, 200);
        issuePost(issueA, key, token, 2, 200);
        var beforeReads = inventory();
        var documentsBefore = fingerprints(List.of("sales_orders", "sales_order_items", "goods_issues",
                "goods_issue_items", "goods_issue_posting_operations", "goods_receipt_posting_operations", "audit_logs"));
        assertFulfillment(route, token, 0, 60, 0, 0);
        var page = call(get(route + "?reservationTrace=true&reservationLimit=1&issueTrace=true&issueLimit=1"),
                token, null, 200);
        assertThat(page.path("lines")).isEqualTo(call(get(route), token, null, 200).path("lines"));
        var line = page.path("lines").get(0);
        assertThat(line.path("commercial").path("orderedAmount").asInt()).isEqualTo(7200);
        assertThat(line.path("issueCost").path("historicalIssuedValue").asInt()).isEqualTo(3000000);
        assertThat(page.path("reservationTrace").path("nextAfterId").asLong()).isEqualTo(first);
        assertThat(page.path("issueTrace").path("items").size()).isEqualTo(1);
        var next = call(get(route + "?reservationTrace=true&afterReservationId=" + first), token, null, 200);
        assertThat(next.path("reservationTrace").path("items").get(0).path("reservationId").asLong()).isEqualTo(second);
        assertThat(fingerprints(List.of("sales_orders", "sales_order_items", "goods_issues",
                "goods_issue_items", "goods_issue_posting_operations", "goods_receipt_posting_operations", "audit_logs")))
                .isEqualTo(documentsBefore);
        long viewer = account("VIEWER");
        grant(viewer, "SALES_ORDER_READ");
        jdbc.update("insert into user_warehouse_access(user_id,warehouse_id,assigned_by) values (?,?,?)",
                viewer, warehouse, admin);
        String scoped = login(viewer);
        var basic = call(get(route), scoped, null, 200).path("lines").get(0);
        assertThat(basic.has("commercial")).isFalse();
        assertThat(basic.has("issueCost")).isFalse();
        assertThat(basic.has("claimedReservedBaseQuantity")).isFalse();
        call(get(route + "?reservationTrace=true"), scoped, null, 403);
        call(get(route + "?issueTrace=true"), scoped, null, 403);
        long commercialViewer = account("VIEWER");
        grant(commercialViewer, "SALES_ORDER_READ", "SALES_PRICE_READ");
        long costViewer = account("VIEWER");
        grant(costViewer, "SALES_ORDER_READ", "GOODS_ISSUE_READ", "INVENTORY_COST_READ", "INVENTORY_READ");
        for (long user : List.of(commercialViewer, costViewer)) {
            jdbc.update("insert into user_warehouse_access(user_id,warehouse_id,assigned_by) values (?,?,?)",
                    user, warehouse, admin);
        }
        var commercial = call(get(route), login(commercialViewer), null, 200).path("lines").get(0);
        assertThat(commercial.has("commercial")).isTrue();
        assertThat(commercial.has("issueCost")).isFalse();
        var cost = call(get(route), login(costViewer), null, 200).path("lines").get(0);
        assertThat(cost.has("commercial")).isFalse();
        assertThat(cost.has("issueCost")).isTrue();
        jdbc.update("delete from user_warehouse_access where user_id=? and warehouse_id=?", viewer, warehouse);
        call(get(route), scoped, null, 404);
        assertThat(inventory()).isEqualTo(beforeReads);
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {true, false})
    void fulfillmentKeepsReservationTotalsAndTraceOnOneSnapshot(boolean commit) throws Exception {
        long order = confirmedOrder(60);
        long source = firstLine(order);
        long balance = valuedBalance();
        String token = admin;
        String route = PATH + "/" + order + "/fulfillment?reservationTrace=true";
        var aggregatesRead = new CountDownLatch(1);
        var writerFinished = new CountDownLatch(1);
        org.mockito.Mockito.doAnswer(invocation -> {
            Object result = invocation.callRealMethod();
            assertThat(jdbc.queryForObject("show transaction_isolation", String.class)).isEqualTo("repeatable read");
            assertThat(jdbc.queryForObject("show transaction_read_only", String.class)).isEqualTo("on");
            aggregatesRead.countDown();
            assertThat(writerFinished.await(12, TimeUnit.SECONDS)).isTrue();
            return result;
        }).when(fulfillmentPosting).issued(order);
        try (var worker = Executors.newSingleThreadExecutor()) {
            var read = worker.submit(() -> call(get(route), token, null, 200));
            try {
                assertThat(aggregatesRead.await(12, TimeUnit.SECONDS)).isTrue();
                transactions.executeWithoutResult(tx -> {
                    try {
                        allocate(order, source, balance, 20, UUID.randomUUID(), 200);
                    } catch (Exception error) {
                        throw new IllegalStateException(error);
                    }
                    if (!commit) {
                        tx.setRollbackOnly();
                    }
                });
            } finally {
                writerFinished.countDown();
            }
            var snapshot = read.get(12, TimeUnit.SECONDS);
            assertThat(snapshot.path("lines").get(0).path("activeReservedBaseQuantity").asInt()).isZero();
            assertThat(snapshot.path("reservationTrace").path("items").size()).isZero();
        }
        var fresh = call(get(route), token, null, 200);
        assertThat(fresh.path("lines").get(0).path("activeReservedBaseQuantity").asInt()).isEqualTo(commit ? 20 : 0);
        assertThat(fresh.path("reservationTrace").path("items").size()).isEqualTo(commit ? 1 : 0);
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"post", "rollback", "release", "cancel"})
    void fulfillmentKeepsIssueAndClaimChangesOnOneSnapshot(String writer) throws Exception {
        long order = confirmedOrder(60);
        long reservation = allocate(order, firstLine(order), valuedBalance(), 20, UUID.randomUUID(), 200)
                .path("reservation").path("id").asLong();
        long owner = account("ADMIN");
        String token = login(owner);
        long issue = writer.equals("release") ? 0 : approvedIssue(order, owner, token, List.of(reservation), List.of(20));
        String route = PATH + "/" + order + "/fulfillment?reservationTrace=true&issueTrace=true";
        JsonNode before = call(get(route), token, null, 200);
        var aggregatesRead = new CountDownLatch(1);
        var writerFinished = new CountDownLatch(1);
        org.mockito.Mockito.doAnswer(invocation -> {
            Object result = invocation.callRealMethod();
            if (TransactionSynchronizationManager.isCurrentTransactionReadOnly()) {
                aggregatesRead.countDown();
                assertThat(writerFinished.await(20, TimeUnit.SECONDS)).isTrue();
            }
            return result;
        }).when(fulfillmentPosting).issued(order);
        try (var worker = Executors.newSingleThreadExecutor()) {
            var read = worker.submit(() -> call(get(route), token, null, 200));
            try {
                assertThat(aggregatesRead.await(12, TimeUnit.SECONDS)).isTrue();
                transactions.executeWithoutResult(tx -> {
                    try {
                        switch (writer) {
                            case "post", "rollback" -> issuePost(issue, UUID.randomUUID(), token, 2, 200);
                            case "release" -> releaseAllocation(order, reservation, UUID.randomUUID(), token, 200);
                            case "cancel" -> call(post("/api/v1/goods-issues/{id}/cancel", issue), token,
                                    Map.of("version", 2, "reason", "Changed shipment"), 200);
                            default -> throw new IllegalArgumentException(writer);
                        }
                    } catch (Exception error) {
                        throw new IllegalStateException(error);
                    }
                    if (writer.equals("rollback")) {
                        tx.setRollbackOnly();
                    }
                });
            } finally {
                writerFinished.countDown();
            }
            assertThat(read.get(20, TimeUnit.SECONDS)).isEqualTo(before);
        }
        JsonNode fresh = call(get(route), token, null, 200);
        JsonNode line = fresh.path("lines").get(0);
        switch (writer) {
            case "post" -> {
                assertThat(line.path("issuedBaseQuantity").asInt()).isEqualTo(20);
                assertThat(fresh.at("/reservationTrace/items/0/reservationStatus").asText()).isEqualTo("FULFILLED");
                assertThat(fresh.at("/issueTrace/items/0/issueStatus").asText()).isEqualTo("COMPLETED");
            }
            case "rollback" -> assertThat(fresh).isEqualTo(before);
            case "release" -> {
                assertThat(line.path("activeReservedBaseQuantity").asInt()).isZero();
                assertThat(fresh.at("/reservationTrace/items/0/reservationStatus").asText()).isEqualTo("RELEASED");
            }
            case "cancel" -> {
                assertThat(line.path("activeReservedBaseQuantity").asInt()).isEqualTo(20);
                assertThat(line.path("claimedReservedBaseQuantity").asInt()).isZero();
                assertThat(line.path("unclaimedReservedBaseQuantity").asInt()).isEqualTo(20);
                assertThat(fresh.at("/issueTrace/items/0/issueStatus").asText()).isEqualTo("CANCELLED");
            }
        }
    }

    @Test
    void fulfillmentReportsLegacyAndKnownNegativeCapacity() throws Exception {
        long legacyOrder = confirmedOrder(20);
        long legacyIssue = id("""
                insert into goods_issues(code,sales_order_id,customer_id,warehouse_id)
                values (?,?,?,?) returning id
                """, code(), legacyOrder, customer, warehouse);
        for (String state : List.of("PENDING_APPROVAL", "CONFIRMED", "COMPLETED")) {
            jdbc.update("update goods_issues set status=? where id=?", state, legacyIssue);
        }
        var legacy = call(get(PATH + "/" + legacyOrder + "/fulfillment"), admin, null, 200);
        assertThat(legacy.path("reconciliationStatus").asText()).isEqualTo("UNSUPPORTED_LEGACY");
        assertThat(legacy.path("fulfillmentState").asText()).isEqualTo("INDETERMINATE");
        assertThat(legacy.at("/lines/0/issuedBaseQuantity").isNull()).isTrue();
        var report = call(get("/api/v1/reports/sales").param("warehouseId",Long.toString(warehouse))
                .param("groupBy","LINE").param("includeFinancial","true"),admin,null,200).at("/rows/0");
        assertThat(report.path("evidence").asText()).isEqualTo("UNSUPPORTED");
        assertThat(report.has("posted")).isFalse();
        assertThat(report.has("outstanding")).isFalse();
        assertThat(report.at("/postingValue/evidence").asText()).isEqualTo("UNSUPPORTED");
        assertThat(report.path("postingValue").has("amount")).isFalse();
        assertThat(legacy.at("/lines/0/remainingAllocationCapacity").isNull()).isTrue();
        assertThat(legacy.at("/lines/0/issueCost/financialEvidenceStatus").asText()).isEqualTo("UNSUPPORTED_LEGACY");

        long order = confirmedOrder(20);
        long line = firstLine(order);
        allocate(order, line, valuedBalance(), 20, UUID.randomUUID(), 200);
        var before = inventory();
        transactions.executeWithoutResult(tx -> {
            jdbc.execute("alter table sales_order_items disable trigger user");
            jdbc.update("update sales_order_items set quantity=19, entered_quantity=19 where id=?", line);
            try {
                var discrepancy = call(get(PATH + "/" + order + "/fulfillment"), admin, null, 200);
                assertThat(discrepancy.path("reconciliationStatus").asText()).isEqualTo("DISCREPANCY");
                assertThat(discrepancy.path("fulfillmentState").asText()).isEqualTo("INDETERMINATE");
                assertThat(discrepancy.at("/lines/0/issuedBaseQuantity").decimalValue()).isEqualByComparingTo("0");
                assertThat(discrepancy.at("/lines/0/remainingAllocationCapacity").decimalValue()).isEqualByComparingTo("-1");
            } catch (Exception error) {
                throw new IllegalStateException(error);
            }
            tx.setRollbackOnly();
        });
        assertThat(inventory()).isEqualTo(before);
    }

    @Test
    void fulfillmentReconcilesNinetyThousandDongUnitPriceAgainstSixtyThousandDongIssueCost() throws Exception {
        long order = call(post(PATH), admin, Map.of("warehouseId", warehouse, "customerId", customer,
                "lines", List.of(line(unit, 10, 90000))), 201).at("/order/id").asLong();
        step(order, "submit", 0, 200);
        step(order, "approve", 1, 200);
        long balance = valuedBalance();
        long location = jdbc.queryForObject("select location_id from stock_balances where id=?", Long.class, balance);
        postPurchaseReceipt(location, 50, 80000);
        assertIssueValue(balance, "150", "0", "9000000");
        long reservation = allocate(order, firstLine(order), balance, 10, UUID.randomUUID(), 200)
                .at("/reservation/id").asLong();
        long owner = account("ADMIN");
        String token = login(owner);
        long issue = approvedIssue(order, owner, token, List.of(reservation), List.of(10));
        issuePost(issue, UUID.randomUUID(), token, 2, 200);
        assertIssueValue(balance, "140", "0", "8400000");
        var line = call(get(PATH + "/" + order + "/fulfillment"), token, null, 200).at("/lines/0");
        assertThat(line.path("issuedBaseQuantity").decimalValue()).isEqualByComparingTo("10");
        assertThat(line.at("/commercial/unitPrice").decimalValue()).isEqualByComparingTo("90000");
        assertThat(line.at("/commercial/orderedAmount").decimalValue()).isEqualByComparingTo("900000");
        assertThat(line.at("/commercial/currency").asText()).isEqualTo("VND");
        assertThat(line.at("/issueCost/historicalIssuedValue").decimalValue()).isEqualByComparingTo("600000");
        assertThat(line.at("/issueCost/financialEvidenceStatus").asText()).isEqualTo("VERIFIED");
        assertThat(line.at("/issueCost/currency").asText()).isEqualTo("VND");
    }

    @Test
    void fulfillmentKeepsFrozenCommercialTermsAndHistoricalCostIndependent() throws Exception {
        long carton = id("insert into units(code,name) values (?, 'Carton') returning id", code());
        long conversion = id("""
                insert into unit_conversions(product_id,from_unit_id,to_unit_id,factor)
                values (?,?,?,10) returning id
                """, product, carton, unit);
        long order = call(post(PATH), admin, Map.of("warehouseId", warehouse, "customerId", customer,
                "lines", List.of(line(carton, 3, 30000))), 201).at("/order/id").asLong();
        step(order, "submit", 0, 200);
        step(order, "approve", 1, 200);
        long balance = valuedBalance();
        long reservation = allocate(order, firstLine(order), balance, 20, UUID.randomUUID(), 200)
                .at("/reservation/id").asLong();
        long owner = account("ADMIN");
        String token = login(owner);
        String credential = selectIssue(order, reservation, owner, 200);
        var created = call(post("/api/v1/goods-issues"), token, Map.of("salesOrderId", order, "lines", List.of(
                Map.of("credential", credential, "enteredUnitId", carton, "enteredQuantity", 2))), 201);
        long issue = created.at("/issue/id").asLong();
        String issuePath = "/api/v1/goods-issues/{id}";
        call(post(issuePath + "/submit", issue), token, Map.of("version", 0), 200);
        call(post(issuePath + "/approve", issue), token, Map.of("version", 1), 200);
        issuePost(issue, UUID.randomUUID(), token, 2, 200);
        jdbc.update("update unit_conversions set factor=12, version=version+1 where id=?", conversion);
        long location = jdbc.queryForObject("select location_id from stock_balances where id=?", Long.class, balance);
        postPurchaseReceipt(location, 40, 80000);
        assertIssueValue(balance, "120", "0", "7200000");

        String route = PATH + "/" + order + "/fulfillment?issueTrace=true";
        var verified = call(get(route), token, null, 200);
        assertThat(verified.at("/lines/0/orderedBaseQuantity").decimalValue()).isEqualByComparingTo("30");
        assertThat(verified.at("/lines/0/issuedBaseQuantity").decimalValue()).isEqualByComparingTo("20");
        assertThat(verified.at("/lines/0/commercial/orderedAmount").decimalValue()).isEqualByComparingTo("90000");
        assertThat(verified.at("/lines/0/commercial/currency").asText()).isEqualTo("VND");
        assertThat(verified.at("/lines/0/issueCost/historicalIssuedValue").decimalValue()).isEqualByComparingTo("1000000");
        long movement = verified.at("/issueTrace/items/0/movementId").asLong();
        long viewer = account("VIEWER");
        grant(viewer, "SALES_ORDER_READ", "GOODS_ISSUE_READ", "SALES_PRICE_READ");
        jdbc.update("insert into user_warehouse_access(user_id,warehouse_id,assigned_by) values (?,?,?)",
                viewer, warehouse, owner);
        String scoped = login(viewer);
        var hidden = call(get(route), scoped, null, 200);
        assertThat(hidden.at("/lines/0/issueCost").isMissingNode()).isTrue();
        var before = inventory();
        transactions.executeWithoutResult(tx -> {
            jdbc.execute("alter table stock_posting_evidence disable trigger stock_posting_evidence_append_only");
            jdbc.update("update stock_posting_evidence set value_delta=1000000 where movement_id=?", movement);
            try {
                var anomalous = call(get(route), token, null, 200);
                assertThat(anomalous.at("/lines/0/issueCost/financialEvidenceStatus").asText()).isEqualTo("DISCREPANCY");
                assertThat(anomalous.at("/lines/0/issueCost/historicalIssuedValue").isNull()).isTrue();
                assertThat(anomalous.path("reconciliationStatus").asText()).isEqualTo("VERIFIED");
                assertThat(anomalous.at("/lines/0/issuedBaseQuantity")).isEqualTo(verified.at("/lines/0/issuedBaseQuantity"));
                assertThat(call(get(route), scoped, null, 200)).isEqualTo(hidden);
            } catch (Exception error) {
                throw new IllegalStateException(error);
            }
            tx.setRollbackOnly();
        });
        assertThat(inventory()).isEqualTo(before);
    }

    @Test
    void fulfillmentIssuePlanRestrictsUnrelatedDocumentHistory() throws Exception {
        long order = confirmedOrder(60);
        long balance = valuedBalance();
        long owner = account("ADMIN");
        String token = login(owner);
        long reservation = allocate(order, firstLine(order), balance, 20, UUID.randomUUID(), 200)
                .path("reservation").path("id").asLong();
        long issue = approvedIssue(order, owner, token, List.of(reservation), List.of(20));
        issuePost(issue, UUID.randomUUID(), token, 2, 200);
        long coordinate = jdbc.queryForObject("select location_id from stock_balances where id=?", Long.class, balance);
        transactions.executeWithoutResult(tx -> {
            String prefix = code();
            jdbc.update("""
                    INSERT INTO sales_orders(code,customer_id)
                    SELECT ? || n, ? FROM generate_series(1,10000) n
                    """, prefix, customer);
            jdbc.update("""
                    INSERT INTO goods_issues(code,warehouse_id,customer_id,sales_order_id)
                    SELECT code, ?, customer_id, id FROM sales_orders WHERE code LIKE ?
                    """, warehouse, prefix + "%");
            jdbc.update("""
                    INSERT INTO sales_order_items(sales_order_id,product_id,quantity,unit_price)
                    SELECT id, ?, 1, 1 FROM sales_orders WHERE code LIKE ?
                    """, product, prefix + "%");
            jdbc.update("""
                    INSERT INTO goods_issue_items(goods_issue_id,warehouse_id,product_id,location_id,quantity,
                        unit_cost,sales_order_id,sales_order_item_id)
                    SELECT g.id,g.warehouse_id,s.product_id,?,1,0,g.sales_order_id,s.id
                    FROM goods_issues g JOIN sales_order_items s ON s.sales_order_id=g.sales_order_id
                    WHERE g.code LIKE ?
                    """, coordinate, prefix + "%");
            jdbc.execute("ANALYZE sales_orders, sales_order_items, goods_issues, goods_issue_items");
            Class<?> type = com.nguyentandung.stockflow.wms.sales.application.SalesFulfillmentService.class;
            String from = (String) org.springframework.test.util.ReflectionTestUtils.getField(type, "ISSUES");
            String verification = (String) org.springframework.test.util.ReflectionTestUtils.getField(type, "VERIFIED_ISSUE");
            var named = new org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate(jdbc);
            var plan = named.queryForList("EXPLAIN (ANALYZE, BUFFERS) SELECT i.id, " + verification
                            + ", e.value_delta, e.currency\n" + from,
                    Map.of("order", order, "warehouse", warehouse), String.class);
            assertThat(plan).anySatisfy(row -> assertThat(row).contains("Execution Time:"));
            System.out.println("Phase 8.6 issue plan with 10000 unrelated orders and issues");
            plan.forEach(System.out::println);
            var cursorPlan = named.queryForList("EXPLAIN (ANALYZE, BUFFERS) SELECT i.id, " + verification
                            + "\n" + from + " AND i.id>:after ORDER BY i.id LIMIT 21",
                    Map.of("order", order, "warehouse", warehouse, "after", 0), String.class);
            assertThat(cursorPlan).anySatisfy(row -> assertThat(row).contains("Execution Time:"));
            System.out.println("Phase 8.6 issue cursor plan");
            cursorPlan.forEach(System.out::println);
            tx.setRollbackOnly();
        });
    }

    private void assertFulfillment(String route, String token, int reserved, int issued, int outstanding,
                                   int capacity) throws Exception {
        var item = call(get(route), token, null, 200).path("lines").get(0);
        assertThat(item.path("orderedBaseQuantity").asInt()).isEqualTo(60);
        assertThat(item.path("activeReservedBaseQuantity").asInt()).isEqualTo(reserved);
        assertThat(item.path("issuedBaseQuantity").asInt()).isEqualTo(issued);
        assertThat(item.path("outstandingBaseQuantity").asInt()).isEqualTo(outstanding);
        assertThat(item.path("remainingAllocationCapacity").asInt()).isEqualTo(capacity);
    }

    @Test
    void fulfillmentPlansUseTargetKeysAgainstDeepEconomicHistory() throws Exception {
        long empty = call(post(PATH), admin, Map.of("warehouseId", warehouse, "customerId", customer), 201)
                .at("/order/id").asLong();
        long large = confirmedOrder(63);
        long order = call(post(PATH), admin, Map.of("warehouseId", warehouse, "customerId", customer,
                "lines", List.of(line(unit, 60, 120), line(unit, 60, 120))), 201).at("/order/id").asLong();
        step(order, "submit", 0, 200);
        step(order, "approve", 1, 200);
        long balance = valuedBalance();
        jdbc.update("update stock_balances set quantity_on_hand=200 where id=?", balance);
        jdbc.update("""
                update inventory_valuations set physical_quantity=200, inventory_value=10000000
                where warehouse_id=? and product_id=?
                """, warehouse, product);
        long owner = account("ADMIN");
        String token = login(owner);
        postFulfillmentHistory(large, balance, owner, token);
        allocate(large, firstLine(large), balance, 3, UUID.randomUUID(), 200);
        var reservations = postFulfillmentHistory(order, balance, owner, token);
        long issueCursor = jdbc.queryForObject("""
                select id from goods_issue_items where sales_order_id=? order by id offset 109 limit 1
                """, Long.class, order);
        long location = jdbc.queryForObject("select location_id from stock_balances where id=?", Long.class, balance);
        String route = PATH + "/" + order + "/fulfillment";
        String lateRoute = route + "?reservationTrace=true&issueTrace=true&afterReservationId="
                + reservations.get(109) + "&afterIssueLineId=" + issueCursor;
        long scopedUser = account("WAREHOUSE_MANAGER");
        jdbc.update("insert into user_warehouse_access(user_id,warehouse_id,assigned_by) values (?,?,?)",
                scopedUser, warehouse, owner);
        String scopedToken = login(scopedUser);
        measureFulfillment("split clean history", route, token);
        try {
            transactions.executeWithoutResult(tx -> {
                seedUnrelatedEconomicHistory(balance, location, owner);
                jdbc.execute("""
                        ANALYZE sales_orders, sales_order_items, goods_issues, goods_issue_items, stock_reservations,
                        stock_reservation_operations, stock_movements, stock_posting_evidence, goods_issue_posting_operations
                        """);
                try {
                    measureFulfillment("empty deep history", PATH + "/" + empty + "/fulfillment", token);
                    measureFulfillment("split deep history", route, token);
                    measureFulfillment("split deep history late traces", lateRoute, token);
                    measureFulfillment("split scoped nonfinancial late traces", lateRoute, scopedToken);
                } catch (Exception error) {
                    throw new IllegalStateException(error);
                }
                jdbc.execute("LOAD 'auto_explain'");
                jdbc.execute("SET LOCAL auto_explain.log_analyze = on");
                jdbc.execute("SET LOCAL auto_explain.log_buffers = on");
                jdbc.execute("SET LOCAL auto_explain.log_min_duration = 0");
                try {
                    jdbc.execute("select 'phase86 empty order plans'");
                    var draft = call(get(PATH + "/" + empty + "/fulfillment?reservationTrace=true&issueTrace=true"),
                            token, null, 200);
                    assertThat(draft.path("lines").size()).isZero();
                    jdbc.execute("select 'phase86 large single-line order plans'");
                    var single = call(get(PATH + "/" + large + "/fulfillment?reservationTrace=true&issueTrace=true"),
                            token, null, 200);
                    assertThat(single.path("fulfillmentState").asText()).isEqualTo("PARTIALLY_ISSUED");
                    assertThat(single.at("/lines/0/activeReservedBaseQuantity").decimalValue()).isEqualByComparingTo("3");
                    assertThat(single.at("/lines/0/issuedBaseQuantity").decimalValue()).isEqualByComparingTo("60");
                    jdbc.execute("select 'phase86 first page plans'");
                    var first = call(get(route + "?reservationTrace=true&issueTrace=true"), token, null, 200);
                    assertThat(first.path("reconciliationStatus").asText()).isEqualTo("VERIFIED");
                    assertThat(first.path("fulfillmentState").asText()).isEqualTo("FULFILLED");
                    assertThat(first.at("/reservationTrace/items").size()).isEqualTo(20);
                    assertThat(first.at("/issueTrace/items").size()).isEqualTo(20);
                    for (var line : first.path("lines")) {
                        assertThat(line.path("issuedBaseQuantity").decimalValue()).isEqualByComparingTo("60");
                        assertThat(line.at("/issueCost/historicalIssuedValue").decimalValue()).isEqualByComparingTo("3000000");
                    }
                    jdbc.execute("select 'phase86 late page plans'");
                    var late = call(get(lateRoute), token, null, 200);
                    assertThat(late.path("lines")).isEqualTo(first.path("lines"));
                    assertThat(late.at("/reservationTrace/items").size()).isEqualTo(10);
                    assertThat(late.at("/issueTrace/items").size()).isEqualTo(10);
                    assertThat(late.at("/reservationTrace/nextAfterId").isNull()).isTrue();
                    assertThat(late.at("/issueTrace/nextAfterId").isNull()).isTrue();
                } catch (Exception error) {
                    throw new IllegalStateException(error);
                }
                tx.setRollbackOnly();
            });
        } finally {
            String log = postgres.getLogs();
            int plans = log.lastIndexOf("Query Text: select 'phase86 empty order plans'");
            if (plans >= 0) {
                System.out.println(log.substring(plans));
            }
        }
        assertThat(postgres.getLogs()).contains("Query Text: select 'phase86 late page plans'", "Buffers:");
    }

    private void measureFulfillment(String scenario, String route, String token) throws Exception {
        for (int warmup = 0; warmup < 5; warmup++) {
            call(get(route), token, null, 200);
        }
        long[] elapsed = new long[20];
        for (int sample = 0; sample < elapsed.length; sample++) {
            long start = System.nanoTime();
            call(get(route), token, null, 200);
            elapsed[sample] = System.nanoTime() - start;
        }
        java.util.Arrays.sort(elapsed);
        System.out.printf(java.util.Locale.ROOT,
                "Phase 8.9 MockMvc %s samples=%d warmups=5 min=%.3fms median=%.3fms p95=%.3fms max=%.3fms%n",
                scenario, elapsed.length, elapsed[0] / 1e6, (elapsed[9] + elapsed[10]) / 2e6,
                elapsed[18] / 1e6, elapsed[19] / 1e6);
    }

    private List<Long> postFulfillmentHistory(long order, long balance, long owner, String token) throws Exception {
        var salesLines = call(get(PATH + "/" + order), token, null, 200).path("lines");
        var reservations = new ArrayList<Long>();
        for (var source : salesLines) {
            for (int batch = 0; batch < 3; batch++) {
                var claims = new ArrayList<Long>();
                for (int index = 0; index < 20; index++) {
                    long reservation = allocate(order, source.path("id").asLong(), balance, 1, UUID.randomUUID(), 200)
                            .at("/reservation/id").asLong();
                    claims.add(reservation);
                    reservations.add(reservation);
                }
                long issue = approvedIssue(order, owner, token, claims, Collections.nCopies(20, 1));
                issuePost(issue, UUID.randomUUID(), token, 2, 200);
            }
        }
        return reservations;
    }

    private void seedUnrelatedEconomicHistory(long balance, long location, long owner) {
        String prefix = code();
        jdbc.update("""
                INSERT INTO sales_orders(code,customer_id,warehouse_id,currency)
                SELECT ? || n, ?, ?, 'VND' FROM generate_series(1,10000) n
                """, prefix, customer, warehouse);
        jdbc.update("""
                INSERT INTO sales_order_items(sales_order_id,product_id,quantity,unit_price,order_unit_id,
                    base_unit_id,entered_quantity,conversion_factor,conversion_direction)
                SELECT id, ?, 1, 1, ?, ?, 1, 1, 'IDENTITY' FROM sales_orders WHERE code LIKE ?
                """, product, unit, unit, prefix + "%");
        for (String state : List.of("PENDING_APPROVAL", "CONFIRMED")) {
            jdbc.update("UPDATE sales_orders SET status=?, version=version+1 WHERE code LIKE ?", state, prefix + "%");
        }
        jdbc.update("""
                INSERT INTO goods_issues(code,warehouse_id,customer_id,sales_order_id,trusted_claims)
                SELECT code, warehouse_id, customer_id, id, true FROM sales_orders WHERE code LIKE ?
                """, prefix + "%");
        jdbc.update("""
                INSERT INTO stock_reservations(stock_balance_id,sales_order_item_id,product_id,quantity,created_by)
                SELECT ?,s.id,s.product_id,1,?
                FROM sales_order_items s JOIN goods_issues g ON g.sales_order_id=s.sales_order_id
                WHERE g.code LIKE ?
                """, balance, owner, prefix + "%");
        jdbc.update("""
                INSERT INTO stock_reservation_operations(operation_id,reservation_id,action,actor_id)
                SELECT gen_random_uuid(),r.id,'CREATE',?
                FROM stock_reservations r JOIN sales_order_items s ON s.id=r.sales_order_item_id
                JOIN goods_issues g ON g.sales_order_id=s.sales_order_id WHERE g.code LIKE ?
                """, owner, prefix + "%");
        jdbc.update("""
                INSERT INTO goods_issue_items(goods_issue_id,warehouse_id,product_id,location_id,quantity,
                    unit_cost,sales_order_id,sales_order_item_id,reservation_id,live_claim,entered_unit_id,
                    base_unit_id,entered_quantity,conversion_factor,conversion_direction)
                SELECT g.id,g.warehouse_id,s.product_id,?,1,0,g.sales_order_id,s.id,r.id,true,?,?,1,1,'IDENTITY'
                FROM goods_issues g JOIN sales_order_items s ON s.sales_order_id=g.sales_order_id
                JOIN stock_reservations r ON r.sales_order_item_id=s.id WHERE g.code LIKE ?
                """, location, unit, unit, prefix + "%");
        jdbc.execute("ANALYZE goods_issues, goods_issue_items, stock_reservations");
        for (String state : List.of("PENDING_APPROVAL", "CONFIRMED")) {
            jdbc.update("UPDATE goods_issues SET status=?, version=version+1 WHERE code LIKE ?", state, prefix + "%");
        }
        jdbc.update("""
                UPDATE goods_issue_items i SET live_claim=false FROM goods_issues g
                WHERE g.id=i.goods_issue_id AND g.code LIKE ?
                """, prefix + "%");
        jdbc.update("""
                UPDATE stock_reservations r SET status='FULFILLED', version=r.version+1
                FROM goods_issue_items i JOIN goods_issues g ON g.id=i.goods_issue_id
                WHERE r.id=i.reservation_id AND g.code LIKE ?
                """, prefix + "%");
        jdbc.update("""
                INSERT INTO stock_movements(warehouse_id,location_id,product_id,posting_key,ref_type,ref_id,
                    ref_line_id,movement_type,quantity,unit_cost,created_by)
                SELECT i.warehouse_id,i.location_id,i.product_id,g.code,'GOODS_ISSUE',g.id,i.id,'ISSUE',-1,50000,?
                FROM goods_issue_items i JOIN goods_issues g ON g.id=i.goods_issue_id WHERE g.code LIKE ?
                """, owner, prefix + "%");
        jdbc.update("""
                INSERT INTO stock_posting_evidence(movement_id,original_quantity,original_unit_id,base_unit_id,
                    factor,direction,currency,value_delta)
                SELECT id,1,?,?,1,'IDENTITY','VND',-50000 FROM stock_movements WHERE posting_key LIKE ?
                """, unit, unit, prefix + "%");
        jdbc.update("""
                INSERT INTO stock_reservation_operations(operation_id,reservation_id,action,actor_id,movement_id)
                SELECT gen_random_uuid(),i.reservation_id,'CONSUME',?,m.id
                FROM stock_movements m JOIN goods_issue_items i ON i.id=m.ref_line_id
                WHERE m.posting_key LIKE ?
                """, owner, prefix + "%");
        jdbc.update("UPDATE goods_issues SET status='COMPLETED', version=version+1 WHERE code LIKE ?", prefix + "%");
        jdbc.update("""
                INSERT INTO goods_issue_posting_operations(issue_id,operation_uuid,admitted_version,canonical_version,
                    request_sha256,posted_version,actor_id,posted_at,original_result)
                SELECT g.id,g.key,2,1,decode(repeat('00',32),'hex'),3,?,now(),
                    jsonb_build_object('goodsIssueId',g.id,'operationId',g.key,'goodsIssueStatus','COMPLETED',
                        'goodsIssueVersion',3,'movements',jsonb_build_array(jsonb_build_object(
                            'issueLineId',i.id,'salesOrderLineId',i.sales_order_item_id,
                            'movementId',m.id,'signedBaseQuantity',m.quantity)),'fulfillment','[]'::jsonb)
                FROM (SELECT id,gen_random_uuid() key FROM goods_issues WHERE code LIKE ?) g
                JOIN goods_issue_items i ON i.goods_issue_id=g.id
                JOIN stock_reservation_operations op ON op.reservation_id=i.reservation_id AND op.action='CONSUME'
                JOIN stock_movements m ON m.id=op.movement_id
                """, owner, prefix + "%");
        jdbc.execute("SET CONSTRAINTS ALL IMMEDIATE");
    }

    @Test
    void goodsIssuePostingConsumesWholeClaimsAndReplaysOriginalPartialFulfillment() throws Exception {
        long order = confirmedOrder(60);
        long source = firstLine(order);
        long balance = valuedBalance();
        long first = allocate(order, source, balance, 20, UUID.randomUUID(), 200).path("reservation").path("id").asLong();
        long second = allocate(order, source, balance, 40, UUID.randomUUID(), 200).path("reservation").path("id").asLong();
        long preparer = account("ADMIN");
        String token = login(preparer);
        long issueA = approvedIssue(order, preparer, token, List.of(first), List.of(20));
        long issueB = approvedIssue(order, preparer, token, List.of(second), List.of(40));
        UUID key = UUID.randomUUID();
        var partial = issuePost(issueA, key, token, 2, 200);
        assertThat(partial.path("salesOrderStatus").asText()).isEqualTo("CONFIRMED");
        assertThat(partial.path("fulfillment").get(0).path("outstandingBaseQuantity").asInt()).isEqualTo(40);
        assertIssueValue(balance, "80", "40", "4000000");
        var exact = issuePost(issueB, UUID.randomUUID(), token, 2, 200);
        assertThat(exact.path("salesOrderStatus").asText()).isEqualTo("COMPLETED");
        assertThat(exact.path("fulfillment").get(0).path("outstandingBaseQuantity").asInt()).isZero();
        assertIssueValue(balance, "40", "0", "2000000");
        assertThat(issuePost(issueA, key, token, 2, 200)).isEqualTo(partial);
        issuePost(issueA, key, token, 3, 409);
        issuePost(issueB, key, token, 2, 409);
        assertThat(partial.toString()).doesNotContain("unitCost", "valueDelta", "requestSha256", "unitPrice");
        assertThat(jdbc.queryForObject("""
                select sum(e.value_delta) from stock_posting_evidence e join stock_movements m on m.id=e.movement_id
                where m.ref_type='GOODS_ISSUE' and m.ref_id in (?,?)
                """, BigDecimal.class, issueA, issueB)).isEqualByComparingTo("-3000000");
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"replay", "second line", "audit", "completion"})
    void goodsIssueFailureRollsBackEveryLineAndRetryDepletesExactValue(String failure) throws Exception {
        long order = confirmedOrder(100);
        long source = firstLine(order);
        long balance = valuedBalance();
        jdbc.update("update inventory_valuations set inventory_value=5000000.000000000001 where warehouse_id=? and product_id=?",
                warehouse, product);
        long first = allocate(order, source, balance, 33, UUID.randomUUID(), 200).path("reservation").path("id").asLong();
        long second = allocate(order, source, balance, 67, UUID.randomUUID(), 200).path("reservation").path("id").asLong();
        long preparer = account("ADMIN");
        String token = login(preparer);
        long issue = approvedIssue(order, preparer, token, List.of(first, second), List.of(33, 67));
        UUID key = UUID.randomUUID();
        var before = inventory();
        record TriggerPoint(String event, String table, String condition) {}
        long lastLine = jdbc.queryForObject("select max(id) from goods_issue_items where goods_issue_id=?",
                Long.class, issue);
        var point = switch (failure) {
            case "replay" -> new TriggerPoint("insert", "goods_issue_posting_operations", "");
            case "second line" -> new TriggerPoint("insert", "stock_movements",
                    "when (new.ref_type='GOODS_ISSUE' and new.ref_line_id=" + lastLine + ")");
            case "audit" -> new TriggerPoint("insert", "audit_logs", "when (new.action='GOODS_ISSUE_POSTED')");
            case "completion" -> new TriggerPoint("update", "sales_orders", "when (new.status='COMPLETED')");
            default -> throw new IllegalArgumentException("Unexpected fixture");
        };
        jdbc.execute("""
                create function reject_isolated_issue_post() returns trigger language plpgsql as $$
                begin raise exception 'isolated issue posting failure'; end
                $$
                """);
        jdbc.execute("create trigger reject_isolated_issue_post before " + point.event() + " on " + point.table()
                + " for each row " + point.condition() + " execute function reject_isolated_issue_post()");
        try {
            assertThatThrownBy(() -> issuePost(issue, key, token, 2, 200))
                    .hasStackTraceContaining("isolated issue posting failure");
        } finally {
            jdbc.execute("drop trigger reject_isolated_issue_post on " + point.table());
            jdbc.execute("drop function reject_isolated_issue_post()");
        }
        assertThat(inventory()).isEqualTo(before);
        assertThat(jdbc.queryForObject("select count(*) from goods_issue_items where goods_issue_id=? and live_claim",
                Long.class, issue)).isEqualTo(2);
        issuePost(issue, key, token, 2, 200);
        assertIssueValue(balance, "0", "0", "0");
        assertThat(jdbc.queryForObject("""
                select sum(e.value_delta) from stock_posting_evidence e join stock_movements m on m.id=e.movement_id
                where m.ref_type='GOODS_ISSUE' and m.ref_id=?
                """, BigDecimal.class, issue)).isEqualByComparingTo("-5000000.000000000001");
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {true, false})
    void goodsIssuePostsWaitAndReturnOneCommittedResult(boolean sameKey) throws Exception {
        long order = confirmedOrder(20);
        long reservation = allocate(order, firstLine(order), valuedBalance(), 20, UUID.randomUUID(), 200)
                .path("reservation").path("id").asLong();
        long preparer = account("ADMIN");
        String token = login(preparer);
        long issue = approvedIssue(order, preparer, token, List.of(reservation), List.of(20));
        UUID key = UUID.randomUUID();
        var original = new java.util.concurrent.atomic.AtomicReference<JsonNode>();
        whileProductWaits(() -> {
            var result = issuePost(issue, key, token, 2, 200);
            original.set(result);
            return result;
        }, () -> {
            var result = issuePost(issue, sameKey ? key : UUID.randomUUID(), token, 2, sameKey ? 200 : 409);
            if (sameKey) {
                assertThat(result).isEqualTo(original.get());
            }
            return result;
        });
        assertThat(jdbc.queryForObject("select count(*) from goods_issue_posting_operations where issue_id=?",
                Long.class, issue)).isEqualTo(1);
    }

    @Test
    void issueUsesPostingTimeAverageAfterReceiptAndRetainsOriginalReplayAfterAnotherReceipt() throws Exception {
        long order = confirmedOrder(30);
        long balance = valuedBalance();
        long reservation = allocate(order, firstLine(order), balance, 30, UUID.randomUUID(), 200)
                .path("reservation").path("id").asLong();
        long preparer = account("ADMIN");
        String token = login(preparer);
        long issue = approvedIssue(order, preparer, token, List.of(reservation), List.of(30));
        long location = jdbc.queryForObject("select location_id from stock_balances where id=?", Long.class, balance);
        UUID key = UUID.randomUUID();
        var result = new java.util.concurrent.atomic.AtomicReference<JsonNode>();
        whileProductWaits(() -> {
            var receipt = postPurchaseReceipt(location, 50, 80000);
            assertIssueValue(balance, "150", "30", "9000000");
            return receipt;
        }, () -> {
            var posted = issuePost(issue, key, token, 2, 200);
            result.set(posted);
            return posted;
        });
        var posted = result.get();
        assertIssueValue(balance, "120", "0", "7200000");
        long movement = posted.path("movements").get(0).path("movementId").asLong();
        postPurchaseReceipt(location, 20, 20000);
        assertThat(issuePost(issue, key, token, 2, 200)).isEqualTo(posted);
        assertIssueValue(balance, "140", "0", "7600000");
        assertThat(jdbc.queryForObject("select value_delta from stock_posting_evidence where movement_id=?",
                BigDecimal.class, movement)).isEqualByComparingTo("-1800000");
        var fulfillment = call(get(PATH + "/" + order + "/fulfillment"), token, null, 200);
        assertThat(fulfillment.at("/lines/0/issuedBaseQuantity").decimalValue()).isEqualByComparingTo("30");
        assertThat(fulfillment.at("/lines/0/issueCost/historicalIssuedValue").decimalValue())
                .isEqualByComparingTo("1800000");
    }

    @Test
    void postingRequiresCoreAndFirstWriteGrantsAndRejectsFutureIssueDate() throws Exception {
        long order = confirmedOrder(20);
        long reservation = allocate(order, firstLine(order), valuedBalance(), 20, UUID.randomUUID(), 200)
                .path("reservation").path("id").asLong();
        long preparer = account("ADMIN");
        String token = login(preparer);
        var payload = new java.util.HashMap<>(issueInput(order, selectIssue(order, reservation, preparer, 200), 20));
        payload.put("issuedAt", "2099-01-01T00:00:00Z");
        long issue = call(post("/api/v1/goods-issues"), token, payload, 201).path("issue").path("id").asLong();
        call(post("/api/v1/goods-issues/{id}/submit", issue), token, Map.of("version", 0), 200);
        call(post("/api/v1/goods-issues/{id}/approve", issue), token, Map.of("version", 1), 200);
        var before = inventory();
        UUID key = UUID.randomUUID();
        issuePost(issue, key, null, 2, 401);
        long viewer = account("WAREHOUSE_STAFF");
        jdbc.update("insert into user_warehouse_access(user_id,warehouse_id,assigned_by) values (?,?,?)",
                viewer, warehouse, viewer);
        issuePost(issue, key, login(viewer), 2, 403);
        long operations = account("VIEWER");
        grant(operations, "GOODS_ISSUE_COMPLETE", "SALES_ORDER_READ", "INVENTORY_RESERVE");
        jdbc.update("insert into user_warehouse_access(user_id,warehouse_id,assigned_by) values (?,?,?)",
                operations, warehouse, operations);
        // A separate role proves the core and conversion checks are independent.
        jdbc.update("delete from user_roles where user_id=? and role_id=(select id from roles where code='VIEWER')",
                operations);
        issuePost(issue, key, login(operations), 2, 403);
        issuePost(issue, key, token, 2, 422);
        assertThat(inventory()).isEqualTo(before);
    }

    @Test
    void phase88IssueFirstSerializesWithOppositeOrderMultilineReceipt() throws Exception {
        long firstProduct = product;
        long firstBalance = valuedBalance();
        product = id("insert into products(sku,name,base_unit_id) values (?, 'Second product', ?) returning id", code(), unit);
        long secondBalance = valuedBalance();
        long firstLocation = jdbc.queryForObject("select location_id from stock_balances where id=?", Long.class, firstBalance);
        long secondLocation = jdbc.queryForObject("select location_id from stock_balances where id=?", Long.class, secondBalance);
        var firstSale = Map.<String, Object>of("productId", firstProduct, "orderUnitId", unit, "quantity", 30, "unitPrice", 90000);
        var sale = call(post(PATH), admin, Map.of("warehouseId", warehouse, "customerId", customer,
                "lines", List.of(firstSale, line(unit, 20, 90000))), 201);
        long order = sale.at("/order/id").asLong();
        step(order, "submit", 0, 200);
        step(order, "approve", 1, 200);
        long first = allocate(order, sale.at("/lines/0/id").asLong(), firstBalance, 30, UUID.randomUUID(), 200)
                .at("/reservation/id").asLong();
        long second = allocate(order, sale.at("/lines/1/id").asLong(), secondBalance, 20, UUID.randomUUID(), 200)
                .at("/reservation/id").asLong();
        long owner = account("ADMIN");
        String token = login(owner);
        long issue = approvedIssue(order, owner, token, List.of(first, second), List.of(30, 20));
        var firstPurchase = Map.<String, Object>of("productId", firstProduct, "orderUnitId", unit, "quantity", 50, "unitPrice", 80000);
        long receipt = prepareReceipt(List.of(line(unit, 40, 70000), firstPurchase),
                List.of(secondLocation, firstLocation), List.of(40, 50));

        UUID issueKey = UUID.randomUUID();
        UUID receiptKey = UUID.randomUUID();
        whileProductWaits(() -> {
            var posted = issuePost(issue, issueKey, token, 2, 200);
            assertThat(posted.path("salesOrderStatus").asText()).isEqualTo("COMPLETED");
            assertPool(firstBalance, firstProduct, "70", "3500000");
            assertPool(secondBalance, product, "80", "4000000");
            return posted;
        }, () -> postReceipt(receipt, receiptKey));
        assertPool(firstBalance, firstProduct, "120", "7500000");
        assertPool(secondBalance, product, "120", "6800000");
        assertThat(jdbc.queryForList("""
                select e.value_delta from stock_posting_evidence e join stock_movements m on m.id=e.movement_id
                where m.ref_type='GOODS_ISSUE' and m.ref_id=? order by m.product_id
                """, BigDecimal.class, issue)).usingElementComparator(BigDecimal::compareTo)
                .containsExactly(new BigDecimal("-1500000"), new BigDecimal("-1000000"));
        assertThat(jdbc.queryForList("""
                select e.value_delta from stock_posting_evidence e join stock_movements m on m.id=e.movement_id
                where m.ref_type='GOODS_RECEIPT' and m.ref_id=? order by m.product_id
                """, BigDecimal.class, receipt)).usingElementComparator(BigDecimal::compareTo)
                .containsExactly(new BigDecimal("4000000"), new BigDecimal("2800000"));
        var postedState = inventory();
        issuePost(issue, issueKey, token, 2, 200);
        postReceipt(receipt, receiptKey);
        assertThat(inventory()).isEqualTo(postedState);
    }

    private void assertPool(long balance, long productId, String quantity, String value) {
        assertThat(jdbc.queryForObject("select quantity_on_hand from stock_balances where id=?", BigDecimal.class, balance))
                .isEqualByComparingTo(quantity);
        assertThat(jdbc.queryForObject("select quantity_reserved from stock_balances where id=?", BigDecimal.class, balance))
                .isZero();
        var pool = jdbc.queryForMap("select physical_quantity,inventory_value from inventory_valuations where warehouse_id=? and product_id=?",
                warehouse, productId);
        assertThat((BigDecimal) pool.get("physical_quantity")).isEqualByComparingTo(quantity);
        assertThat((BigDecimal) pool.get("inventory_value")).isEqualByComparingTo(value);
    }

    private JsonNode postPurchaseReceipt(long location, int quantity, int cost) throws Exception {
        return postReceipt(prepareReceipt(List.of(line(unit, quantity, cost)), List.of(location), List.of(quantity)),
                UUID.randomUUID());
    }

    private long prepareReceipt(List<Map<String, Object>> lines, List<Long> locations, List<Integer> quantities) throws Exception {
        long supplier = id("insert into suppliers(code,name) values (?, 'Issue test supplier') returning id", code());
        var purchase = call(post("/api/v1/purchase-orders"), admin,
                Map.of("warehouseId", warehouse, "supplierId", supplier, "lines", lines),
                201);
        long order = purchase.path("order").path("id").asLong();
        call(post("/api/v1/purchase-orders/{id}/submit", order), admin, Map.of("version", 0), 200);
        call(post("/api/v1/purchase-orders/{id}/approve", order), admin, Map.of("version", 1), 200);
        var receiptLines = new ArrayList<Map<String, Object>>();
        for (int index = 0; index < lines.size(); index++) {
            receiptLines.add(Map.of("purchaseOrderLineId", purchase.path("lines").get(index).path("id").asLong(),
                    "locationId", locations.get(index), "enteredUnitId", unit, "enteredQuantity", quantities.get(index)));
        }
        var draft = call(post("/api/v1/goods-receipts"), admin,
                Map.of("purchaseOrderId", order, "lines", receiptLines), 201);
        long receipt = draft.path("receipt").path("id").asLong();
        call(post("/api/v1/goods-receipts/{id}/submit", receipt), admin,
                Map.of("version", 0, "reviewedPackagingLineIds", List.of()), 200);
        call(post("/api/v1/goods-receipts/{id}/approve", receipt), admin, Map.of("version", 1), 200);
        return receipt;
    }

    private JsonNode postReceipt(long receipt, UUID key) throws Exception {
        return call(post("/api/v1/goods-receipts/{id}/post", receipt).header("Idempotency-Key", key.toString()),
                admin, Map.of("version", 2), 200);
    }

    @Test
    void v35RejectsUnbackedCompletionAndClearedClaimAtCommit() throws Exception {
        long order = confirmedOrder(20);
        long reservation = allocate(order, firstLine(order), valuedBalance(), 20, UUID.randomUUID(), 200)
                .path("reservation").path("id").asLong();
        long preparer = account("ADMIN");
        long issue = approvedIssue(order, preparer, login(preparer), List.of(reservation), List.of(20));
        assertThatThrownBy(() -> jdbc.update("update goods_issues set status='COMPLETED', version=3 where id=?", issue))
                .hasStackTraceContaining("Incomplete trusted goods issue posting");
        assertThatThrownBy(() -> jdbc.update("update goods_issue_items set live_claim=false where goods_issue_id=?", issue))
                .hasStackTraceContaining("Incomplete trusted goods issue posting");
        assertThat(jdbc.queryForObject("select status from goods_issues where id=?", String.class, issue))
                .isEqualTo("CONFIRMED");
        assertThat(jdbc.queryForObject("select live_claim from goods_issue_items where goods_issue_id=?", Boolean.class, issue))
                .isTrue();
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"issue cancellation", "order cancellation", "release"})
    void competingChangesWaitForPostingAndCannotInvalidateIt(String contender) throws Exception {
        long order = confirmedOrder(20);
        long reservation = allocate(order, firstLine(order), valuedBalance(), 20, UUID.randomUUID(), 200)
                .path("reservation").path("id").asLong();
        long preparer = account("ADMIN");
        String token = login(preparer);
        long issue = approvedIssue(order, preparer, token, List.of(reservation), List.of(20));
        whileProductWaits(() -> issuePost(issue, UUID.randomUUID(), token, 2, 200),
                () -> switch (contender) {
                    case "issue cancellation" -> call(post("/api/v1/goods-issues/{id}/cancel", issue), admin,
                            Map.of("version", 2, "reason", "concurrent request"), 409);
                    case "order cancellation" -> call(post(PATH + "/{id}/cancel", order), admin,
                            Map.of("version", 2, "reason", "concurrent request"), 409);
                    case "release" -> releaseAllocation(order, reservation, UUID.randomUUID(), admin, 409);
                    default -> throw new IllegalArgumentException("Unexpected test case");
                });
    }

    @Test
    void waitingPostingReusesSameUuidAfterFirstTransactionRollsBack() throws Exception {
        long order = confirmedOrder(20);
        long balance = valuedBalance();
        long reservation = allocate(order, firstLine(order), balance, 20, UUID.randomUUID(), 200)
                .path("reservation").path("id").asLong();
        long preparer = account("ADMIN");
        String token = login(preparer);
        long issue = approvedIssue(order, preparer, token, List.of(reservation), List.of(20));
        UUID key = UUID.randomUUID();
        whileLockWaits(() -> issuePost(issue, key, token, 2, 200),
                () -> issuePost(issue, key, token, 2, 200), "%from products%for update%", true);
        assertIssueValue(balance, "80", "0", "4000000");
        assertThat(jdbc.queryForObject("select count(*) from goods_issue_posting_operations where issue_id=?",
                Long.class, issue)).isEqualTo(1);
    }

    @Test
    void oppositeLineOrdersSerializeAcrossProductsAndFulfillEachSourceLineIndependently() throws Exception {
        long firstProduct = product;
        long firstBalance = valuedBalance();
        product = id("insert into products(sku,name,base_unit_id) values (?, 'Second product', ?) returning id", code(), unit);
        long secondBalance = valuedBalance();
        var draft = call(post(PATH), admin, Map.of("warehouseId", warehouse, "customerId", customer, "lines",
                List.of(Map.of("productId", firstProduct, "orderUnitId", unit, "quantity", 20, "unitPrice", 120),
                        line(unit, 20, 150))), 201);
        long order = draft.path("order").path("id").asLong();
        step(order, "submit", 0, 200);
        step(order, "approve", 1, 200);
        long first = draft.path("lines").get(0).path("id").asLong();
        long second = draft.path("lines").get(1).path("id").asLong();
        long firstA = allocate(order, first, firstBalance, 10, UUID.randomUUID(), 200).path("reservation").path("id").asLong();
        long firstB = allocate(order, first, firstBalance, 10, UUID.randomUUID(), 200).path("reservation").path("id").asLong();
        long secondA = allocate(order, second, secondBalance, 10, UUID.randomUUID(), 200).path("reservation").path("id").asLong();
        long secondB = allocate(order, second, secondBalance, 10, UUID.randomUUID(), 200).path("reservation").path("id").asLong();
        long preparer = account("ADMIN");
        String token = login(preparer);
        long issueA = approvedIssue(order, preparer, token, List.of(firstA, secondA), List.of(10, 10));
        long issueB = approvedIssue(order, preparer, token, List.of(secondB, firstB), List.of(10, 10));
        whileProductWaits(() -> {
            var partial = issuePost(issueA, UUID.randomUUID(), token, 2, 200);
            assertThat(partial.path("salesOrderStatus").asText()).isEqualTo("CONFIRMED");
            return partial;
        }, () -> {
            var exact = issuePost(issueB, UUID.randomUUID(), token, 2, 200);
            assertThat(exact.path("salesOrderStatus").asText()).isEqualTo("COMPLETED");
            assertThat(exact.path("fulfillment").size()).isEqualTo(2);
            for (var line : exact.path("fulfillment")) {
                assertThat(line.path("issuedBaseQuantity").asInt()).isEqualTo(20);
                assertThat(line.path("outstandingBaseQuantity").asInt()).isZero();
            }
            return exact;
        });
    }

    @Test
    void replayChecksCoreGrantsAndCurrentScopeWithoutResolvingConversion() throws Exception {
        long order = confirmedOrder(20);
        long reservation = allocate(order, firstLine(order), valuedBalance(), 20, UUID.randomUUID(), 200)
                .path("reservation").path("id").asLong();
        long preparer = account("ADMIN");
        String token = login(preparer);
        long issue = approvedIssue(order, preparer, token, List.of(reservation), List.of(20));
        UUID key = UUID.randomUUID();
        var original = issuePost(issue, key, token, 2, 200);
        long operator = account("VIEWER");
        grant(operator, "GOODS_ISSUE_COMPLETE", "SALES_ORDER_READ", "INVENTORY_RESERVE");
        jdbc.update("delete from user_roles where user_id=? and role_id=(select id from roles where code='VIEWER')",
                operator);
        jdbc.update("insert into user_warehouse_access(user_id,warehouse_id,assigned_by) values (?,?,?)",
                operator, warehouse, operator);
        String bearer = login(operator);
        assertThat(issuePost(issue, key, bearer, 2, 200)).isEqualTo(original);
        jdbc.update("delete from user_warehouse_access where user_id=? and warehouse_id=?", operator, warehouse);
        issuePost(issue, key, bearer, 2, 404);
        jdbc.update("delete from user_roles where user_id=?", operator);
        issuePost(issue, key, bearer, 2, 403);
    }

    @Test
    void crossWarehousePostingUuidWaitRollsBackTheLosingIssue() throws Exception {
        long preparer = account("ADMIN");
        String token = login(preparer);
        long first = confirmedOrder(20);
        long firstReservation = allocate(first, firstLine(first), valuedBalance(), 20, UUID.randomUUID(), 200)
                .path("reservation").path("id").asLong();
        long firstIssue = approvedIssue(first, preparer, token, List.of(firstReservation), List.of(20));
        warehouse = id("insert into warehouses(code,name) values (?, 'Other Warehouse') returning id", code());
        product = id("insert into products(sku,name,base_unit_id) values (?, 'Other product', ?) returning id", code(), unit);
        long secondBalance = valuedBalance();
        long second = confirmedOrder(20);
        long secondReservation = allocate(second, firstLine(second), secondBalance, 20, UUID.randomUUID(), 200)
                .path("reservation").path("id").asLong();
        long secondIssue = approvedIssue(second, preparer, token, List.of(secondReservation), List.of(20));
        UUID key = UUID.randomUUID();
        whileLockWaits(() -> issuePost(firstIssue, key, token, 2, 200),
                () -> issuePost(secondIssue, key, token, 2, 409), "%insert into goods_issue_posting_operations%");
        assertIssueValue(secondBalance, "100", "20", "5000000");
        assertThat(jdbc.queryForObject("select count(*) from goods_issue_items where goods_issue_id=? and live_claim",
                Long.class, secondIssue)).isEqualTo(1);
    }

    @Test
    void goodsIssuePostingHonorsSurroundingTransactionRollback() throws Exception {
        long order = confirmedOrder(20);
        long reservation = allocate(order, firstLine(order), valuedBalance(), 20, UUID.randomUUID(), 200)
                .path("reservation").path("id").asLong();
        long preparer = account("ADMIN");
        String token = login(preparer);
        long issue = approvedIssue(order, preparer, token, List.of(reservation), List.of(20));
        var before = inventory();
        UUID key = UUID.randomUUID();
        transactions.executeWithoutResult(tx -> {
            try {
                issuePost(issue, key, token, 2, 200);
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
            tx.setRollbackOnly();
        });
        assertThat(inventory()).isEqualTo(before);
        assertThat(jdbc.queryForObject("select count(*) from goods_issue_posting_operations where issue_id=?",
                Long.class, issue)).isZero();
        issuePost(issue, key, token, 2, 200);
    }

    private long approvedIssue(long order, long preparer, String token, List<Long> reservations,
                               List<Integer> quantities) throws Exception {
        var lines = new java.util.ArrayList<Map<String, Object>>();
        for (int i=0; i<reservations.size(); i++) {
            lines.add(Map.of("credential", selectIssue(order, reservations.get(i), preparer, 200),
                    "enteredUnitId", unit, "enteredQuantity", quantities.get(i)));
        }
        long issue = call(post("/api/v1/goods-issues"), token, Map.of("salesOrderId", order, "lines", lines), 201)
                .path("issue").path("id").asLong();
        call(post("/api/v1/goods-issues/{id}/submit", issue), token, Map.of("version", 0), 200);
        call(post("/api/v1/goods-issues/{id}/approve", issue), token, Map.of("version", 1), 200);
        return issue;
    }

    private JsonNode issuePost(long issue, UUID key, String token, long version, int status) throws Exception {
        return call(post("/api/v1/goods-issues/{id}/post", issue).header("Idempotency-Key", key.toString()),
                token, Map.of("version", version), status);
    }

    private void assertIssueValue(long balance, String physical, String reserved, String value) {
        assertThat(jdbc.queryForObject("select quantity_on_hand from stock_balances where id=?", BigDecimal.class, balance))
                .isEqualByComparingTo(physical);
        assertThat(jdbc.queryForObject("select quantity_reserved from stock_balances where id=?", BigDecimal.class, balance))
                .isEqualByComparingTo(reserved);
        assertThat(jdbc.queryForObject("select inventory_value from inventory_valuations where warehouse_id=? and product_id=?",
                BigDecimal.class, warehouse, product)).isEqualByComparingTo(value);
    }

    private String selectIssue(long order, long reservation, long recipient, int status) throws Exception {
        return call(post(PATH + "/{id}/reservations/{reservationId}/preselection", order, reservation),
                admin, Map.of("recipientUserId", recipient), status).path("credential").asText();
    }

    private Map<String, Object> issueInput(long order, String credential, long quantity) {
        return Map.of("salesOrderId", order, "lines",
                List.of(Map.of("credential", credential, "enteredUnitId", unit, "enteredQuantity", quantity)));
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
        return call(post("/api/v1/auth/login").with(request -> {
            request.setRemoteAddr(loginAddress);
            return request;
        }), null, Map.of("username", name, "password", FIXTURE_PASSWORD), 200)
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
        return fingerprints(List.of("stock_balances", "stock_movements", "stock_reservations",
                "inventory_valuations", "stock_posting_evidence", "inventory_valuation_currency",
                "stock_reservation_operations", "batches"));
    }

    private List<String> fingerprints(List<String> tables) {
        return tables.stream()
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
