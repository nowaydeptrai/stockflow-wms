package com.nguyentandung.stockflow.wms;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

import com.nguyentandung.stockflow.wms.auth.application.SessionPrincipal;
import com.nguyentandung.stockflow.wms.warehouse.application.WarehouseModels.CreateWarehouse;
import com.nguyentandung.stockflow.wms.warehouse.application.WarehouseService;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest(properties = "spring.application.name=stockflow-warehouse-tests")
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class WarehouseIntegrationTests {
    private static final String API = "/api/v1/";
    private static final String WAREHOUSES = API + "warehouses";
    private static final String DETAIL = WAREHOUSES + "/{id}";
    private static final String STATUS = DETAIL + "/status";
    private static final String ASSIGNMENT = API + "users/{id}/warehouses";
    private static final String PASSWORD = "warehouse-test-fixture";
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired JsonMapper json;
    @Autowired PasswordEncoder passwords;
    @Autowired WarehouseService warehouses;
    @Autowired TransactionTemplate transactions;

    private String code;
    private String admin;
    private long actorId;

    @BeforeEach
    void setUp() throws Exception {
        code = "WH-" + UUID.randomUUID().toString().substring(0, 12).toUpperCase(Locale.ROOT);
        actorId = account("ADMIN");
        admin = login(actorId);
    }

    @Test
    void normalizesAndUpdatesMetadataAndPreservesLegacyCode() throws Exception {
        long legacy = jdbc.queryForObject("""
                insert into warehouses(code,name,status) values (?,?,'INACTIVE') returning id
                """, Long.class, code.toLowerCase(Locale.ROOT), "Historical");
        expect(post(WAREHOUSES), Map.of("code", code, "name", "Duplicate"), admin, 409);
        assertThat(expect(get(DETAIL, legacy), null, admin, 200).path("code").asText())
                .isEqualTo(code.toLowerCase(Locale.ROOT));
        var created = expect(post(WAREHOUSES), Map.of("code", " \u2003" + code.toLowerCase(Locale.ROOT) + "-NEW ",
                "name", " Main %_ ", "address", " Strip this address\nFloor 2 "), admin, 201);
        long id = created.path("id").asLong();
        assertThat(created.path("code").asText()).isEqualTo(code + "-NEW");
        assertThat(created.path("address").asText()).isEqualTo("Strip this address\nFloor 2");
        var updated = expect(put(DETAIL, id), Map.of("name", " Main %_ ", "version", 0), admin, 200);
        assertThat(updated.path("address").isNull()).isTrue();
        assertThat(updated.path("version").asLong()).isEqualTo(1);
        assertThat(expect(put(DETAIL, id), Map.of("name", "Main %_", "version", 1), admin, 200)
                .path("version").asLong()).isEqualTo(1);
        expect(put(DETAIL, id), Map.of("name", "Stale", "version", 0), admin, 409);
        expect(put(DETAIL, id), Map.of("name", "Main", "code", "CHANGE", "version", 1), admin, 400);
        assertThat(expect(get(WAREHOUSES).param("search", "%_").param("size", "1"), null, admin, 200)
                .path("content").get(0).path("id").asLong()).isEqualTo(id);
        assertThat(expect(get(WAREHOUSES).param("search", code).param("status", "ALL").param("size", "1")
                .param("page", "1"), null, admin, 200).path("totalElements").asLong()).isEqualTo(2);
        var audits = jdbc.queryForList("""
                select action, actor_id, after_values::text as snapshot from audit_logs
                where entity_type='WAREHOUSE' and entity_id=? order by id
                """, "" + id);
        assertThat(audits).hasSize(2).allSatisfy(row -> {
            assertThat(row.get("actor_id")).isEqualTo(actorId);
            assertThat(row.get("snapshot").toString()).doesNotContain("Strip this address", "Floor 2");
        });
        assertThat(audits.get(0).get("action")).isEqualTo("WAREHOUSE_CREATED");
        assertThat(audits.get(1).get("action")).isEqualTo("WAREHOUSE_UPDATED");
    }

    @Test
    void rejectsInvalidInputsAndUnsupportedRoutes() throws Exception {
        for (var body : List.of(Map.of("name", "Missing code"), Map.of("code", code),
                Map.of("code", "bad code", "name", "Name"), Map.of("code", code, "name", " "),
                Map.of("code", "A".repeat(61), "name", "Name"),
                Map.of("code", code, "name", "A".repeat(161)),
                Map.of("code", code, "name", "Name", "address", "A".repeat(2001)),
                Map.of("code", code, "name", "Na\u0000me"), Map.of("code", code, "name", "Name", "status", "ACTIVE"))) {
            expect(post(WAREHOUSES), body, admin, 400);
        }
        expect(get(WAREHOUSES).param("size", "101"), null, admin, 400);
        expect(get(WAREHOUSES).param("sort", "address,asc"), null, admin, 400);
        expect(get(WAREHOUSES).param("sort", "id,asc", "name,asc"), null, admin, 400);
        expect(get(WAREHOUSES).param("status", "ARCHIVED"), null, admin, 400);
        expect(get(WAREHOUSES).param("warehouseId", "1"), null, admin, 400);
        long id = create("VALID");
        expect(put(DETAIL, id), Map.of("name", "No version"), admin, 400);
        expect(patch(STATUS, id), Map.of("status", "ACTIVE", "version", 1.5), admin, 400);
        expect(delete(DETAIL, id), null, admin, 405);
    }

    @Test
    void enforcesScopedQueriesCurrentAssignmentsAndIndependentOperationGrants() throws Exception {
        long own = create("OWN");
        long other = create("OTHER");
        expect(get(WAREHOUSES), null, null, 401);
        expect(get(WAREHOUSES), null, login(account(null)), 403);
        long managerId = account("WAREHOUSE_MANAGER");
        String manager = login(managerId);
        assertThat(expect(get(WAREHOUSES), null, manager, 200).path("totalElements").asInt()).isZero();
        expect(put(ASSIGNMENT, managerId), Map.of("warehouseIds", List.of(own)), admin, 200);
        var page = expect(get(WAREHOUSES).param("search", code).param("status", "ALL").param("size", "1"),
                null, manager, 200);
        assertThat(page.path("totalElements").asInt()).isEqualTo(1);
        assertThat(page.path("content").get(0).path("id").asLong()).isEqualTo(own);
        assertThat(expect(get(WAREHOUSES).param("search", code + "-OTHER"), null, manager, 200)
                .path("totalElements").asInt()).isZero();
        expect(get(DETAIL, own), null, manager, 200);
        expect(get(DETAIL, other), null, manager, 404);
        expect(put(DETAIL, own), Map.of("name", "Assigned edit", "version", 0), manager, 200);
        expect(put(DETAIL, other), Map.of("name", "Denied", "version", 0), manager, 404);
        expect(post(WAREHOUSES), Map.of("code", code + "-DENIED", "name", "Denied"), manager, 403);
        expect(patch(STATUS, own), change("INACTIVE", 1), manager, 403);
        expect(put(ASSIGNMENT, managerId), Map.of("warehouseIds", List.of()), admin, 200);
        expect(get(DETAIL, own), null, manager, 404);
        jdbc.update("delete from user_roles where user_id=?", managerId);
        expect(get(WAREHOUSES), null, manager, 403);
    }

    @Test
    void preservesDormantAssignmentsAndActiveOnlyOperationalScope() throws Exception {
        long id = create("LIFE");
        long viewerId = account("VIEWER");
        long otherViewerId = account("VIEWER");
        expect(put(ASSIGNMENT, viewerId), Map.of("warehouseIds", List.of(id)), admin, 200);
        String viewer = login(viewerId);
        assertThat(expect(get(API + "auth/me"), null, viewer, 200)
                .path("warehouseScope").path("warehouseIds").get(0).asLong()).isEqualTo(id);

        expect(patch(STATUS, id), change("INACTIVE", 0), admin, 200);
        expect(patch(STATUS, id), change("ACTIVE", 0), admin, 409);
        assertThat(expect(get(DETAIL, id), null, admin, 200).path("status").asText()).isEqualTo("INACTIVE");
        expect(get(DETAIL, id), null, viewer, 404);
        for (String token : List.of(viewer, admin)) {
            assertThat(expect(get(API + "auth/me"), null, token, 200).path("warehouseScope").path("warehouseIds"))
                    .noneMatch(warehouse -> warehouse.asLong() == id);
        }
        expect(put(ASSIGNMENT, viewerId), Map.of("warehouseIds", List.of(id)), admin, 200);
        expect(put(ASSIGNMENT, otherViewerId), Map.of("warehouseIds", List.of(id)), admin, 404);
        expect(put(DETAIL, id), Map.of("name", "Inactive administration", "version", 1), admin, 200);
        expect(patch(STATUS, id), change("ACTIVE", 2), admin, 200);
        expect(get(DETAIL, id), null, viewer, 200);
        expect(patch(STATUS, id), change("INACTIVE", 3), admin, 200);
        expect(put(ASSIGNMENT, viewerId), Map.of("warehouseIds", List.of()), admin, 200);
        expect(patch(STATUS, id), change("ACTIVE", 4), admin, 200);
        expect(get(DETAIL, id), null, viewer, 404);
        assertThat(jdbc.queryForList("""
                select action from audit_logs where entity_type='WAREHOUSE' and entity_id=? order by id
                """, String.class, "" + id)).containsExactly("WAREHOUSE_CREATED", "WAREHOUSE_DEACTIVATED",
                "WAREHOUSE_UPDATED", "WAREHOUSE_ACTIVATED", "WAREHOUSE_DEACTIVATED", "WAREHOUSE_ACTIVATED");
    }

    @Test
    void blocksStockReservationsAndEveryOpenDocumentButPreservesHistory() throws Exception {
        long id = create("DEPENDENCIES");
        long other = create("SOURCE");
        long location = jdbc.queryForObject("insert into locations(warehouse_id,code,name) values (?,?,?) returning id",
                Long.class, id, code, code);
        long unit = jdbc.queryForObject("insert into units(code,name) values (?,?) returning id", Long.class, code, code);
        long product = jdbc.queryForObject("insert into products(sku,name,base_unit_id) values (?,?,?) returning id",
                Long.class, code, code, unit);
        long balance = jdbc.queryForObject("""
                insert into stock_balances(warehouse_id,location_id,product_id,quantity_on_hand) values (?,?,?,1)
                returning id
                """, Long.class, id, location, product);
        expect(patch(STATUS, id), change("INACTIVE", 0), admin, 409);
        jdbc.update("update stock_balances set quantity_on_hand=0 where id=?", balance);
        long customer = jdbc.queryForObject("insert into customers(code,name) values (?,?) returning id", Long.class, code, code);
        long salesOrder = jdbc.queryForObject("insert into sales_orders(code,customer_id) values (?,?) returning id", Long.class, code, customer);
        long line = jdbc.queryForObject("""
                insert into sales_order_items(sales_order_id,product_id,quantity,unit_price) values (?,?,1,0)
                returning id
                """, Long.class, salesOrder, product);
        long reservation = jdbc.queryForObject("""
                insert into stock_reservations(stock_balance_id,sales_order_item_id,product_id,quantity,expires_at)
                values (?,?,?,1,now()-interval '1 day') returning id
                """, Long.class, balance, line, product);
        expect(patch(STATUS, id), change("INACTIVE", 0), admin, 409);
        jdbc.update("update stock_reservations set status='RELEASED' where id=?", reservation);

        long supplier = jdbc.queryForObject("insert into suppliers(code,name) values (?,?) returning id", Long.class, code, code);
        long receipt = jdbc.queryForObject("insert into goods_receipts(code,warehouse_id,supplier_id) values (?,?,?) returning id",
                Long.class, code, id, supplier);
        expect(patch(STATUS, id), change("INACTIVE", 0), admin, 409);
        jdbc.update("update goods_receipts set status='CANCELLED' where id=?", receipt);
        long issue = jdbc.queryForObject("insert into goods_issues(code,warehouse_id) values (?,?) returning id",
                Long.class, code, id);
        expect(patch(STATUS, id), change("INACTIVE", 0), admin, 409);
        jdbc.update("update goods_issues set status='CANCELLED' where id=?", issue);
        long adjustment = jdbc.queryForObject("insert into stock_adjustments(code,warehouse_id,reason) values (?,?,'Verification') returning id",
                Long.class, code, id);
        expect(patch(STATUS, id), change("INACTIVE", 0), admin, 409);
        jdbc.update("update stock_adjustments set status='CANCELLED' where id=?", adjustment);
        long transfer = jdbc.queryForObject("""
                insert into stock_transfers(code,source_warehouse_id,destination_warehouse_id) values (?,?,?) returning id
                """, Long.class, code, other, id);
        expect(patch(STATUS, id), change("INACTIVE", 0), admin, 409);
        expect(patch(STATUS, other), change("INACTIVE", 0), admin, 409);
        jdbc.update("update stock_transfers set status='CANCELLED' where id=?", transfer);
        jdbc.update("""
                insert into stock_movements(movement_type,product_id,warehouse_id,location_id,quantity,unit_cost,
                  ref_type,ref_id,ref_line_id,posting_key,created_by)
                values ('RECEIPT',?,?,?,1,0,'GOODS_RECEIPT',?,1,?,?)
                """, product, id, location, receipt, code, actorId);

        expect(patch(STATUS, id), change("INACTIVE", 0), admin, 200);
        assertThat(jdbc.queryForObject("select status from locations where id=?", String.class, location)).isEqualTo("ACTIVE");
        assertThat(jdbc.queryForObject("select count(*) from stock_movements where warehouse_id=?", Integer.class, id)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from stock_balances where id=?", Integer.class, balance)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from stock_reservations where id=?", Integer.class, reservation)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from goods_receipts where id=? and status='CANCELLED'",
                Integer.class, receipt)).isEqualTo(1);
        assertThat(jdbc.queryForList("select action from audit_logs where entity_type='WAREHOUSE' and entity_id=? order by id",
                String.class, "" + id)).containsExactly("WAREHOUSE_CREATED", "WAREHOUSE_DEACTIVATED");
    }

    @Test
    void translatesDuplicateAndStaleWritesUnderConcurrency() throws Exception {
        var body = Map.of("code", code, "name", "Concurrent");
        assertThat(race(() -> status(post(WAREHOUSES), body, admin),
                () -> status(post(WAREHOUSES), Map.of("code", code.toLowerCase(Locale.ROOT), "name", "Other"), admin)))
                .containsExactlyInAnyOrder(201, 409);
        long id = jdbc.queryForObject("select id from warehouses where code=?", Long.class, code);
        assertThat(race(() -> status(put(DETAIL, id), Map.of("name", "Left", "version", 0), admin),
                () -> status(put(DETAIL, id), Map.of("name", "Right", "version", 0), admin)))
                .containsExactlyInAnyOrder(200, 409);
        assertThat(race(() -> status(patch(STATUS, id), change("INACTIVE", 1), admin),
                () -> status(patch(STATUS, id), change("INACTIVE", 1), admin)))
                .containsExactlyInAnyOrder(200, 409);
        assertThat(jdbc.queryForObject("select version from warehouses where id=?", Long.class, id)).isEqualTo(2);
    }

    @Test
    void serializesAssignmentAdmissionWithWarehouseDeactivation() throws Exception {
        long id = create("ASSIGNMENT-RACE");
        long viewerId = account("VIEWER");
        var outcomes = race(() -> status(put(ASSIGNMENT, viewerId), Map.of("warehouseIds", List.of(id)), admin),
                () -> status(patch(STATUS, id), change("INACTIVE", 0), admin));
        assertThat(outcomes).isIn(List.of(200, 200), List.of(404, 200));
        assertThat(jdbc.queryForObject("select count(*) from user_warehouse_access where user_id=? and warehouse_id=?",
                Integer.class, viewerId, id)).isEqualTo(outcomes.getFirst() == 200 ? 1 : 0);
        expect(get(DETAIL, id), null, login(viewerId), 404);
    }

    @Test
    void rollsBackWarehouseAndAuditTogether() {
        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                new SessionPrincipal(actorId, UUID.randomUUID(), 0), null, List.of(
                        new SimpleGrantedAuthority("WAREHOUSE_MANAGE"),
                        new SimpleGrantedAuthority("WAREHOUSE_ACCESS_GLOBAL"))));
        SecurityContextHolder.setContext(context);
        var id = new long[1];
        try {
            assertThatThrownBy(() -> transactions.executeWithoutResult(state -> {
                id[0] = warehouses.create(new CreateWarehouse(code, "Rollback", null)).id();
                throw new IllegalStateException("rollback");
            })).isInstanceOf(IllegalStateException.class).hasMessage("rollback");
        } finally {
            SecurityContextHolder.clearContext();
        }
        assertThat(id[0]).isPositive();
        assertThat(jdbc.queryForObject("select count(*) from warehouses where id=?", Integer.class, id[0])).isZero();
        assertThat(jdbc.queryForObject("select count(*) from audit_logs where entity_type='WAREHOUSE' and entity_id=?",
                Integer.class, "" + id[0])).isZero();
    }

    private long create(String suffix) throws Exception {
        return expect(post(WAREHOUSES), Map.of("code", code + "-" + suffix, "name", suffix), admin, 201).path("id").asLong();
    }

    private static Map<String, Object> change(String status, int version) {
        return Map.of("status", status, "version", version);
    }

    private long account(String role) {
        long id = jdbc.queryForObject("insert into users(username,password_hash) values (?,?) returning id", Long.class,
                UUID.randomUUID().toString(), passwords.encode(PASSWORD));
        if (role != null) {
            jdbc.update("insert into user_roles(user_id,role_id) select ?,id from roles where code=?", id, role);
        }
        return id;
    }

    private String login(long id) throws Exception {
        String username = jdbc.queryForObject("select username from users where id=?", String.class, id);
        return expect(post(API + "auth/login").with(request -> {
            request.setRemoteAddr("192.0.2." + id % 250);
            return request;
        }), Map.of("username", username, "password", PASSWORD), null, 200).path("accessToken").asText();
    }

    private JsonNode expect(MockHttpServletRequestBuilder request, Object body, String token, int expected) throws Exception {
        var response = mvc.perform(prepare(request, body, token)).andReturn().getResponse();
        assertThat(response.getStatus()).isEqualTo(expected);
        return json.readTree(response.getContentAsString()).path("data");
    }

    private int status(MockHttpServletRequestBuilder request, Object body, String token) throws Exception {
        return mvc.perform(prepare(request, body, token)).andReturn().getResponse().getStatus();
    }

    private MockHttpServletRequestBuilder prepare(MockHttpServletRequestBuilder request, Object body, String token) {
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        if (body != null) {
            request.contentType("application/json").content(json.writeValueAsString(body));
        }
        return request;
    }

    private List<Integer> race(Callable<Integer> first, Callable<Integer> second) throws Exception {
        var start = new CyclicBarrier(2);
        try (var workers = Executors.newFixedThreadPool(2)) {
            var left = workers.submit(() -> { start.await(5, TimeUnit.SECONDS); return first.call(); });
            var right = workers.submit(() -> { start.await(5, TimeUnit.SECONDS); return second.call(); });
            return List.of(left.get(15, TimeUnit.SECONDS), right.get(15, TimeUnit.SECONDS));
        }
    }
}
