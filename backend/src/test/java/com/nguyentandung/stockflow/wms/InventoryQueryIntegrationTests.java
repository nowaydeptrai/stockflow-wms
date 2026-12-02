package com.nguyentandung.stockflow.wms;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

import com.nguyentandung.stockflow.wms.auth.application.AuthorizationGrants;
import com.nguyentandung.stockflow.wms.auth.application.SessionPrincipal;
import com.nguyentandung.stockflow.wms.inventory.application.BatchRegistrationService;
import com.nguyentandung.stockflow.wms.inventory.domain.BatchRules;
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
