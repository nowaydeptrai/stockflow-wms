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
