package com.nguyentandung.stockflow.wms;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

import java.util.List;
import com.nguyentandung.stockflow.wms.auth.application.AuthorizationGrants;
import com.nguyentandung.stockflow.wms.auth.application.SessionPrincipal;
import com.nguyentandung.stockflow.wms.warehouse.application.LocationService;
import com.nguyentandung.stockflow.wms.warehouse.application.WarehouseModels.ChangeStatus;
import com.nguyentandung.stockflow.wms.warehouse.application.WarehouseService;
import java.math.BigDecimal;
import java.util.concurrent.Future;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest(properties = "spring.application.name=stockflow-warehouse-lifecycle-tests")
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class WarehouseLifecycleConcurrencyTests {
    private static final String API = "/api/v1/";
    private static final String WAREHOUSES = API + "warehouses";
    private static final String DETAIL = WAREHOUSES + "/{id}";
    private static final String STATUS = DETAIL + "/status";
    private static final String PASSWORD = "warehouse-test-fixture";
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired JsonMapper json;
    @Autowired PasswordEncoder passwords;
    @Autowired WarehouseService warehouses;
    @Autowired LocationService locations;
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
    void locationUpdateRechecksParentAfterDeactivationAndActivationLockWaits() throws Exception {
        long warehouse = create("RACE");
        long location = location(warehouse, "RACE");
        String path = collection(warehouse) + "/" + location;

        assertThat(editWhileParentChanges(warehouse, path, "INACTIVE", 0, "Denied")).isEqualTo(409);
        assertThat(jdbc.queryForObject("select version from locations where id=?", Long.class, location)).isZero();
        assertThat(locationActions(location)).containsExactly("LOCATION_CREATED");

        assertThat(editWhileParentChanges(warehouse, path, "ACTIVE", 1, "Permitted")).isEqualTo(200);
        var updated = expect(get(path), null, admin, 200);
        assertThat(updated.path("name").asText()).isEqualTo("Permitted");
        assertThat(updated.path("version").asLong()).isEqualTo(1);
        assertThat(locationActions(location)).containsExactly("LOCATION_CREATED", "LOCATION_UPDATED");
    }

    @Test
    void dependenciesBlockOnlyTheirOwnLocationAndWarehouse() throws Exception {
        long a = create("A"), b = create("B");
        long occupied = location(a, "OCCUPIED"), empty = location(a, "EMPTY"), other = location(b, "OTHER");
        long unit = jdbc.queryForObject("insert into units(code,name) values (?,?) returning id", Long.class, code, code);
        long product = jdbc.queryForObject("insert into products(sku,name,base_unit_id) values (?,?,?) returning id",
                Long.class, code, code, unit);
        long balance = jdbc.queryForObject("""
                insert into stock_balances(warehouse_id,location_id,product_id,quantity_on_hand)
                values (?,?,?,3) returning id
                """, Long.class, a, occupied, product);
        long supplier = jdbc.queryForObject("insert into suppliers(code,name) values (?,?) returning id",
                Long.class, code, code);
        long receipt = jdbc.queryForObject("""
                insert into goods_receipts(code,warehouse_id,supplier_id) values (?,?,?) returning id
                """, Long.class, code, a, supplier);

        expect(patch(locationStatus(a, occupied)), change("INACTIVE", 0), admin, 409);
        expect(patch(STATUS, a), change("INACTIVE", 0), admin, 409);
        expect(patch(locationStatus(a, empty)), change("INACTIVE", 0), admin, 200);
        expect(patch(locationStatus(b, other)), change("INACTIVE", 0), admin, 200);
        expect(patch(STATUS, b), change("INACTIVE", 0), admin, 200);
        assertThat(jdbc.queryForObject("select quantity_on_hand from stock_balances where id=?", BigDecimal.class,
                balance)).isEqualByComparingTo("3");
        assertThat(jdbc.queryForObject("select status from goods_receipts where id=?", String.class, receipt))
                .isEqualTo("DRAFT");

        jdbc.update("update stock_balances set quantity_on_hand=0 where id=?", balance);
        expect(patch(locationStatus(a, occupied)), change("INACTIVE", 0), admin, 200);
        expect(patch(STATUS, a), change("INACTIVE", 0), admin, 409);
        jdbc.update("update goods_receipts set status='CANCELLED' where id=?", receipt);
        expect(patch(STATUS, a), change("INACTIVE", 0), admin, 200);
        assertThat(locationActions(occupied)).containsExactly("LOCATION_CREATED", "LOCATION_DEACTIVATED");
        assertThat(jdbc.queryForList("""
                select action from audit_logs where entity_type='WAREHOUSE' and entity_id=? order by id
                """, String.class, "" + a)).containsExactly("WAREHOUSE_CREATED", "WAREHOUSE_DEACTIVATED");
        assertThat(jdbc.queryForObject("select count(*) from stock_balances where id=?", Integer.class, balance))
                .isEqualTo(1);
    }

    @Test
    void rolledBackLifecycleTransitionsLeaveStatusesVersionsAndAuditsIntact() throws Exception {
        long warehouse = create("ROLLBACK");
        long location = location(warehouse, "ROLLBACK");
        var context = adminContext();
        SecurityContextHolder.setContext(context);
        try {
            assertThatThrownBy(() -> transactions.executeWithoutResult(transaction -> {
                var request = new ChangeStatus("INACTIVE", BigDecimal.ZERO);
                assertThat(locations.changeStatus(warehouse, location, request).version()).isEqualTo(1);
                assertThat(warehouses.changeStatus(warehouse, request).version()).isEqualTo(1);
                throw new IllegalStateException("rollback lifecycle");
            })).isInstanceOf(IllegalStateException.class).hasMessage("rollback lifecycle");
        } finally {
            SecurityContextHolder.clearContext();
        }

        for (String path : List.of(WAREHOUSES + "/" + warehouse, collection(warehouse) + "/" + location)) {
            var row = expect(get(path), null, admin, 200);
            assertThat(row.path("status").asText()).isEqualTo("ACTIVE");
            assertThat(row.path("version").asLong()).isZero();
        }
        assertThat(locationActions(location)).containsExactly("LOCATION_CREATED");
        assertThat(jdbc.queryForList("""
                select action from audit_logs where entity_type='WAREHOUSE' and entity_id=? order by id
                """, String.class, "" + warehouse)).containsExactly("WAREHOUSE_CREATED");
    }

    private int editWhileParentChanges(long warehouse, String path, String state, long version, String name)
            throws Exception {
        try (var executor = Executors.newSingleThreadExecutor()) {
            SecurityContextHolder.setContext(adminContext());
            Future<Integer> pending;
            try {
                pending = transactions.execute(transaction -> {
                    warehouses.changeStatus(warehouse, new ChangeStatus(state, BigDecimal.valueOf(version)));
                    var result = executor.submit(() -> status(put(path), Map.of("name", name, "version", 0), admin));
                    long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(8);
                    while (System.nanoTime() < deadline) {
                        jdbc.execute("select pg_stat_clear_snapshot()");
                        if (Boolean.TRUE.equals(jdbc.queryForObject("""
                                select exists(select 1 from pg_stat_activity where pg_backend_pid()=any(pg_blocking_pids(pid))
                                  and lower(query) like '%warehouses%for update%')
                                """, Boolean.class))) {
                            return result;
                        }
                        java.util.concurrent.locks.LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(20));
                    }
                    throw new AssertionError("Location write did not wait for the parent row lock");
                });
            } finally {
                SecurityContextHolder.clearContext();
            }
            return pending.get(10, TimeUnit.SECONDS);
        }
    }

    private org.springframework.security.core.context.SecurityContext adminContext() {
        var grants = List.of("WAREHOUSE_MANAGE", "LOCATION_MANAGE", "WAREHOUSE_ACCESS_GLOBAL");
        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                new SessionPrincipal(actorId, UUID.randomUUID(), 0, new AuthorizationGrants(List.of("ADMIN"), grants)),
                null, grants.stream().map(SimpleGrantedAuthority::new).toList()));
        return context;
    }

    private long location(long warehouse, String locationCode) throws Exception {
        return expect(post(collection(warehouse)), Map.of("code", locationCode, "name", "Fixture location"), admin, 201)
                .path("id").asLong();
    }

    private static String collection(long warehouse) {
        return WAREHOUSES + "/" + warehouse + "/locations";
    }

    private static String locationStatus(long warehouse, long location) {
        return collection(warehouse) + "/" + location + "/status";
    }

    private List<String> locationActions(long id) {
        return jdbc.queryForList("select action from audit_logs where entity_type='LOCATION' and entity_id=? order by id",
                String.class, "" + id);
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

}
