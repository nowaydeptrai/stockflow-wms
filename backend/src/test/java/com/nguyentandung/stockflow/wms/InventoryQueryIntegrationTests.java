package com.nguyentandung.stockflow.wms;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

import com.nguyentandung.stockflow.wms.auth.application.AuthorizationGrants;
import com.nguyentandung.stockflow.wms.auth.application.SessionPrincipal;
import com.nguyentandung.stockflow.wms.inventory.application.BatchRegistrationService;
import com.nguyentandung.stockflow.wms.inventory.application.InventoryValuationQueryService;
import com.nguyentandung.stockflow.wms.inventory.application.StockPostingService;
import com.nguyentandung.stockflow.wms.inventory.application.ReservationService;
import com.nguyentandung.stockflow.wms.inventory.application.StockMovementQueryService;
import com.nguyentandung.stockflow.wms.inventory.application.StockMovementQueryModels.ReconciliationStatus;
import com.nguyentandung.stockflow.wms.inventory.application.StockPostingService.Command;
import com.nguyentandung.stockflow.wms.inventory.domain.BatchRules;
import com.nguyentandung.stockflow.wms.inventory.infrastructure.StockPostingRepository;
import com.nguyentandung.stockflow.wms.shared.exception.BusinessException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest(properties = "spring.application.name=stockflow-inventory-query-tests")
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class InventoryQueryIntegrationTests {
    private static final String API = "/api/v1";
    private static final String BALANCES = API + "/inventory/balances";
    private static final String DETAIL = BALANCES + "/{id}";
    private static final String AVAILABILITY = API + "/inventory/availability";
    private static final String BATCHES = API + "/inventory/batches";
    private static final String PASSWORD = "inventory-query-test-fixture";

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired JsonMapper json;
    @Autowired PasswordEncoder passwords;
    @Autowired BatchRegistrationService registration;
    @Autowired StockPostingService stockPosting;
    @Autowired ReservationService reservations;
    @Autowired StockMovementQueryService movementQuery;
    @Autowired InventoryValuationQueryService valuationQuery;
    @Autowired StockPostingRepository postingRepository;
    @Autowired TransactionTemplate transactions;

    private String code;
    private long unit, product, untracked, emptyProduct, batch, secondBatch;
    private long firstWarehouse, secondWarehouse, inactiveWarehouse, firstLocation, zeroLocation, secondLocation;
    private long firstBalance, secondBalance, zeroBalance, hiddenBalance, inactiveBalance, untrackedBalance, salesItem;

    @BeforeEach
    void seed() {
        // Direct PostgreSQL read-model fixtures. They do not run a posting workflow.
        code = "IQ-" + UUID.randomUUID().toString().toUpperCase(Locale.ROOT);
        unit = insert("insert into units(code,name) values (?,?) returning id", code, code);
        product = product("-TRACKED", true, "INACTIVE");
        untracked = product("-PLAIN", false, "ACTIVE");
        emptyProduct = product("-EMPTY", false, "ACTIVE");
        batch = insert("""
                insert into batches(product_id,batch_number,manufactured_on,expires_on)
                values (?, 'OLD', date '2020-01-01', date '2020-02-01') returning id
                """, product);
        secondBatch = insert("insert into batches(product_id,batch_number,expires_on) values (?, 'NEW', date '2099-01-01') returning id", product);
        firstWarehouse = warehouse("-A", "ACTIVE");
        secondWarehouse = warehouse("-B", "ACTIVE");
        inactiveWarehouse = warehouse("-C", "INACTIVE");
        firstLocation = location(firstWarehouse, "FIRST", "ACTIVE");
        zeroLocation = location(firstWarehouse, "ZERO", "INACTIVE");
        secondLocation = location(secondWarehouse, "FIRST", "ACTIVE");
        long inactiveLocation = location(inactiveWarehouse, "FIRST", "ACTIVE");
        firstBalance = balance(firstWarehouse, firstLocation, product, batch, "5.123456", "1.123455");
        secondBalance = balance(firstWarehouse, firstLocation, product, secondBatch, "5.123456", "0");
        zeroBalance = balance(firstWarehouse, zeroLocation, product, batch, "0", "0");
        hiddenBalance = balance(secondWarehouse, secondLocation, product, secondBatch, "11", "0");
        inactiveBalance = balance(inactiveWarehouse, inactiveLocation, product, batch, "0", "0");
        untrackedBalance = balance(firstWarehouse, firstLocation, untracked, null, "8", "0");
        long customer = insert("insert into customers(code,name) values (?,?) returning id", code, code);
        long sales = insert("insert into sales_orders(code,customer_id) values (?,?) returning id", code, customer);
        salesItem = insert("""
                insert into sales_order_items(sales_order_id, product_id,quantity,unit_price)
                values (?,?,2,0) returning id
                """, sales, product);
        jdbc.update("""
                insert into stock_reservations(stock_balance_id,sales_order_item_id,product_id,quantity)
                values (?,?,?,1.123455)
                """, firstBalance, salesItem, product);
    }

    @Test
    void readsExactQuantityAndRetainsZeroAndHistoricalCoordinates() throws Exception {
        String viewer = login(account("VIEWER", firstWarehouse));
        var data = expect(get(DETAIL, firstBalance), viewer, 200);
        assertThat(data.path("baseUnitId").asLong()).isEqualTo(unit);
        assertThat(data.path("batchId").asLong()).isEqualTo(batch);
        quantities(data, "5.123456", "1.123455", "4.000001");
        quantities(expect(get(DETAIL, zeroBalance), viewer, 200), "0", "0", "0");
        assertThat(expect(get(DETAIL, untrackedBalance), viewer, 200).path("batchId").isNull()).isTrue();
        expect(get(DETAIL, Long.MAX_VALUE), viewer, 404);
        expect(get(DETAIL, inactiveBalance), login(account("ADMIN")), 404);
        assertThatThrownBy(() -> balance(firstWarehouse, firstLocation, untracked, null, "1", "0"))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("uq_stock_balances_1");
    }

    @Test
    void filtersAndPaginatesScopedRowsWithStableTies() throws Exception {
        String viewer = login(account("VIEWER", firstWarehouse));
        var request = get(BALANCES).param("sku", (code + "-TRACKED").toLowerCase(Locale.ROOT))
                .param("warehouseId", Long.toString(firstWarehouse)).param("locationId", Long.toString(firstLocation))
                .param("minPhysicalQuantity", "5.123456").param("minAvailableQuantity", "4.000001")
                .param("size", "1").param("sort", "physicalQuantity,desc");
        var first = expect(request, viewer, 200);
        assertThat(first.path("totalElements").asLong()).isEqualTo(2);
        assertThat(first.path("totalPages").asLong()).isEqualTo(2);
        assertThat(first.path("content").get(0).path("id").asLong()).isEqualTo(firstBalance);
        var second = expect(request.param("page", "1"), viewer, 200);
        assertThat(second.path("content").get(0).path("id").asLong()).isEqualTo(secondBalance);
        var pastEnd = expect(withId(get(BALANCES), "productId", product).param("page", "99"), viewer, 200);
        assertThat(pastEnd.path("content").size()).isZero();
        assertThat(pastEnd.path("totalElements").asLong()).isEqualTo(3);
        var tracked = expect(withId(get(BALANCES), "batchId", batch), viewer, 200);
        assertThat(tracked.path("totalElements").asLong()).isEqualTo(2);
    }

    @Test
    void aggregatesGroupsAndFiltersBeforeSumsAndCounts() throws Exception {
        String admin = login(account("ADMIN"));
        String viewer = login(account("VIEWER", firstWarehouse));
        var global = expect(withId(get(AVAILABILITY), "productId", product), admin, 200);
        assertThat(global.path("totalElements").asLong()).isEqualTo(2);
        quantities(global.path("content").get(0), "10.246912", "1.123455", "9.123457");
        quantities(global.path("content").get(1), "11", "0", "11");
        var scope = expect(withId(get(AVAILABILITY), "productId", product), viewer, 200);
        assertThat(scope.path("totalElements").asLong()).isEqualTo(1);
        quantities(scope.path("content").get(0), "10.246912", "1.123455", "9.123457");
        var filtered = expect(withId(withId(withId(get(AVAILABILITY), "productId", product), "locationId", firstLocation),
                "batchId", batch), viewer, 200);
        quantities(filtered.path("content").get(0), "5.123456", "1.123455", "4.000001");
        var sorted = expect(withId(get(AVAILABILITY), "productId", product)
                .param("sort", "availableQuantity,desc").param("size", "1"), admin, 200);
        assertThat(sorted.path("content").get(0).path("warehouseId").asLong()).isEqualTo(secondWarehouse);
        var empty = expect(withId(get(AVAILABILITY), "productId", emptyProduct), viewer, 200);
        assertThat(empty.path("totalElements").asLong()).isZero();
        assertThat(empty.path("totalPages").asLong()).isZero();
        expect(withId(get(AVAILABILITY), "productId", Long.MAX_VALUE), viewer, 404);
    }

    @Test
    void rejectsHiddenScopeAndInvalidOrFinancialSelectors() throws Exception {
        String viewer = login(account("VIEWER", firstWarehouse));
        String admin = login(account("ADMIN"));
        for (var route : new MockHttpServletRequestBuilder[] {
                get(BALANCES), get(DETAIL, firstBalance), withId(get(AVAILABILITY), "productId", product) }) {
            expect(route, null, 401);
        }
        expect(get(DETAIL, hiddenBalance), viewer, 404);
        expect(withId(get(BALANCES), "warehouseId", secondWarehouse), viewer, 403);
        expect(withId(get(BALANCES), "warehouseId", inactiveWarehouse), admin, 403);
        expect(withId(get(BALANCES), "locationId", secondLocation), viewer, 404);
        expect(withId(withId(get(BALANCES), "locationId", secondLocation), "warehouseId", firstWarehouse), admin, 400);
        expect(withId(withId(get(AVAILABILITY), "productId", untracked), "batchId", batch), admin, 400);
        expect(get(AVAILABILITY), viewer, 400);
        expect(get(BALANCES).param("size", "101"), viewer, 400);
        expect(get(BALANCES).param("page", "-1"), viewer, 400);
        expect(get(DETAIL, 0), viewer, 400);
        expect(get(BALANCES).param("minAvailableQuantity", "0.0000001"), viewer, 400);
        expect(get(BALANCES).param("minPhysicalQuantity", "-1"), viewer, 400);
        expect(get(BALANCES).param("productId", "1", "2"), viewer, 400);
        expect(withId(get(BALANCES), "productId", product).param("sku", code + "-TRACKED"), viewer, 400);
        expect(get(BALANCES).param("unitCost", "0"), viewer, 400);
        expect(get(BALANCES).param("sort", "averageUnitCost,asc"), admin, 400);
        expect(withId(get(AVAILABILITY), "productId", product).param("sort", "inventoryValue,desc"), viewer, 400);
        expect(get(DETAIL, firstBalance).param("includeCost", "true"), admin, 400);
        for (String token : new String[] { viewer, admin }) {
            var data = expect(get(DETAIL, firstBalance), token, 200);
            assertThat(data.size()).isEqualTo(9);
            assertThat(data.toString()).doesNotContainIgnoringCase("cost").doesNotContainIgnoringCase("price");
            assertThat(expect(withId(get(AVAILABILITY), "productId", product), token, 200)
                    .path("content").get(0).size()).isEqualTo(6);
        }
    }

    @Test
    void sameBearerObservesAssignmentAndEffectiveRolePermissionChanges() throws Exception {
        long user = account(null);
        long role = insert("insert into roles(code,name) values (?,?) returning id", code, code);
        jdbc.update("insert into user_roles(user_id,role_id) values (?,?)", user, role);
        String token = login(user);
        expect(get(BALANCES), token, 403);
        jdbc.update("""
                insert into role_permissions(role_id,permission_id)
                select ?,id from permissions where code='INVENTORY_READ'
                """, role);
        assertThat(expect(get(BALANCES), token, 200).path("totalElements").asLong()).isZero();
        assign(user, firstWarehouse);
        expect(get(DETAIL, firstBalance), token, 200);
        assertThat(expect(withId(get(AVAILABILITY), "productId", product), token, 200)
                .path("totalElements").asLong()).isEqualTo(1);
        jdbc.update("delete from user_warehouse_access where user_id=? and warehouse_id=?", user, firstWarehouse);
        expect(get(DETAIL, firstBalance), token, 404);
        assertThat(expect(withId(get(AVAILABILITY), "productId", product), token, 200)
                .path("totalElements").asLong()).isZero();
        jdbc.update("delete from role_permissions where role_id=?", role);
        expect(get(BALANCES), token, 403);
    }

    @Test
    void readsLeaveInventoryReservationsAndLedgerIntact() throws Exception {
        String viewer = login(account("VIEWER", firstWarehouse));
        var before = inventoryState();
        expect(get(BALANCES), viewer, 200);
        expect(get(DETAIL, firstBalance), viewer, 200);
        expect(withId(get(AVAILABILITY), "productId", emptyProduct), viewer, 200);
        expect(withId(get(AVAILABILITY), "productId", product), viewer, 200);
        assertThat(inventoryState()).isEqualTo(before);
    }

    @Test
    void batchPagesDeduplicateScopedAssociationsAndKeepUnstockedBatchesHidden() throws Exception {
        long viewerId = account("VIEWER", firstWarehouse);
        String viewer = login(viewerId);
        String admin = login(account("ADMIN"));
        long unstocked = insert("insert into batches(product_id,batch_number,expires_on)"
                + " values (?, 'UNSTOCKED', date '2099-01-01') returning id", product);
        long other = insert("insert into batches(product_id,batch_number,expires_on)"
                + " values (?, 'HIDDEN', date '2099-01-01') returning id", product);
        balance(secondWarehouse, secondLocation, product, other, "2", "0");
        expect(get(BATCHES), null, 401);
        expect(get(BATCHES), login(account(null, firstWarehouse)), 403);
        expect(get(BATCHES + "/{id}", other), viewer, 404);
        expect(get(BATCHES + "/{id}", unstocked), admin, 404);
        expect(withId(get(BATCHES), "warehouseId", secondWarehouse), viewer, 403);
        var page = expect(get(BATCHES).param("sort", "expiresOn,asc").param("size", "1"), viewer, 200);
        assertThat(page.path("totalElements").asLong()).isEqualTo(2);
        var view = page.path("content").get(0);
        assertThat(view.path("id").asLong()).isEqualTo(batch);
        assertThat(view.path("expiresOn").asText()).isEqualTo("2020-02-01");
        assertThat(view.size()).isEqualTo(5);
        assertThat(expect(get(BATCHES).param("batchNumber", "old"), viewer, 200)
                .path("totalElements").asLong()).isZero();
        assertThat(expect(get(BATCHES).param("batchNumber", "OLD"), viewer, 200)
                .path("totalElements").asLong()).isEqualTo(1);
        expect(get(BATCHES).param("sort", "unitCost,desc"), admin, 400);
        expect(get(BATCHES).param("expiresFrom", "2020-01-01"), viewer, 400);
        expect(post(BATCHES), admin, 405);
        jdbc.update("delete from user_warehouse_access where user_id=?", viewerId);
        expect(get(BATCHES + "/{id}", batch), viewer, 404);
        assertThat(expect(get(BATCHES), viewer, 200).path("totalElements").asLong()).isZero();
        jdbc.update("delete from user_roles where user_id=?", viewerId);
        expect(get(BATCHES), viewer, 403);
    }

    @Test
    void internalRegistrationPreservesExactIdentityAndAuditsOnlyCreation() {
        long actor = account("WAREHOUSE_MANAGER", firstWarehouse);
        long tracked = product("-REG", true, "ACTIVE");
        long another = product("-OTHERREG", true, "ACTIVE");
        long optionalExpiry = insert("""
                insert into products(sku,name,base_unit_id,track_batch) values (?,?,?,true) returning id
                """, code + "-OPTIONAL", code, unit);
        LocalDate day = LocalDate.of(2030, 2, 1);
        String number = " 00-Ab/ç ";
        long id = register(actor, firstWarehouse, tracked, number, day, day);
        assertThat(register(actor, firstWarehouse, tracked, number, day, day)).isEqualTo(id);
        assertThat(register(actor, firstWarehouse, tracked, " 00-ab/ç ", day, day)).isNotEqualTo(id);
        assertThat(register(actor, firstWarehouse, another, number, null, day)).isNotEqualTo(id);
        assertThat(register(actor, firstWarehouse, optionalExpiry, "NO-DATE", null, null)).isPositive();
        assertThat(jdbc.queryForObject("select batch_number from batches where id=?", String.class, id)).isEqualTo(number);
        assertThatThrownBy(() -> register(actor, firstWarehouse, tracked, number, null, day))
                .isInstanceOf(ResponseStatusException.class).hasMessageContaining("409");
        assertThatThrownBy(() -> register(actor, firstWarehouse, tracked, "MISSING", day, null))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> register(actor, firstWarehouse, tracked, "REVERSED", day, day.minusDays(1)))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> register(actor, firstWarehouse, untracked, "UNTRACKED", null, day))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> register(actor, firstWarehouse, product, "INACTIVE", null, day))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> register(actor, secondWarehouse, tracked, "HIDDEN", null, day))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> register(actor, firstWarehouse, tracked, " ", null, day))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> register(actor, firstWarehouse, tracked, "A".repeat(101), null, day))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> register(actor, firstWarehouse, tracked, "bad\nnumber", null, day))
                .isInstanceOf(BusinessException.class);
        assertThat(jdbc.queryForObject("select count(*) from audit_logs where action='BATCH_REGISTERED' and entity_id=?",
                Long.class, Long.toString(id))).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from stock_balances where batch_id=?", Long.class, id)).isZero();
    }

    @Test
    void batchHistoryIsImmutableAndExpiryComparisonUsesExplicitDate() {
        var before = inventoryState();
        assertThatThrownBy(() -> jdbc.update("update batches set expires_on=date '2100-01-01' where id=?", batch))
                .hasMessageContaining("Batch identity and dates are immutable");
        assertThatThrownBy(() -> jdbc.update("update batches set product_id=? where id=?", untracked, batch))
                .hasMessageContaining("Batch identity and dates are immutable");
        assertThatThrownBy(() -> jdbc.update("delete from batches where id=?", batch))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThat(inventoryState()).isEqualTo(before);
        LocalDate expiry = LocalDate.of(2030, 1, 2);
        assertThat(BatchRules.expiryRelation(expiry, expiry.minusDays(1))).isEqualTo(BatchRules.ExpiryRelation.AFTER_DATE);
        assertThat(BatchRules.expiryRelation(expiry, expiry)).isEqualTo(BatchRules.ExpiryRelation.ON_DATE);
        assertThat(BatchRules.expiryRelation(expiry, expiry.plusDays(1))).isEqualTo(BatchRules.ExpiryRelation.BEFORE_DATE);
        assertThat(BatchRules.expiryRelation(null, expiry)).isEqualTo(BatchRules.ExpiryRelation.NO_DATE);
    }

    @Test
    void concurrentRegistrationAndRollbackKeepOneIdentityAndOneAudit() throws Exception {
        long actor = account("WAREHOUSE_MANAGER", firstWarehouse);
        long tracked = product("-RACE", true, "ACTIVE");
        LocalDate date = LocalDate.of(2030, 1, 1);
        var created = new CountDownLatch(1);
        var competing = new CompletableFuture<Integer>();
        try (var pool = Executors.newFixedThreadPool(2)) {
            var first = pool.submit(() -> withBatchActor(actor, () -> transactions.execute(status -> {
                long id = registration.resolveOrRegister(firstWarehouse, tracked, "RACE", null, date);
                created.countDown();
                awaitBlocked(competing);
                return id;
            })));
            var second = pool.submit(() -> {
                await(created);
                return withBatchActor(actor, () -> transactions.execute(status -> {
                    competing.complete(jdbc.queryForObject("select pg_backend_pid()", Integer.class));
                    return registration.resolveOrRegister(firstWarehouse, tracked, "RACE", null, date);
                }));
            });
            assertThat(second.get(10, TimeUnit.SECONDS)).isEqualTo(first.get(10, TimeUnit.SECONDS));
        }
        withBatchActor(actor, () -> transactions.execute(status -> {
            registration.resolveOrRegister(firstWarehouse, tracked, "ROLLBACK", null, date);
            status.setRollbackOnly();
            return null;
        }));
        assertThat(jdbc.queryForObject("select count(*) from batches where product_id=?", Long.class, tracked)).isEqualTo(1);
        assertThat(jdbc.queryForObject("""
                select count(*) from audit_logs
                where action='BATCH_REGISTERED' and after_values->>'productId'=?
                """, Long.class, Long.toString(tracked))).isEqualTo(1);
    }

    @Test
    void registrationRechecksProductLifecycleAfterWaiting() throws Exception {
        long actor = account("WAREHOUSE_MANAGER", firstWarehouse);
        long tracked = product("-LIFECYCLE", true, "ACTIVE");
        var updated = new CountDownLatch(1);
        var registering = new CompletableFuture<Integer>();
        try (var pool = Executors.newFixedThreadPool(2)) {
            var lifecycle = pool.submit(() -> transactions.executeWithoutResult(status -> {
                jdbc.update("update products set status='INACTIVE' where id=?", tracked);
                updated.countDown();
                awaitBlocked(registering);
            }));
            var result = pool.submit(() -> {
                await(updated);
                return withBatchActor(actor, () -> transactions.execute(status -> {
                    registering.complete(jdbc.queryForObject("select pg_backend_pid()", Integer.class));
                    return registration.resolveOrRegister(firstWarehouse, tracked, "CLOSED", null,
                            LocalDate.of(2030, 1, 1));
                }));
            });
            lifecycle.get(10, TimeUnit.SECONDS);
            assertThatThrownBy(() -> result.get(10, TimeUnit.SECONDS))
                    .hasCauseInstanceOf(BusinessException.class);
        }
        assertThat(jdbc.queryForObject("select count(*) from batches where product_id=?", Long.class, tracked)).isZero();
    }

    @Test
    void batchRegistrationCoordinatesWithUnitWriterBeforeLockingProduct() throws Exception {
        long actor = account("WAREHOUSE_MANAGER", firstWarehouse);
        long tracked = product("-UNIT-BATCH", true, "ACTIVE");
        var registrationResult = whilePostingWaits(actor, () -> {
            jdbc.queryForObject("select 1 from pg_advisory_xact_lock(941401,2)", Integer.class);
            return null;
        }, () -> registration.resolveOrRegister(firstWarehouse, tracked, "COORDINATED", null,
                LocalDate.of(2030, 1, 1)));
        assertThat(registrationResult.get(10, TimeUnit.SECONDS)).isPositive();
    }

    private void awaitBlocked(CompletableFuture<Integer> backend) {
        try {
            int pid = backend.get(5, TimeUnit.SECONDS);
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
            while (System.nanoTime() < deadline) {
                if (Boolean.TRUE.equals(jdbc.queryForObject(
                        "select pg_backend_pid() = any(pg_blocking_pids(?))", Boolean.class, pid))) {
                    return;
                }
                Thread.sleep(15);
            }
            throw new AssertionError("Expected PostgreSQL lock was not observed");
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new AssertionError(ex);
        } catch (java.util.concurrent.ExecutionException | java.util.concurrent.TimeoutException ex) {
            throw new AssertionError(ex);
        }
    }

    @Test
    void postsReceiptAndOrdinaryIssueWithAuthoritativeValueAndReplay() {
        long actor = account("WAREHOUSE_MANAGER", firstWarehouse);
        long sku = product("-POST", false, "ACTIVE");
        var first = document(true, firstLocation, sku, null, "3", "1");
        var next = document(true, firstLocation, sku, null, "2", "4");
        var issue = document(false, firstLocation, sku, null, "2", "0");
        assertThat(stockTransaction(actor, true, first).signedQuantity()).isEqualByComparingTo("3");
        stockTransaction(actor, true, next);
        assertPool(sku, "5", "11");
        var original = stockTransaction(actor, false, issue);
        assertThat(original.signedQuantity()).isEqualByComparingTo("-2");
        assertPool(sku, "3", "6.6");
        assertThat(jdbc.queryForObject("select unit_cost from stock_movements where id=?",
                BigDecimal.class, original.movementId())).isEqualByComparingTo("2.2");
        assertThat(jdbc.queryForObject("select value_delta from stock_posting_evidence where movement_id=?",
                BigDecimal.class, original.movementId())).isEqualByComparingTo("-4.4");
        assertThat(stockTransaction(actor, false, issue)).isEqualTo(original);
        assertThatThrownBy(() -> stockTransaction(actor, false, new Command(issue.warehouseId(), issue.documentId(),
                issue.lineId(), issue.enteredUnitId(), new BigDecimal("3"))))
                .isInstanceOf(ResponseStatusException.class).hasMessageContaining("409");
        assertThatThrownBy(() -> stockTransaction(actor, false, document(false, firstLocation, sku, null, "4", "0")))
                .isInstanceOf(BusinessException.class);
        assertPool(sku, "3", "6.6");
        stockTransaction(actor, false, document(false, firstLocation, sku, null, "3", "0"));
        assertPool(sku, "0", "0");
        stockTransaction(actor, true, document(true, firstLocation, sku, null, "1", "9"));
        assertPool(sku, "1", "9");
        assertThat(stockTransaction(actor, false, issue)).isEqualTo(original);
        assertThat(jdbc.queryForObject("select count(*) from stock_movements where product_id=?",
                Long.class, sku)).isEqualTo(5);
        assertThat(jdbc.queryForObject("""
                select count(*) from audit_logs where action='STOCK_POSTED' and after_values->>'productId'=?
                """, Long.class, Long.toString(sku))).isEqualTo(5);
    }

    @Test
    void postingUsesImmutableConversionAndRollsBackCallerChanges() {
        long actor = account("WAREHOUSE_MANAGER", firstWarehouse);
        long sku = product("-CONVERT", false, "ACTIVE");
        long pack = insert("insert into units(code,name) values (?,?) returning id", code + "P", "Package");
        long definition = insert("""
                insert into unit_conversions(product_id,from_unit_id,to_unit_id,factor) values (?,?,?,4) returning id
                """, sku, pack, unit);
        var source = document(true, firstLocation, sku, null, "8", "1.25");
        var converted = new Command(source.warehouseId(), source.documentId(), source.lineId(), pack, new BigDecimal("2"));
        withPostingActor(actor, () -> transactions.execute(status -> {
            stockPosting.receive(converted);
            status.setRollbackOnly();
            return null;
        }));
        assertThat(jdbc.queryForObject("select count(*) from inventory_valuations where product_id=?",
                Long.class, sku)).isZero();
        assertThat(jdbc.queryForObject("select count(*) from stock_balances where product_id=?", Long.class, sku)).isZero();
        assertThat(jdbc.queryForObject("select count(*) from stock_movements where product_id=?", Long.class, sku)).isZero();
        var first = stockTransaction(actor, true, converted);
        jdbc.update("update unit_conversions set factor=5,version=version+1 where id=?", definition);
        assertThat(stockTransaction(actor, true, converted)).isEqualTo(first);
        assertThat(jdbc.queryForObject("select factor from stock_posting_evidence where movement_id=?",
                BigDecimal.class, first.movementId())).isEqualByComparingTo("4");
        assertPool(sku, "8", "10");
        assertThatThrownBy(() -> jdbc.update("delete from stock_posting_evidence where movement_id=?", first.movementId()))
                .hasMessageContaining("stock_posting_evidence is append-only");
    }

    @Test
    void ordinaryIssueCannotConsumeReservedStockAndDatedBatchFailsClosed() {
        long actor = account("WAREHOUSE_MANAGER", firstWarehouse);
        long sku = product("-RESERVED", false, "ACTIVE");
        stockTransaction(actor, true, document(true, firstLocation, sku, null, "5", "2"));
        long balance = jdbc.queryForObject("select id from stock_balances where product_id=?", Long.class, sku);
        long sales = jdbc.queryForObject("select sales_order_id from sales_order_items where id=?", Long.class, salesItem);
        long line = insert("""
                insert into sales_order_items(sales_order_id,product_id,quantity,unit_price) values (?,?,4,0) returning id
                """, sales, sku);
        jdbc.update("update stock_balances set quantity_reserved=4 where id=?", balance);
        jdbc.update("insert into stock_reservations(stock_balance_id,product_id,sales_order_item_id,quantity) values (?,?,?,4)",
                balance, sku, line);
        assertThatThrownBy(() -> stockTransaction(actor, false, document(false, firstLocation, sku, null, "2", "0")))
                .isInstanceOf(BusinessException.class).hasMessageContaining("Insufficient available");
        stockTransaction(actor, false, document(false, firstLocation, sku, null, "1", "0"));
        assertPool(sku, "4", "8");
        assertThat(jdbc.queryForObject("select quantity_reserved from stock_balances where id=?",
                BigDecimal.class, balance)).isEqualByComparingTo("4");
        long dated = product("-DATEPOST", true, "ACTIVE");
        long lot = register(actor, firstWarehouse, dated, "DATED", null, LocalDate.of(2030, 1, 1));
        assertThatThrownBy(() -> stockTransaction(actor, true, document(true, firstLocation, dated, lot, "1", "2")))
                .isInstanceOf(BusinessException.class).hasMessageContaining("expiry");
        long tracked = insert("insert into products(sku,name,base_unit_id,track_batch) values (?,?,?,true) returning id",
                code + "-UNDATED", code, unit);
        long undated = register(actor, firstWarehouse, tracked, "UNDATED", null, null);
        stockTransaction(actor, true, document(true, firstLocation, tracked, undated, "1", "2"));
        assertPool(tracked, "1", "2");
    }

    @Test
    void competingReceiptsAndReplayShareOneBalanceAndPool() throws Exception {
        long actor = account("WAREHOUSE_MANAGER", firstWarehouse);
        long sku = product("-POSTRACE", false, "ACTIVE");
        var first = document(true, firstLocation, sku, null, "2", "2");
        var second = document(true, firstLocation, sku, null, "3", "4");
        var posted = new CountDownLatch(1);
        var competing = new CompletableFuture<Integer>();
        try (var executor = Executors.newFixedThreadPool(2)) {
            var a = executor.submit(() -> withPostingActor(actor, () -> transactions.execute(status -> {
                var out = stockPosting.receive(first);
                posted.countDown();
                awaitBlocked(competing);
                return out;
            })));
            var b = executor.submit(() -> {
                await(posted);
                return withPostingActor(actor, () -> transactions.execute(status -> {
                    competing.complete(jdbc.queryForObject("select pg_backend_pid()", Integer.class));
                    return stockPosting.receive(second);
                }));
            });
            assertThat(b.get(12, TimeUnit.SECONDS).movementId()).isNotEqualTo(a.get(12, TimeUnit.SECONDS).movementId());
            assertThat(stockTransaction(actor, true, first)).isEqualTo(a.get());
        }
        assertPool(sku, "5", "16");
        assertThat(jdbc.queryForObject("select count(*) from stock_balances where product_id=?",
                Long.class, sku)).isEqualTo(1);
    }

    @Test
    void warehousePoolSpansLocationsAndPostingRejectsUnvaluedOpeningStock() {
        long actor = account("WAREHOUSE_MANAGER", firstWarehouse);
        long sku = product("-MULTILOC", false, "ACTIVE");
        long other = location(firstWarehouse, "OTHER", "ACTIVE");
        stockTransaction(actor, true, document(true, firstLocation, sku, null, "3", "1"));
        stockTransaction(actor, true, document(true, other, sku, null, "1", "2"));
        var issue = stockTransaction(actor, false, document(false, other, sku, null, "1", "0"));
        assertPool(sku, "3", "3.75");
        assertThat(jdbc.queryForObject("select unit_cost from stock_movements where id=?",
                BigDecimal.class, issue.movementId())).isEqualByComparingTo("1.25");
        assertThatThrownBy(() -> stockTransaction(actor, true, document(true, firstLocation, untracked, null, "1", "1")))
                .isInstanceOf(ResponseStatusException.class).hasMessageContaining("Opening inventory");
    }

    @Test
    void concurrentIdenticalRequestReturnsOriginalAndCompetingIssuesCannotOversell() throws Exception {
        long actor = account("WAREHOUSE_MANAGER", firstWarehouse);
        long sku = product("-POSTDUP", false, "ACTIVE");
        var command = document(true, firstLocation, sku, null, "3", "2");
        var admitted = new CountDownLatch(1);
        var duplicate = new CompletableFuture<Integer>();
        try (var pool = Executors.newFixedThreadPool(2)) {
            var a = pool.submit(() -> withPostingActor(actor, () -> transactions.execute(status -> {
                var result = stockPosting.receive(command);
                admitted.countDown();
                awaitBlocked(duplicate);
                return result;
            })));
            var b = pool.submit(() -> {
                await(admitted);
                return withPostingActor(actor, () -> transactions.execute(status -> {
                    duplicate.complete(jdbc.queryForObject("select pg_backend_pid()", Integer.class));
                    return stockPosting.receive(command);
                }));
            });
            assertThat(b.get(12, TimeUnit.SECONDS)).isEqualTo(a.get(12, TimeUnit.SECONDS));
        }
        var firstIssue = document(false, firstLocation, sku, null, "2", "0");
        var secondIssue = document(false, firstLocation, sku, null, "2", "0");
        var issued = new CountDownLatch(1);
        var competing = new CompletableFuture<Integer>();
        try (var pool = Executors.newFixedThreadPool(2)) {
            var a = pool.submit(() -> withPostingActor(actor, () -> transactions.execute(status -> {
                var result = stockPosting.issue(firstIssue);
                issued.countDown();
                awaitBlocked(competing);
                return result;
            })));
            var b = pool.submit(() -> {
                await(issued);
                return withPostingActor(actor, () -> transactions.execute(status -> {
                    competing.complete(jdbc.queryForObject("select pg_backend_pid()", Integer.class));
                    return stockPosting.issue(secondIssue);
                }));
            });
            assertThat(a.get(12, TimeUnit.SECONDS).signedQuantity()).isEqualByComparingTo("-2");
            assertThatThrownBy(() -> b.get(12, TimeUnit.SECONDS)).hasCauseInstanceOf(BusinessException.class);
        }
        assertPool(sku, "1", "2");
        assertThat(jdbc.queryForObject("select count(*) from stock_movements where product_id=?",
                Long.class, sku)).isEqualTo(2);
    }

    @Test
    void postingRollsBackEachDatabaseBoundaryBeforeSuccessfulRetry() {
        long actor = account("WAREHOUSE_MANAGER", firstWarehouse);
        long sku = product("-FAILPOINT", false, "ACTIVE");
        var cmd = document(true, firstLocation, sku, null, "1", "2");
        var targets = List.of("stock_balances", "inventory_valuations", "stock_movements",
                "stock_posting_evidence", "audit_logs");
        jdbc.execute("""
                create function test_inventory_posting_failpoint() returns trigger language plpgsql as $$
                begin
                    if current_setting('stockflow.posting_failpoint', true) = TG_TABLE_NAME then
                        raise exception 'isolated posting failpoint %', TG_TABLE_NAME;
                    end if;
                    return new;
                end $$;
                """);
        try {
            for (String table : targets) {
                jdbc.execute("create trigger test_inventory_posting_failpoint before insert or update on "
                        + table + " for each row execute function test_inventory_posting_failpoint()");
            }
            for (String table : targets) {
                assertThatThrownBy(() -> withPostingActor(actor, () -> transactions.execute(status -> {
                    jdbc.queryForObject("select set_config('stockflow.posting_failpoint',?,true)", String.class, table);
                    return stockPosting.receive(cmd);
                }))).hasStackTraceContaining("isolated posting failpoint " + table);
                for (String productTable : List.of("stock_balances", "inventory_valuations", "stock_movements")) {
                    assertThat(jdbc.queryForObject("select count(*) from " + productTable + " where product_id=?",
                            Long.class, sku)).isZero();
                }
                assertThat(jdbc.queryForObject("""
                        select count(*) from audit_logs where action='STOCK_POSTED' and after_values->>'productId'=?
                        """, Long.class, Long.toString(sku))).isZero();
            }
        } finally {
            for (String table : targets) {
                jdbc.execute("drop trigger if exists test_inventory_posting_failpoint on " + table);
            }
            jdbc.execute("drop function test_inventory_posting_failpoint()");
        }
        stockTransaction(actor, true, cmd);
        assertPool(sku, "1", "2");
    }

    @Test
    void rejectsInactiveEndpointAndMeasuresIsolatedCommittedPostings() {
        long actor = account("WAREHOUSE_MANAGER", firstWarehouse);
        long sku = product("-POSTSAMPLE", false, "ACTIVE");
        assertThatThrownBy(() -> stockTransaction(actor, true, document(true, zeroLocation, sku, null, "1", "1")))
                .isInstanceOf(BusinessException.class).hasMessageContaining("active");
        assertThatThrownBy(() -> stockTransaction(actor, true, document(true, firstLocation, sku, null, "1", "0")))
                .isInstanceOf(BusinessException.class).hasMessageContaining("positive");
        var samples = new java.util.ArrayList<Long>();
        for (int i = 0; i < 20; i++) {
            boolean receipt = i < 12;
            var cmd = document(receipt, firstLocation, sku, null, "1", receipt ? "2" : "0");
            long start = System.nanoTime();
            stockTransaction(actor, receipt, cmd);
            samples.add(System.nanoTime() - start);
        }
        samples.sort(Long::compareTo);
        System.out.printf(Locale.ROOT,
                "Phase 6.3 sample: 20 commits, 2 expected business rejections, 0 unexpected; median %.3f ms, p95 %.3f ms%n",
                (samples.get(9) + samples.get(10)) / 2_000_000.0, samples.get(18) / 1_000_000.0);
        assertPool(sku, "4", "8");
    }

    @Test
    void postingWaitsForLifecycleLocksAndRechecksAdmission() throws Exception {
        for (String table : List.of("products", "warehouses", "locations")) {
            long warehouse = warehouse("-LOCK-" + table, "ACTIVE");
            long bin = location(warehouse, "BIN", "ACTIVE");
            long sku = product("-LOCK-" + table, false, "ACTIVE");
            long actor = account("WAREHOUSE_MANAGER", warehouse);
            var command = documentAt(warehouse, true, bin, sku, null, "1", "2");
            long target = switch (table) {
                case "products" -> sku;
                case "warehouses" -> warehouse;
                default -> bin;
            };
            var changed = new CountDownLatch(1);
            var waiting = new CompletableFuture<Integer>();
            try (var pool = Executors.newFixedThreadPool(2)) {
                var a = pool.submit(() -> transactions.executeWithoutResult(status -> {
                    jdbc.update("update " + table + " set status='INACTIVE' where id=?", target);
                    changed.countDown();
                    awaitBlocked(waiting);
                }));
                var b = pool.submit(() -> {
                    await(changed);
                    return withPostingActor(actor, () -> transactions.execute(status -> {
                        waiting.complete(jdbc.queryForObject("select pg_backend_pid()", Integer.class));
                        return stockPosting.receive(command);
                    }));
                });
                a.get(12, TimeUnit.SECONDS);
                assertThatThrownBy(() -> b.get(12, TimeUnit.SECONDS)).hasCauseInstanceOf(
                        table.equals("warehouses") ? AccessDeniedException.class : BusinessException.class);
            }
            assertThat(jdbc.queryForObject("select count(*) from stock_movements where product_id=?",
                    Long.class, sku)).isZero();
        }
    }

    @Test
    void coordinatedCallerCanRollBackBatchRegistrationWithPosting() {
        long actor = account("WAREHOUSE_MANAGER", firstWarehouse);
        long sku = insert("insert into products(sku,name,base_unit_id,track_batch) values (?,?,?,true) returning id",
                code + "-ROLLBACKBATCH", code, unit);
        withPostingActor(actor, () -> transactions.execute(status -> {
            postingRepository.lockActor(actor);
            postingRepository.lockUnits();
            long lot = registration.resolveOrRegister(firstWarehouse, sku, "ROLLBACK-BATCH", null, null);
            stockPosting.receive(document(true, firstLocation, sku, lot, "1", "2"));
            status.setRollbackOnly();
            return null;
        }));
        assertThat(jdbc.queryForObject("select count(*) from batches where product_id=?", Long.class, sku)).isZero();
        assertThat(jdbc.queryForObject("select count(*) from stock_balances where product_id=?", Long.class, sku)).isZero();
        assertThat(jdbc.queryForObject("select count(*) from stock_movements where product_id=?", Long.class, sku)).isZero();
        assertThat(jdbc.queryForObject("select count(*) from audit_logs where after_values->>'productId'=?",
                Long.class, Long.toString(sku))).isZero();
    }

    @Test
    void concurrentLocationsReceiptIssueAndConflictingRetryUseCommittedEvidence() throws Exception {
        long actor = account("WAREHOUSE_MANAGER", firstWarehouse, secondWarehouse);
        long sku = product("-POSTPEERS", false, "ACTIVE");
        long other = location(firstWarehouse, "PEER", "ACTIVE");
        var first = document(true, firstLocation, sku, null, "2", "3");
        var second = document(true, other, sku, null, "2", "5");
        assertThat(whilePostingWaits(actor, () -> stockPosting.receive(first), () -> stockPosting.receive(second))
                .get().signedQuantity()).isEqualByComparingTo("2");
        assertPool(sku, "4", "16");
        var addition = document(true, other, sku, null, "1", "9");
        var issue = document(false, other, sku, null, "3", "0");
        assertThat(whilePostingWaits(actor, () -> stockPosting.receive(addition), () -> stockPosting.issue(issue))
                .get().signedQuantity()).isEqualByComparingTo("-3");
        assertPool(sku, "2", "10");
        var once = document(true, firstLocation, sku, null, "1", "2");
        var conflict = new Command(once.warehouseId(), once.documentId(), once.lineId(), unit, new BigDecimal("3"));
        var rejected = whilePostingWaits(actor, () -> stockPosting.receive(once), () -> stockPosting.receive(conflict));
        assertThatThrownBy(rejected::get).hasCauseInstanceOf(ResponseStatusException.class);
        assertPool(sku, "3", "12");
        assertThatThrownBy(() -> stockTransaction(account("WAREHOUSE_MANAGER", secondWarehouse), true, once))
                .isInstanceOf(AccessDeniedException.class);
        stockTransaction(actor, true, documentAt(secondWarehouse, true, secondLocation, sku, null, "1", "90"));
        assertThat(jdbc.queryForObject("""
                select inventory_value from inventory_valuations where product_id=? and warehouse_id=?
                """, BigDecimal.class, sku, firstWarehouse)).isEqualByComparingTo("12");
        assertThat(jdbc.queryForObject("""
                select inventory_value from inventory_valuations where product_id=? and warehouse_id=?
                """, BigDecimal.class, sku, secondWarehouse)).isEqualByComparingTo("90");
        assertThatThrownBy(() -> jdbc.update("update inventory_valuation_currency set currency='USD'"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void postingWaitsForConversionAndBatchChanges() throws Exception {
        long actor = account("WAREHOUSE_MANAGER", firstWarehouse);
        long sku = product("-CONVERSIONLOCK", false, "ACTIVE");
        long pack = insert("insert into units(code,name) values (?,?) returning id", code + "C", "Conversion unit");
        long definition = insert("""
                insert into unit_conversions(product_id,from_unit_id,to_unit_id,factor) values (?,?,?,4) returning id
                """, sku, pack, unit);
        var line = document(true, firstLocation, sku, null, "8", "1");
        var entered = new Command(line.warehouseId(), line.documentId(), line.lineId(), pack, new BigDecimal("2"));
        var rejected = whilePostingWaits(actor, () -> {
            jdbc.queryForObject("select 1 from pg_advisory_xact_lock(941401,2)", Integer.class);
            jdbc.update("update unit_conversions set status='INACTIVE',version=version+1 where id=?", definition);
            return null;
        }, () -> stockPosting.receive(entered));
        assertThatThrownBy(rejected::get).hasCauseInstanceOf(BusinessException.class);
        long tracked = insert("insert into products(sku,name,base_unit_id,track_batch) values (?,?,?,true) returning id",
                code + "-BATCHLOCK", code, unit);
        long existing = register(actor, firstWarehouse, tracked, "EXISTING", null, null);
        var trackedSource = document(true, firstLocation, tracked, existing, "1", "2");
        assertThat(whilePostingWaits(actor,
                () -> registration.resolveOrRegister(firstWarehouse, tracked, "PEER-BATCH", null, null),
                () -> stockPosting.receive(trackedSource)).get().signedQuantity()).isEqualByComparingTo("1");
        assertPool(tracked, "1", "2");
    }

    private <T> java.util.concurrent.Future<T> whilePostingWaits(long actor, Supplier<?> first,
            Supplier<T> second) throws Exception {
        var locked = new CountDownLatch(1);
        var waiting = new CompletableFuture<Integer>();
        try (var pool = Executors.newFixedThreadPool(2)) {
            var holding = pool.submit(() -> withPostingActor(actor, () -> transactions.execute(status -> {
                Object result = first.get();
                locked.countDown();
                awaitBlocked(waiting);
                return result;
            })));
            var competing = pool.submit(() -> {
                await(locked);
                return withPostingActor(actor, () -> transactions.execute(status -> {
                    waiting.complete(jdbc.queryForObject("select pg_backend_pid()", Integer.class));
                    return second.get();
                }));
            });
            holding.get(12, TimeUnit.SECONDS);
            return competing;
        }
    }

    private Command document(boolean receipt, long location, long sku, Long lot, String amount, String cost) {
        return documentAt(firstWarehouse, receipt, location, sku, lot, amount, cost);
    }

    private Command documentAt(long warehouse, boolean receipt, long location, long sku, Long lot, String amount,
                               String cost) {
        String stem = receipt ? "goods_receipt" : "goods_issue";
        String docCode = UUID.randomUUID().toString();
        long doc;
        if (receipt) {
            long supplier = insert("insert into suppliers(code,name) values (?,?) returning id", docCode, docCode);
            doc = insert("insert into goods_receipts(code,warehouse_id,supplier_id) values (?,?,?) returning id",
                    docCode, warehouse, supplier);
        } else {
            doc = insert("insert into goods_issues(code,warehouse_id) values (?,?) returning id", docCode, warehouse);
        }
        long item = insert("insert into " + stem + "_items(" + stem + "_id,warehouse_id,location_id,product_id,batch_id,"
                + "quantity,unit_cost) values (?,?,?,?,?,?,?) returning id", doc, warehouse, location, sku, lot,
                new BigDecimal(amount), new BigDecimal(cost));
        jdbc.update("update " + stem + "s set status='PENDING_APPROVAL' where id=?", doc);
        jdbc.update("update " + stem + "s set status='CONFIRMED' where id=?", doc);
        return new Command(warehouse, doc, item, unit, new BigDecimal(amount));
    }

    private StockPostingService.Outcome stockTransaction(long actor, boolean receipt, Command command) {
        return withPostingActor(actor, () -> transactions.execute(
                status -> receipt ? stockPosting.receive(command) : stockPosting.issue(command)));
    }

    private static <T> T withPostingActor(long actor, Supplier<T> action) {
        var permissions = List.of("GOODS_RECEIPT_COMPLETE", "GOODS_ISSUE_COMPLETE", "UNIT_READ", "PRODUCT_READ",
                "BATCH_MANAGE", "INVENTORY_RESERVE", "INVENTORY_READ", "SALES_ORDER_READ");
        return withGrants(actor, permissions, action);
    }

    private static <T> T withGrants(long actor, List<String> permissions, Supplier<T> action) {
        var principal = new SessionPrincipal(actor, UUID.randomUUID(), 0,
                new AuthorizationGrants(List.of("WAREHOUSE_MANAGER"), permissions));
        SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                principal, null, permissions.stream().map(SimpleGrantedAuthority::new).toList()));
        try {
            return action.get();
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    private void assertPool(long sku, String quantity, String value) {
        assertThat(jdbc.queryForObject("select physical_quantity from inventory_valuations where product_id=?",
                BigDecimal.class, sku)).isEqualByComparingTo(quantity);
        assertThat(jdbc.queryForObject("select inventory_value from inventory_valuations where product_id=?",
                BigDecimal.class, sku)).isEqualByComparingTo(value);
        assertThat(jdbc.queryForObject("select sum(quantity_on_hand) from stock_balances where product_id=?",
                BigDecimal.class, sku)).isEqualByComparingTo(quantity);
        assertThat(jdbc.queryForObject("select sum(quantity) from stock_movements where product_id=?",
                BigDecimal.class, sku)).isEqualByComparingTo(quantity);
    }

    @Test
    void reservationReleaseAndConsumptionPreserveValuationAndReplay() {
        long actor = account("WAREHOUSE_MANAGER", firstWarehouse);
        long sku = product("-RESERVATION", false, "ACTIVE");
        var owner = reserveFixture(actor, sku);
        var create = new ReservationService.Create(UUID.randomUUID(), owner, new BigDecimal("40"));
        var created = asReservationActor(actor, () -> reservations.create(create));
        assertThat(asReservationActor(actor, () -> reservations.create(create))).isEqualTo(created);
        assertPool(sku, "100", "5000000");
        assertReserved(actor, owner, "40");
        assertThatThrownBy(() -> stockTransaction(actor, false, document(false, firstLocation, sku, null, "61", "0")))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> asReservationActor(actor, () -> reservations.create(
                new ReservationService.Create(UUID.randomUUID(), owner, new BigDecimal("61")))))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> asReservationActor(actor, () -> reservations.release(new ReservationService.Transition(
                UUID.randomUUID(), owner, created.reservationId(), BigDecimal.ONE))))
                .isInstanceOf(BusinessException.class);
        var release = transition(owner, created, "40");
        var released = asReservationActor(actor, () -> reservations.release(release));
        assertThat(asReservationActor(actor, () -> reservations.release(release))).isEqualTo(released);
        assertThat(released.status()).isEqualTo("RELEASED");
        assertReserved(actor, owner, "0");
        assertPool(sku, "100", "5000000");
        assertThat(asReservationActor(actor, () -> reservations.create(create))).isEqualTo(created);
        var next = asReservationActor(actor, () -> reservations.create(
                new ReservationService.Create(UUID.randomUUID(), owner, new BigDecimal("30"))));
        var consume = transition(owner, next, "30");
        var issue = linkedIssue(owner, sku, "30");
        var outcome = asReservationActor(actor, () -> stockPosting.issueReserved(issue, consume));
        assertThat(asReservationActor(actor, () -> stockPosting.issueReserved(issue, consume))).isEqualTo(outcome);
        assertThat(outcome.signedQuantity()).isEqualByComparingTo("-30");
        assertThatThrownBy(() -> stockTransaction(actor, false, issue)).isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(() -> asReservationActor(actor, () -> stockPosting.issueReserved(issue,
                transition(owner, next, "30")))).isInstanceOf(ResponseStatusException.class);
        assertPool(sku, "70", "3500000");
        assertReserved(actor, owner, "0");
        assertThat(jdbc.queryForObject("select status from stock_reservations where id=?", String.class,
                next.reservationId())).isEqualTo("FULFILLED");
        assertThat(jdbc.queryForObject("select movement_id from stock_reservation_operations where operation_id=?",
                Long.class, consume.operationId())).isEqualTo(outcome.movementId());
        assertThat(jdbc.queryForObject("""
                select count(*) from audit_logs where entity_type='STOCK_RESERVATION' and after_values->>'productId'=?
                """, Long.class, Long.toString(sku))).isEqualTo(4);
    }

    @Test
    void competingReservationsAndReleaseConsumeRaceHaveOneTerminalEffect() throws Exception {
        long actor = account("WAREHOUSE_MANAGER", firstWarehouse);
        long sku = product("-RESRACE", false, "ACTIVE");
        var owner = reserveFixture(actor, sku);
        var a = new ReservationService.Create(UUID.randomUUID(), owner, new BigDecimal("70"));
        var b = new ReservationService.Create(UUID.randomUUID(), owner, new BigDecimal("40"));
        var rejected = whilePostingWaits(actor, () -> reservations.create(a), () -> reservations.create(b));
        assertThatThrownBy(rejected::get).hasCauseInstanceOf(BusinessException.class);
        var created = asReservationActor(actor, () -> reservations.create(a));
        assertReserved(actor, owner, "70");
        var release = transition(owner, created, "70");
        var consume = transition(owner, created, "70");
        var issue = linkedIssue(owner, sku, "70");
        var missed = whilePostingWaits(actor, () -> reservations.release(release),
                () -> stockPosting.issueReserved(issue, consume));
        assertThatThrownBy(missed::get).hasCauseInstanceOf(ResponseStatusException.class);
        assertReserved(actor, owner, "0");
        assertPool(sku, "100", "5000000");
        assertThat(jdbc.queryForObject("select count(*) from stock_movements where product_id=?", Long.class, sku))
                .isEqualTo(1);
    }

    @Test
    void reservationOwnershipAndCallerRollbackProtectCommittedStock() {
        long actor = account("WAREHOUSE_MANAGER", firstWarehouse);
        long sku = product("-RESROLLBACK", false, "ACTIVE");
        var owner = reserveFixture(actor, sku);
        var create = new ReservationService.Create(UUID.randomUUID(), owner, new BigDecimal("20"));
        withPostingActor(actor, () -> transactions.execute(status -> {
            reservations.create(create);
            status.setRollbackOnly();
            return null;
        }));
        assertReserved(actor, owner, "0");
        var created = asReservationActor(actor, () -> reservations.create(create));
        var wrongSource = new ReservationService.Owner(firstWarehouse, owner.balanceId(), owner.salesOrderId(), salesItem);
        assertThatThrownBy(() -> asReservationActor(actor,
                () -> reservations.release(transition(wrongSource, created, "20"))))
                .isInstanceOf(com.nguyentandung.stockflow.wms.shared.exception.ResourceNotFoundException.class);
        long outsider = account("WAREHOUSE_MANAGER", secondWarehouse);
        assertThatThrownBy(() -> asReservationActor(outsider, () -> reservations.create(create)))
                .isInstanceOf(AccessDeniedException.class);
        var consume = transition(owner, created, "20");
        var issue = linkedIssue(owner, sku, "20");
        withPostingActor(actor, () -> transactions.execute(status -> {
            stockPosting.issueReserved(issue, consume);
            status.setRollbackOnly();
            return null;
        }));
        assertPool(sku, "100", "5000000");
        assertReserved(actor, owner, "20");
        assertThat(jdbc.queryForObject("select status from stock_reservations where id=?", String.class,
                created.reservationId())).isEqualTo("ACTIVE");
        assertThat(jdbc.queryForObject("select count(*) from stock_reservation_operations where operation_id=?",
                Long.class, consume.operationId())).isZero();
        asReservationActor(actor, () -> stockPosting.issueReserved(issue, consume));
        assertPool(sku, "80", "4000000");
    }

    @Test
    void duplicateReservationCommandsRaceWithoutRepeatingBusinessEffects() throws Exception {
        long actor = account("WAREHOUSE_MANAGER", firstWarehouse);
        long sku = product("-RESDUP", false, "ACTIVE");
        var owner = reserveFixture(actor, sku);
        var create = new ReservationService.Create(UUID.randomUUID(), owner, new BigDecimal("20"));
        var created = whilePostingWaits(actor, () -> reservations.create(create), () -> reservations.create(create)).get();
        assertReserved(actor, owner, "20");
        var sameKeyWrongQuantity = new ReservationService.Create(create.operationId(), owner, new BigDecimal("21"));
        assertThatThrownBy(() -> asReservationActor(actor, () -> reservations.create(sameKeyWrongQuantity)))
                .isInstanceOf(ResponseStatusException.class);
        var release = transition(owner, created, "20");
        assertThat(whilePostingWaits(actor, () -> reservations.release(release), () -> reservations.release(release))
                .get().status()).isEqualTo("RELEASED");
        var next = new ReservationService.Create(UUID.randomUUID(), owner, new BigDecimal("35"));
        var candidate = asReservationActor(actor, () -> reservations.create(next));
        var issue = linkedIssue(owner, sku, "35");
        var consume = transition(owner, candidate, "35");
        var duplicate = whilePostingWaits(actor, () -> stockPosting.issueReserved(issue, consume),
                () -> stockPosting.issueReserved(issue, consume)).get();
        assertThat(duplicate.signedQuantity()).isEqualByComparingTo("-35");
        assertReserved(actor, owner, "0");
        assertPool(sku, "65", "3250000");
        assertThat(jdbc.queryForObject("select count(*) from stock_movements where product_id=?", Long.class, sku))
                .isEqualTo(2);
    }

    @Test
    void reservationSerializesWithOrdinaryIssueAndRejectsInconsistentBalances() throws Exception {
        long actor = account("WAREHOUSE_MANAGER", firstWarehouse);
        long sku = product("-RESISSUE", false, "ACTIVE");
        var owner = reserveFixture(actor, sku);
        var create = new ReservationService.Create(UUID.randomUUID(), owner, new BigDecimal("50"));
        var issue = document(false, firstLocation, sku, null, "51", "0");
        var failedIssue = whilePostingWaits(actor, () -> reservations.create(create), () -> stockPosting.issue(issue));
        assertThatThrownBy(failedIssue::get).hasCauseInstanceOf(BusinessException.class);
        assertPool(sku, "100", "5000000");
        assertReserved(actor, owner, "50");
        jdbc.update("update stock_balances set quantity_reserved=49 where id=?", owner.balanceId());
        var reconciliation = asReservationActor(actor, () -> reservations.reconcile(owner.warehouseId(), owner.balanceId()));
        assertThat(reconciliation.actual()).isEqualByComparingTo("49");
        assertThat(reconciliation.expected()).isEqualByComparingTo("50");
        assertThatThrownBy(() -> asReservationActor(actor, () -> reservations.create(
                new ReservationService.Create(UUID.randomUUID(), owner, BigDecimal.ONE))))
                .isInstanceOf(BusinessException.class).hasMessageContaining("reconciliation");
        assertThatThrownBy(() -> withBatchActor(actor, () -> transactions.execute(status -> reservations.create(create))))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void releaseCanResolveInactiveProductOrLocationAndHistoricalReservationIsRetained() {
        long actor = account("WAREHOUSE_MANAGER", firstWarehouse);
        long sku = product("-RESRESOLVE", false, "ACTIVE");
        var owner = reserveFixture(actor, sku);
        var created = asReservationActor(actor, () -> reservations.create(
                new ReservationService.Create(UUID.randomUUID(), owner, new BigDecimal("15"))));
        jdbc.update("update products set status='INACTIVE' where id=?", sku);
        jdbc.update("update sales_orders set status='CANCELLED' where id=?", owner.salesOrderId());
        assertThat(asReservationActor(actor, () -> reservations.release(transition(owner, created, "15"))).status())
                .isEqualTo("RELEASED");
        assertReserved(actor, owner, "0");
        assertPool(sku, "100", "5000000");
        assertThatThrownBy(() -> jdbc.update("update stock_reservations set status='ACTIVE' where id=?",
                created.reservationId())).hasMessageContaining("Invalid reservation history change");
        assertThatThrownBy(() -> jdbc.update("delete from stock_reservations where id=?", created.reservationId()))
                .hasMessageContaining("stock_reservations is append-only");
        long other = insert("""
                insert into sales_orders(code,customer_id)
                select ?,customer_id from sales_orders where id=? returning id
                """, code + "-REASSIGN", owner.salesOrderId());
        assertThatThrownBy(() -> jdbc.update("update sales_order_items set sales_order_id=? where id=?", other,
                owner.salesOrderItemId())).hasMessageContaining("Reserved sales line ownership is immutable");
    }

    private ReservationService.Owner reserveFixture(long actor, long sku) {
        stockTransaction(actor, true, document(true, firstLocation, sku, null, "100", "50000"));
        long balance = jdbc.queryForObject("select id from stock_balances where product_id=?", Long.class, sku);
        long customer = insert("insert into customers(code,name) values (?,?) returning id", code + "-RES", code);
        long order = insert("insert into sales_orders(code,customer_id) values (?,?) returning id", code + "-RS", customer);
        long item = insert("insert into sales_order_items(sales_order_id,product_id,quantity,unit_price)"
                + " values (?,?,100,0) returning id", order, sku);
        jdbc.update("update sales_orders set status='PENDING_APPROVAL' where id=?", order);
        jdbc.update("update sales_orders set status='CONFIRMED' where id=?", order);
        return new ReservationService.Owner(firstWarehouse, balance, order, item);
    }

    @Test
    void readsPostedLedgerAndReservationTraceWithoutFinancialFieldsOrWrites() throws Exception {
        long actor = account("WAREHOUSE_MANAGER", firstWarehouse);
        long sku = product("-LEDGER", false, "ACTIVE");
        var owner = reserveFixture(actor, sku);
        long pack = insert("insert into units(code,name) values (?,?) returning id", code + "L", "Ledger pack");
        long conversion = insert("""
                insert into unit_conversions(product_id,from_unit_id,to_unit_id,factor) values (?,?,?,4) returning id
                """, sku, pack, unit);
        var receipt = document(true, firstLocation, sku, null, "8", "10");
        var converted = new Command(receipt.warehouseId(), receipt.documentId(), receipt.lineId(), pack,
                new BigDecimal("2"));
        var receiptMove = stockTransaction(actor, true, converted);
        jdbc.update("update unit_conversions set factor=5,version=version+1 where id=?", conversion);
        stockTransaction(actor, false, document(false, firstLocation, sku, null, "3", "0"));
        var release = asReservationActor(actor, () -> reservations.create(
                new ReservationService.Create(UUID.randomUUID(), owner, new BigDecimal("10"))));
        asReservationActor(actor, () -> reservations.release(transition(owner, release, "10")));
        var reserve = asReservationActor(actor, () -> reservations.create(
                new ReservationService.Create(UUID.randomUUID(), owner, new BigDecimal("20"))));
        var issue = linkedIssue(owner, sku, "20");
        var consume = transition(owner, reserve, "20");
        var issueMove = asReservationActor(actor, () -> stockPosting.issueReserved(issue, consume));
        assertThat(asReservationActor(actor, () -> stockPosting.issueReserved(issue, consume))).isEqualTo(issueMove);
        var state = inventoryStateForLedger(sku);
        String admin = login(account("ADMIN"));
        var page = expect(withId(get(API + "/inventory/movements"), "productId", sku).param("size", "2"), admin, 200);
        assertThat(page.path("totalElements").asLong()).isEqualTo(4);
        assertThat(page.path("totalPages").asLong()).isEqualTo(2);
        var received = expect(get(API + "/inventory/movements/{id}", receiptMove.movementId()), admin, 200);
        assertThat(received.path("conversion").path("factor").decimalValue()).isEqualByComparingTo("4");
        assertThat(received.path("conversion").path("definitionVersion").asLong()).isZero();
        assertThat(received.path("conversion").path("direction").asText()).isEqualTo("DIRECT");
        assertThat(received.path("quantity").decimalValue()).isEqualByComparingTo("8");
        assertThat(received.path("sourceId").asLong()).isEqualTo(receipt.documentId());
        var issued = expect(get(API + "/inventory/movements/{id}", issueMove.movementId()), admin, 200);
        assertThat(issued.path("reservationBacked").asBoolean()).isTrue();
        assertThat(issued.path("quantity").decimalValue()).isEqualByComparingTo("-20");
        assertThat(issued.path("direction").asText()).isEqualTo("OUT");
        assertThat(issued.path("conversion").path("direction").asText()).isEqualTo("IDENTITY");
        assertThat(issued.toString()).doesNotContainIgnoringCase("cost").doesNotContainIgnoringCase("value")
                .doesNotContainIgnoringCase("currency").doesNotContainIgnoringCase("reservationId");
        var byKey = expect(get(API + "/inventory/movements").param("postingKey", issued.path("postingKey").asText()),
                admin, 200);
        assertThat(byKey.path("totalElements").asLong()).isEqualTo(1);
        var bySource = expect(withId(withId(get(API + "/inventory/movements").param("sourceType", "GOODS_ISSUE"),
                "sourceId", issue.documentId()), "sourceLineId", issue.lineId()), admin, 200);
        assertThat(bySource.path("totalElements").asLong()).isEqualTo(1);
        var reconciliation = withPostingActor(actor, () -> movementQuery.reconcile(firstWarehouse, sku, BigDecimal.ZERO));
        assertThat(reconciliation.status()).isEqualTo(ReconciliationStatus.RECONCILED);
        assertThat(reconciliation.expectedPhysical()).isEqualByComparingTo("85");
        assertThat(withPostingActor(actor, () -> movementQuery.reconcile(firstWarehouse, sku, null)).status())
                .isEqualTo(ReconciliationStatus.INSUFFICIENT_HISTORY);
        assertThat(inventoryStateForLedger(sku)).isEqualTo(state);
        jdbc.update("update stock_balances set quantity_on_hand=86 where product_id=?", sku);
        assertThat(withPostingActor(actor, () -> movementQuery.reconcile(firstWarehouse, sku, BigDecimal.ZERO)).status())
                .isEqualTo(ReconciliationStatus.DISCREPANCY);
    }

    @Test
    void ledgerFiltersScopeAndDatesBeforePagingAndKeepsLegacyEvidenceUnknown() throws Exception {
        long actor = account("ADMIN", firstWarehouse);
        long first = legacyMovement(actor, firstWarehouse, firstLocation, product, batch, "2025-01-01T00:00:00Z");
        long second = legacyMovement(actor, firstWarehouse, zeroLocation, product, batch, "2025-01-01T00:00:00Z");
        long legacyOther = legacyMovement(actor, secondWarehouse, secondLocation, product, secondBatch, "2025-01-01T00:00:00Z");
        long warehouseBin = location(inactiveWarehouse, "LEGACY", "INACTIVE");
        long inactive = legacyMovement(actor, inactiveWarehouse, warehouseBin, product, batch, "2025-01-01T00:00:00Z");
        legacyMovement(actor, firstWarehouse, firstLocation, product, batch, "2025-01-02T00:00:00Z");
        long viewerId = account("VIEWER", firstWarehouse);
        String viewer = login(viewerId);
        String admin = login(actor);
        String path = API + "/inventory/movements";
        var page = expect(withId(get(path), "productId", product).param("postedFrom", "2025-01-01T07:00:00+07:00")
                .param("postedBefore", "2025-01-02T00:00:00Z").param("movementType", "RECEIPT")
                .param("direction", "IN").param("size", "1"), viewer, 200);
        assertThat(page.path("totalElements").asLong()).isEqualTo(2);
        assertThat(page.path("content").get(0).path("id").asLong()).isEqualTo(second);
        var legacy = expect(get(path + "/{id}", first), viewer, 200);
        assertThat(legacy.path("conversion").isNull()).isTrue();
        assertThat(legacy.path("sourceType").isNull()).isTrue();
        assertThat(legacy.path("postingKey").isNull()).isTrue();
        expect(get(path + "/{id}", second), viewer, 200);
        expect(get(path + "/{id}", legacyOther), viewer, 404);
        expect(get(path + "/{id}", inactive), admin, 404);
        expect(get(path + "/{id}", Long.MAX_VALUE), admin, 404);
        expect(get(path), null, 401);
        expect(get(path), login(account(null, firstWarehouse)), 403);
        expect(withId(get(path), "warehouseId", secondWarehouse), viewer, 403);
        expect(get(path).param("sourceType", "GOODS_RECEIPT"), viewer, 403);
        expect(get(path).param("postingKey", "legacy-" + legacyOther), viewer, 403);
        assertThat(expect(withId(withId(get(path), "batchId", batch), "locationId", zeroLocation), viewer, 200)
                .path("totalElements").asLong()).isEqualTo(1);
        expect(withId(withId(get(path), "batchId", batch), "productId", untracked), viewer, 400);
        expect(withId(withId(get(path), "locationId", zeroLocation), "warehouseId", secondWarehouse), admin, 400);
        expect(get(path).param("postedFrom", "2025-01-01T00:00:00Z"), viewer, 400);
        expect(get(path).param("postedFrom", "2025-01-01T00:00:00").param("postedBefore", "2025-01-02T00:00:00Z"),
                viewer, 400);
        expect(get(path).param("postedFrom", "2025-01-02T00:00:00Z").param("postedBefore", "2025-01-01T00:00:00Z"),
                viewer, 400);
        expect(get(path).param("size", "101"), viewer, 400);
        expect(get(path).param("sort", "unitCost,asc"), admin, 400);
        expect(get(path).param("inventoryValue", "12"), admin, 400);
        assertThat(withPostingActor(actor, () -> movementQuery.reconcile(firstWarehouse, product, BigDecimal.ZERO))
                .status()).isEqualTo(ReconciliationStatus.INSUFFICIENT_HISTORY);
        jdbc.update("delete from user_warehouse_access where user_id=?", viewerId);
        expect(get(path + "/{id}", first), viewer, 404);
        assertThat(expect(get(path), viewer, 200).path("totalElements").asLong()).isZero();
        jdbc.update("delete from user_roles where user_id=?", viewerId);
        expect(get(path), viewer, 403);
        assertThatThrownBy(() -> jdbc.update("delete from stock_movements where id=?", first))
                .hasMessageContaining("stock_movements is append-only");
    }

    @Test
    void reconcilesMultipleLotsAndLocationsWithReciprocalHistoryAndWarehouseIsolation() throws Exception {
        long actor = account("WAREHOUSE_MANAGER", firstWarehouse, secondWarehouse);
        long scopedActor = account("WAREHOUSE_MANAGER", firstWarehouse);
        long sku = insert("insert into products(sku,name,base_unit_id,track_batch) values (?,?,?,true) returning id",
                code + "-LEDGERLOTS", code, unit);
        long lotA = register(actor, firstWarehouse, sku, "A", null, null);
        long lotB = register(actor, firstWarehouse, sku, "B", null, null);
        long sibling = location(firstWarehouse, "LEDGER-SIBLING", "ACTIVE");
        long pack = insert("insert into units(code,name) values (?,?) returning id", code + "R", "Reciprocal package");
        long definition = insert("""
                insert into unit_conversions(product_id,from_unit_id,to_unit_id,factor) values (?,?,?,0.25) returning id
                """, sku, unit, pack);
        var source = document(true, firstLocation, sku, lotA, "4", "2");
        var converted = new Command(firstWarehouse, source.documentId(), source.lineId(), pack, BigDecimal.ONE);
        var movement = stockTransaction(actor, true, converted);
        jdbc.update("update unit_conversions set status='INACTIVE',version=version+1 where id=?", definition);
        stockTransaction(actor, true, document(true, sibling, sku, lotB, "1", "6"));
        var hiddenSource = documentAt(secondWarehouse, true, secondLocation, sku, lotA, "3", "10");
        var hiddenMovement = stockTransaction(actor, true, hiddenSource);
        String token = login(scopedActor);
        String path = API + "/inventory/movements";
        var detail = expect(get(path + "/{id}", movement.movementId()), token, 200);
        assertThat(detail.path("conversion").path("direction").asText()).isEqualTo("RECIPROCAL");
        assertThat(detail.path("conversion").path("factor").decimalValue()).isEqualByComparingTo("0.25");
        assertThat(detail.path("quantity").decimalValue()).isEqualByComparingTo("4");
        assertThat(expect(withId(withId(get(path), "productId", sku), "batchId", lotA), token, 200)
                .path("totalElements").asLong()).isEqualTo(1);
        expect(get(path + "/{id}", hiddenMovement.movementId()), token, 404);
        assertThat(expect(withId(get(path).param("sourceType", "GOODS_RECEIPT"), "sourceId", hiddenSource.documentId()),
                token, 200).path("totalElements").asLong()).isZero();
        var firstTotal = withPostingActor(scopedActor, () -> movementQuery.reconcile(firstWarehouse, sku, BigDecimal.ZERO));
        assertThat(firstTotal.status()).isEqualTo(ReconciliationStatus.RECONCILED);
        assertThat(firstTotal.physical()).isEqualByComparingTo("5");
        assertThatThrownBy(() -> withPostingActor(scopedActor,
                () -> movementQuery.reconcile(secondWarehouse, sku, BigDecimal.ZERO))).isInstanceOf(AccessDeniedException.class);
        stockTransaction(actor, false, document(false, firstLocation, sku, lotA, "4", "0"));
        stockTransaction(actor, false, document(false, sibling, sku, lotB, "1", "0"));
        var depleted = withPostingActor(scopedActor, () -> movementQuery.reconcile(firstWarehouse, sku, BigDecimal.ZERO));
        assertThat(depleted.status()).isEqualTo(ReconciliationStatus.RECONCILED);
        assertThat(depleted.physical()).isZero();
    }

    @Test
    void valuationReadsWarehousePoolsAndPreservesExactHistoricalValues() throws Exception {
        long actor = account("WAREHOUSE_MANAGER", firstWarehouse, secondWarehouse);
        long accountant = account("ACCOUNTANT", firstWarehouse);
        long sku = insert("insert into products(sku,name,base_unit_id,track_batch) values (?,?,?,true) returning id",
                code + "-VALUED", code, unit);
        long sibling = location(firstWarehouse, "VALUATION-SIBLING", "ACTIVE");
        long lotA = register(actor, firstWarehouse, sku, "VA", null, null);
        long lotB = register(actor, firstWarehouse, sku, "VB", null, null);
        String path = API + "/inventory/valuations";
        String token = login(accountant);
        String quantityToken = login(actor);
        expect(withId(get(path), "productId", sku), quantityToken, 403);
        expect(withId(get(path), "warehouseId", secondWarehouse), token, 403);
        expect(withId(get(path), "warehouseId", inactiveWarehouse), token, 403);
        expect(get(path).param("sort", "inventoryValue,desc"), token, 400);
        assertThat(expect(withId(get(path), "productId", sku), token, 200).path("totalElements").asLong()).isZero();
        stockTransaction(actor, true, document(true, firstLocation, sku, lotA, "100", "50000"));
        stockTransaction(actor, true, document(true, sibling, sku, lotB, "50", "60000"));
        stockTransaction(actor, true, documentAt(secondWarehouse, true, secondLocation, sku, lotA, "100", "70000"));
        var filtered = withId(get(path).param("size", "1"), "productId", sku);
        var page = expect(filtered, token, 200);
        assertThat(page.path("totalElements").asLong()).isEqualTo(1);
        var row = page.path("content").get(0);
        assertThat(row.path("warehouseId").asLong()).isEqualTo(firstWarehouse);
        assertThat(row.path("currency").asText()).isEqualTo("VND");
        assertThat(row.path("physicalQuantity").decimalValue()).isEqualByComparingTo("150");
        assertThat(row.path("inventoryValue").decimalValue()).isEqualByComparingTo("8000000");
        assertThat(row.path("averageCost").decimalValue()).isEqualByComparingTo("53333.333333");

        var issue = document(false, firstLocation, sku, lotA, "40", "0");
        var firstIssue = stockTransaction(actor, false, issue);
        assertThat(stockTransaction(actor, false, issue).movementId()).isEqualTo(firstIssue.movementId());
        assertThat(movementValue(firstIssue.movementId())).isEqualByComparingTo("-2133333.333333333333");
        var remaining = expect(filtered, token, 200).path("content").get(0);
        assertThat(remaining.path("physicalQuantity").decimalValue()).isEqualByComparingTo("110");
        assertThat(jdbc.queryForObject("select inventory_value from inventory_valuations where warehouse_id=? and product_id=?",
                BigDecimal.class, firstWarehouse, sku)).isEqualByComparingTo("5866666.666666666667");
        var firstDepletion = stockTransaction(actor, false, document(false, firstLocation, sku, lotA, "60", "0"));
        var lastDepletion = stockTransaction(actor, false, document(false, sibling, sku, lotB, "50", "0"));
        assertThat(movementValue(firstDepletion.movementId())).isEqualByComparingTo("-3200000.000000000000");
        assertThat(movementValue(lastDepletion.movementId())).isEqualByComparingTo("-2666666.666666666667");
        var zero = expect(filtered, token, 200).path("content").get(0);
        assertThat(zero.path("inventoryValue").decimalValue()).isZero();
        assertThat(zero.path("averageCost").decimalValue()).isZero();
        assertThat(zero.path("physicalQuantity").decimalValue()).isZero();
        stockTransaction(actor, true, document(true, firstLocation, sku, lotA, "20", "70000"));
        assertThat(expect(filtered, token, 200).path("content").get(0).path("inventoryValue").decimalValue())
                .isEqualByComparingTo("1400000");
        assertThat(movementValue(firstIssue.movementId())).isEqualByComparingTo("-2133333.333333333333");
        assertThat(jdbc.queryForObject("select unit_cost from stock_movements where id=?", BigDecimal.class,
                firstIssue.movementId())).isEqualByComparingTo("53333.333333");
        assertThat(jdbc.queryForObject("select inventory_value from inventory_valuations where warehouse_id=? and product_id=?",
                BigDecimal.class, secondWarehouse, sku)).isEqualByComparingTo("7000000");
        jdbc.update("delete from user_warehouse_access where user_id=? and warehouse_id=?", accountant, firstWarehouse);
        assertThat(expect(filtered, token, 200).path("totalElements").asLong()).isZero();
        jdbc.update("delete from user_roles where user_id=?", accountant);
        expect(filtered, token, 403);
    }

    @Test
    void reservationConsumptionValuesAtPostingAndFinancialReadersSeeOnlyCommittedState() throws Exception {
        long actor = account("WAREHOUSE_MANAGER", firstWarehouse);
        long accountant = account("ACCOUNTANT", firstWarehouse);
        long sku = product("-RESERVATION-VALUATION", false, "ACTIVE");
        var owner = reserveFixture(actor, sku);
        var created = asReservationActor(actor, () -> reservations.create(
                new ReservationService.Create(UUID.randomUUID(), owner, new BigDecimal("30"))));
        assertPool(sku, "100", "5000000");
        var receipt = document(true, firstLocation, sku, null, "50", "60000");
        var issue = linkedIssue(owner, sku, "30");
        var consume = transition(owner, created, "30");
        var opening = new InventoryValuationQueryService.Opening(BigDecimal.ZERO, BigDecimal.ZERO);
        var readGrants = List.of("INVENTORY_READ", "INVENTORY_COST_READ");
        Supplier<InventoryValuationQueryService.Reconciliation> reconcile = () ->
                withGrants(accountant, readGrants, () -> valuationQuery.reconcile(firstWarehouse, sku, opening));

        try (var reader = Executors.newSingleThreadExecutor()) {
            withPostingActor(actor, () -> transactions.execute(status -> {
                stockPosting.receive(receipt);
                stockPosting.issueReserved(issue, consume);
                var visible = CompletableFuture.supplyAsync(reconcile, reader).orTimeout(8, TimeUnit.SECONDS).join();
                assertThat(visible.status()).isEqualTo(InventoryValuationQueryService.Status.RECONCILED);
                assertThat(visible.inventoryValue()).isEqualByComparingTo("5000000");
                status.setRollbackOnly();
                return null;
            }));
        }
        assertPool(sku, "100", "5000000");
        assertReserved(actor, owner, "30");
        stockTransaction(actor, true, receipt);
        var consumed = asReservationActor(actor, () -> stockPosting.issueReserved(issue, consume));
        assertThat(asReservationActor(actor, () -> stockPosting.issueReserved(issue, consume))).isEqualTo(consumed);
        assertThat(movementValue(consumed.movementId())).isEqualByComparingTo("-1600000");
        assertPool(sku, "120", "6400000");
        assertReserved(actor, owner, "0");
        var current = reconcile.get();
        assertThat(current.expectedValue()).isEqualByComparingTo("6400000");
        assertThat(current.status()).isEqualTo(InventoryValuationQueryService.Status.RECONCILED);
        assertThat(withGrants(accountant, readGrants, () -> valuationQuery.reconcile(firstWarehouse, sku, null))
                .status()).isEqualTo(InventoryValuationQueryService.Status.INSUFFICIENT_HISTORY);
        var incorrectOpening = new InventoryValuationQueryService.Opening(BigDecimal.ONE, BigDecimal.ONE);
        var discrepancy = withGrants(accountant, readGrants,
                () -> valuationQuery.reconcile(firstWarehouse, sku, incorrectOpening));
        assertThat(discrepancy.quantityDiscrepancy()).isTrue();
        assertThat(discrepancy.valueDiscrepancy()).isTrue();
        assertThatThrownBy(() -> withGrants(accountant, readGrants,
                () -> valuationQuery.reconcile(secondWarehouse, sku, opening))).isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void receiptAndReservationConsumptionSerializeTheirFinancialEffects() throws Exception {
        long actor = account("WAREHOUSE_MANAGER", firstWarehouse);
        long sku = product("-RECEIPT-CONSUME-RACE", false, "ACTIVE");
        var owner = reserveFixture(actor, sku);
        var created = asReservationActor(actor, () -> reservations.create(
                new ReservationService.Create(UUID.randomUUID(), owner, new BigDecimal("30"))));
        var receipt = document(true, firstLocation, sku, null, "50", "60000");
        var issue = linkedIssue(owner, sku, "30");
        var consume = transition(owner, created, "30");

        var result = whilePostingWaits(actor, () -> stockPosting.receive(receipt),
                () -> stockPosting.issueReserved(issue, consume)).get(10, TimeUnit.SECONDS);
        assertThat(asReservationActor(actor, () -> stockPosting.issueReserved(issue, consume))).isEqualTo(result);
        assertThat(movementValue(result.movementId())).isEqualByComparingTo("-1600000");
        assertPool(sku, "120", "6400000");
        assertReserved(actor, owner, "0");
        assertThat(jdbc.queryForObject("""
                select count(*) from stock_movements m join stock_posting_evidence e on e.movement_id=m.id
                where m.product_id=?
                """, Long.class, sku)).isEqualTo(3);
        assertThat(jdbc.queryForObject("""
                select count(*) from stock_reservation_operations o
                join stock_reservations r on r.id=o.reservation_id where r.product_id=?
                """, Long.class, sku)).isEqualTo(2);
        assertThat(jdbc.queryForObject("""
                select count(*) from audit_logs where after_values->>'productId'=? and
                  action in ('STOCK_POSTED','RESERVATION_CREATE','RESERVATION_CONSUME')
                """, Long.class, Long.toString(sku))).isEqualTo(5);
    }

    @Test
    void goldenInventoryLifecycleReconcilesIndependentQuantityAndValue() throws Exception {
        long actor = account("WAREHOUSE_MANAGER", firstWarehouse);
        long accountant = account("ACCOUNTANT", firstWarehouse);
        long sku = product("-GOLDEN", false, "ACTIVE");
        var owner = reserveFixture(actor, sku);
        assertGolden(sku, owner, "100", "0", "5000000");
        long pack = insert("insert into units(code,name) values (?,?) returning id", code + "G", "Golden pack");
        long definition = insert("""
                insert into unit_conversions(product_id,from_unit_id,to_unit_id,factor)
                values (?,?,?,10) returning id
                """, sku, pack, unit);
        var second = document(true, firstLocation, sku, null, "100", "70000");
        var converted = new Command(firstWarehouse, second.documentId(), second.lineId(), pack, BigDecimal.TEN);
        var convertedMovement = stockTransaction(actor, true, converted);
        assertGolden(sku, owner, "200", "0", "12000000");
        var reserve = new ReservationService.Create(UUID.randomUUID(), owner, new BigDecimal("50"));
        var first = asReservationActor(actor, () -> reservations.create(reserve));
        assertThat(asReservationActor(actor, () -> reservations.create(reserve))).isEqualTo(first);
        assertGolden(sku, owner, "200", "50", "12000000");
        var excessive = document(false, firstLocation, sku, null, "151", "0");
        assertThatThrownBy(() -> stockTransaction(actor, false, excessive)).isInstanceOf(BusinessException.class);
        var ordinary = stockTransaction(actor, false, document(false, firstLocation, sku, null, "30", "0"));
        assertThat(movementValue(ordinary.movementId())).isEqualByComparingTo("-1800000");
        assertGolden(sku, owner, "170", "50", "10200000");
        asReservationActor(actor, () -> reservations.release(transition(owner, first, "50")));
        assertGolden(sku, owner, "170", "0", "10200000");
        var next = asReservationActor(actor, () -> reservations.create(
                new ReservationService.Create(UUID.randomUUID(), owner, new BigDecimal("40"))));
        assertGolden(sku, owner, "170", "40", "10200000");
        var issue = linkedIssue(owner, sku, "40");
        var consume = transition(owner, next, "40");
        var consumed = asReservationActor(actor, () -> stockPosting.issueReserved(issue, consume));
        assertThat(asReservationActor(actor, () -> stockPosting.issueReserved(issue, consume))).isEqualTo(consumed);
        assertThat(movementValue(consumed.movementId())).isEqualByComparingTo("-2400000");
        assertGolden(sku, owner, "130", "0", "7800000");
        var depleted = stockTransaction(actor, false, document(false, firstLocation, sku, null, "130", "0"));
        assertThat(movementValue(depleted.movementId())).isEqualByComparingTo("-7800000");
        assertGolden(sku, owner, "0", "0", "0");
        stockTransaction(actor, true, document(true, firstLocation, sku, null, "20", "80000"));
        assertGolden(sku, owner, "20", "0", "1600000");
        jdbc.update("update unit_conversions set status='INACTIVE',version=version+1 where id=?", definition);
        assertThat(stockTransaction(actor, true, converted)).isEqualTo(convertedMovement);
        var conflict = new Command(firstWarehouse, second.documentId(), second.lineId(), pack, BigDecimal.ONE);
        assertThatThrownBy(() -> stockTransaction(actor, true, conflict)).isInstanceOf(ResponseStatusException.class);
        assertThat(movementValue(convertedMovement.movementId())).isEqualByComparingTo("7000000");
        String token = login(accountant);
        var valuation = expect(withId(get(API + "/inventory/valuations"), "productId", sku), token, 200)
                .path("content").get(0);
        assertThat(valuation.path("averageCost").decimalValue()).isEqualByComparingTo("80000");
        assertThat(valuation.path("inventoryValue").decimalValue()).isEqualByComparingTo("1600000");
        var history = expect(get(API + "/inventory/movements/{id}", convertedMovement.movementId()), token, 200);
        assertThat(history.path("conversion").path("factor").decimalValue()).isEqualByComparingTo("10");
        assertThat(history.has("unitCost")).isFalse();
        var reconciliation = withGrants(accountant, List.of("INVENTORY_READ", "INVENTORY_COST_READ"),
                () -> valuationQuery.reconcile(firstWarehouse, sku,
                        new InventoryValuationQueryService.Opening(BigDecimal.ZERO, BigDecimal.ZERO)));
        assertThat(reconciliation.status()).isEqualTo(InventoryValuationQueryService.Status.RECONCILED);
        assertThat(reconciliation.expectedQuantity()).isEqualByComparingTo("20");
        assertThat(reconciliation.expectedValue()).isEqualByComparingTo("1600000");
        assertThat(jdbc.queryForObject("""
                select count(*) from stock_movements m join stock_posting_evidence e on m.id=e.movement_id
                where m.product_id=?
                """, Long.class, sku)).isEqualTo(6);
        assertThat(jdbc.queryForObject("""
                select count(*) from stock_reservation_operations o join stock_reservations r on r.id=o.reservation_id
                where r.product_id=?
                """, Long.class, sku)).isEqualTo(4);
        assertThat(jdbc.queryForObject("select count(*) from audit_logs where after_values->>'productId'=?",
                Long.class, Long.toString(sku))).isEqualTo(10);
    }

    private void assertGolden(long sku, ReservationService.Owner owner, String physical, String reserved, String value) {
        assertPool(sku, physical, value);
        assertThat(jdbc.queryForObject("select quantity_reserved from stock_balances where id=?",
                BigDecimal.class, owner.balanceId())).isEqualByComparingTo(reserved);
        assertThat(jdbc.queryForObject("""
                select coalesce(sum(quantity),0) from stock_reservations where product_id=? and status='ACTIVE'
                """, BigDecimal.class, sku)).isEqualByComparingTo(reserved);
        assertThat(jdbc.queryForObject("""
                select sum(e.value_delta) from stock_movements m join stock_posting_evidence e on m.id=e.movement_id
                where m.product_id=?
                """, BigDecimal.class, sku)).isEqualByComparingTo(value);
    }

    private BigDecimal movementValue(long movement) {
        return jdbc.queryForObject("select value_delta from stock_posting_evidence where movement_id=?",
                BigDecimal.class, movement);
    }

    private long legacyMovement(long actor, long warehouse, long location, long sku, long lot, String date) {
        long reference = jdbc.queryForObject("select nextval('stock_movements_id_seq')", Long.class);
        return insert("""
                insert into stock_movements(id,created_at,movement_type,product_id,warehouse_id,location_id,batch_id,
                    quantity,unit_cost,ref_type,ref_id,ref_line_id,posting_key,created_by)
                values (?,cast(? as timestamptz),'RECEIPT',?,?,?,?,1,7,'GOODS_RECEIPT',?,?,?,?) returning id
                """, reference, date, sku, warehouse, location, lot, reference, reference, "legacy-" + reference, actor);
    }

    private List<String> inventoryStateForLedger(long sku) {
        return jdbc.queryForList("""
                select to_jsonb(b)::text from stock_balances b where product_id=?
                union all select to_jsonb(v)::text from inventory_valuations v where product_id=?
                union all select to_jsonb(m)::text from stock_movements m where product_id=?
                union all select to_jsonb(r)::text from stock_reservations r where product_id=?
                union all select to_jsonb(e)::text from stock_posting_evidence e join stock_movements m on m.id=e.movement_id
                    where m.product_id=?
                union all select to_jsonb(o)::text from stock_reservation_operations o
                    join stock_reservations r on r.id=o.reservation_id where r.product_id=?
                order by 1
                """, String.class, sku, sku, sku, sku, sku, sku);
    }

    private Command linkedIssue(ReservationService.Owner owner, long sku, String quantity) {
        long issue = insert("""
                insert into goods_issues(code,warehouse_id,customer_id,sales_order_id)
                select ?,?,customer_id,id from sales_orders where id=? returning id
                """, UUID.randomUUID().toString(), owner.warehouseId(), owner.salesOrderId());
        long line = insert("""
                insert into goods_issue_items(goods_issue_id,warehouse_id,location_id,product_id,
                    sales_order_id,sales_order_item_id,quantity,unit_cost) values (?,?,?,?,?,?,?,0) returning id
                """, issue, owner.warehouseId(), firstLocation, sku, owner.salesOrderId(), owner.salesOrderItemId(),
                new BigDecimal(quantity));
        jdbc.update("update goods_issues set status='PENDING_APPROVAL' where id=?", issue);
        jdbc.update("update goods_issues set status='CONFIRMED' where id=?", issue);
        return new Command(owner.warehouseId(), issue, line, unit, new BigDecimal(quantity));
    }

    private ReservationService.Transition transition(ReservationService.Owner owner, ReservationService.Outcome row,
                                                      String quantity) {
        return new ReservationService.Transition(UUID.randomUUID(), owner, row.reservationId(), new BigDecimal(quantity));
    }

    private <T> T asReservationActor(long actor, Supplier<T> action) {
        return withPostingActor(actor, () -> transactions.execute(status -> action.get()));
    }

    private void assertReserved(long actor, ReservationService.Owner owner, String quantity) {
        var state = asReservationActor(actor, () -> reservations.reconcile(owner.warehouseId(), owner.balanceId()));
        assertThat(state.actual()).isEqualByComparingTo(quantity);
        assertThat(state.expected()).isEqualByComparingTo(quantity);
    }

    private static void await(CountDownLatch latch) {
        try {
            if (!latch.await(8, TimeUnit.SECONDS)) {
                throw new AssertionError("Batch test synchronization timed out");
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new AssertionError(ex);
        }
    }

    private long register(long actor, long warehouse, long productId, String number, LocalDate made, LocalDate expiry) {
        return withBatchActor(actor, () -> transactions.execute(
                status -> registration.resolveOrRegister(warehouse, productId, number, made, expiry)));
    }

    private static <T> T withBatchActor(long actor, Supplier<T> operation) {
        var grants = new AuthorizationGrants(List.of("WAREHOUSE_MANAGER"), List.of("BATCH_MANAGE"));
        var principal = new SessionPrincipal(actor, UUID.randomUUID(), 0, grants);
        var authentication = UsernamePasswordAuthenticationToken.authenticated(principal, null,
                List.of(new SimpleGrantedAuthority("BATCH_MANAGE")));
        SecurityContextHolder.getContext().setAuthentication(authentication);
        try {
            return operation.get();
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    private Map<String, ?> inventoryState() {
        return Map.of(
                "balances", jdbc.queryForList("select * from stock_balances where product_id in (?,?,?) order by id",
                        product, untracked, emptyProduct),
                "reservations", jdbc.queryForList("select * from stock_reservations where sales_order_item_id=?", salesItem),
                "movements", jdbc.queryForList("select * from stock_movements where product_id in (?,?,?)",
                        product, untracked, emptyProduct));
    }

    private static MockHttpServletRequestBuilder withId(MockHttpServletRequestBuilder request, String key, long id) {
        return request.param(key, Long.toString(id));
    }

    private static void quantities(JsonNode node, String physical, String reserved, String available) {
        assertThat(node.path("physicalQuantity").decimalValue()).isEqualByComparingTo(new BigDecimal(physical));
        assertThat(node.path("reservedQuantity").decimalValue()).isEqualByComparingTo(new BigDecimal(reserved));
        assertThat(node.path("availableQuantity").decimalValue()).isEqualByComparingTo(new BigDecimal(available));
    }

    private long insert(String sql, Object... args) {
        return jdbc.queryForObject(sql, Long.class, args);
    }

    private long product(String suffix, boolean tracked, String status) {
        return insert("""
                insert into products(sku,name,base_unit_id,track_batch,track_expiry,status,cost_price,sale_price)
                values (?,?,?,?,?,?,16,71) returning id
                """, code + suffix, code, unit, tracked, tracked, status);
    }

    private long warehouse(String suffix, String status) {
        return insert("insert into warehouses(code,name,status) values (?,?,?) returning id", code + suffix, code, status);
    }

    private long location(long warehouse, String name, String status) {
        return insert("insert into locations(warehouse_id,code,name,status) values (?,?,?,?) returning id",
                warehouse, name, name, status);
    }

    private long balance(long warehouse, long location, long productId, Long batchId, String physical, String reserved) {
        return insert("""
                insert into stock_balances(warehouse_id,location_id,product_id,batch_id,quantity_on_hand,
                    quantity_reserved,average_unit_cost) values (?,?,?,?,?,?,83) returning id
                """, warehouse, location, productId, batchId, new BigDecimal(physical), new BigDecimal(reserved));
    }

    private long account(String role, long... warehouses) {
        long user = insert("insert into users(username,password_hash) values (?,?) returning id",
                UUID.randomUUID().toString(), passwords.encode(PASSWORD));
        if (role != null) {
            jdbc.update("insert into user_roles(user_id,role_id) select ?,id from roles where code=?", user, role);
        }
        for (long warehouse : warehouses) {
            assign(user, warehouse);
        }
        return user;
    }

    private void assign(long user, long warehouse) {
        jdbc.update("insert into user_warehouse_access(user_id,warehouse_id,assigned_by) values (?,?,?)",
                user, warehouse, user);
    }

    private String login(long user) throws Exception {
        String username = jdbc.queryForObject("select username from users where id=?", String.class, user);
        return expect(post(API + "/auth/login").with(request -> {
            request.setRemoteAddr("192.0.2." + user % 250);
            return request;
        }).contentType("application/json").content(json.writeValueAsString(Map.of("username", username, "password", PASSWORD))),
                null, 200).path("accessToken").asText();
    }

    private JsonNode expect(MockHttpServletRequestBuilder request, String token, int status) throws Exception {
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        var result = mvc.perform(request).andReturn().getResponse();
        assertThat(result.getStatus()).as("%s", result.getContentAsString()).isEqualTo(status);
        return status == 200 ? json.readTree(result.getContentAsString()).path("data") : null;
    }
}
