package com.nguyentandung.stockflow.wms;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

import com.nguyentandung.stockflow.wms.auth.application.SessionPrincipal;
import com.nguyentandung.stockflow.wms.catalog.application.CustomerService;
import com.nguyentandung.stockflow.wms.catalog.application.PartnerModels.CreatePartner;
import com.nguyentandung.stockflow.wms.catalog.application.SupplierService;
import java.util.HashMap;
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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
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

@SpringBootTest(properties = "spring.application.name=stockflow-partner-tests")
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class PartnerIntegrationTests {
    private static final String API = "/api/v1/";
    private static final String PASSWORD = "partner-test-fixture";
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired JsonMapper json;
    @Autowired PasswordEncoder passwords;
    @Autowired SupplierService suppliers;
    @Autowired CustomerService customers;
    @Autowired TransactionTemplate transactions;

    private String code;
    private String admin;
    private long actorId;

    @BeforeEach
    void setUp() throws Exception {
        code = "P-" + UUID.randomUUID().toString().substring(0, 12).toUpperCase(Locale.ROOT);
        actorId = account("ADMIN");
        admin = login(actorId);
    }

    @ParameterizedTest
    @ValueSource(strings = {"suppliers", "customers"})
    void managesPartnersAndValidatesContacts(String table) throws Exception {
        String path = API + table;
        String phone = table.equals("suppliers") ? "090 000 1234" : "+84 (90) 000 1234";
        var contact = Map.of("code", " " + code.toLowerCase(Locale.ROOT) + " ", "name", " First %_ ",
                "email", " contact@example.test ", "phone", " " + phone + " ", "address", " Main\nFloor 2 ");
        var row = expect(post(path), contact, admin, 201);
        long id = row.path("id").asLong();
        assertThat(row.path("code").asText()).isEqualTo(code);
        assertThat(row.path("email").asText()).isEqualTo("contact@example.test");
        assertThat(row.path("phone").asText()).isEqualTo(phone);
        assertThat(row.path("address").asText()).isEqualTo("Main\nFloor 2");
        assertThat(row.path("version").asLong()).isZero();
        assertThat(expect(get(path + "/{id}", id), null, admin, 200).path("id").asLong()).isEqualTo(id);
        var second = expect(post(path), Map.of("code", code + "-B", "name", "First %_", "email", " "),
                admin, 201);
        assertThat(second.path("email").isNull()).isTrue();
        assertThat(second.path("phone").isNull()).isTrue();
        assertThat(second.path("address").isNull()).isTrue();
        assertThat(expect(get(path).param("search", "%_").param("sort", "name,asc")
                .param("page", "1").param("size", "1"), null, admin, 200)
                .path("content").get(0).path("id").asLong()).isEqualTo(second.path("id").asLong());
        for (String search : List.of(code.toLowerCase(Locale.ROOT), "CONTACT@EXAMPLE", phone)) {
            assertThat(expect(get(path).param("search", search), null, admin, 200)
                    .path("content").get(0).path("id").asLong()).isEqualTo(id);
        }
        expect(post(path), contact, admin, 409);
        for (var invalid : List.of(Map.of("code", "bad code"), Map.of("code", "A".repeat(61)),
                Map.of("name", " "), Map.of("name", "A".repeat(201)), Map.of("email", "bad"),
                Map.of("phone", "A".repeat(41)), Map.of("phone", "a\t0"),
                Map.of("address", "A".repeat(2001)), Map.of("unknown", "unsupported"))) {
            var candidate = new HashMap<>(Map.of("code", code + "-INVALID", "name", "Valid"));
            candidate.putAll(invalid);
            expect(post(path), candidate, admin, 400);
        }
        expect(get(path).param("sort", "email,asc"), null, admin, 400);
        expect(get(path).param("size", "101"), null, admin, 400);
        expect(get(path).param("search", "a", "b"), null, admin, 400);
        expect(get(path).param("unsupported", "1"), null, admin, 400);
        expect(put(path + "/{id}", id), Map.of("name", "New", "code", "NEW", "version", 0), admin, 400);

        var edited = expect(put(path + "/{id}", id), Map.of("name", "New", "version", 0), admin, 200);
        assertThat(edited.path("phone").isNull()).isTrue();
        assertThat(edited.path("version").asLong()).isEqualTo(1);
        expect(put(path + "/{id}", id), Map.of("name", "Stale", "version", 0), admin, 409);
        expect(patch(path + "/{id}/status", id), Map.of("status", "INACTIVE", "version", 1), admin, 200);
        assertThat(expect(get(path).param("search", code), null, admin, 200).path("totalElements").asInt())
                .isEqualTo(1);
        assertThat(expect(get(path).param("search", code).param("status", "ALL"), null, admin, 200)
                .path("totalElements").asInt()).isEqualTo(2);
        assertThat(expect(get(path + "/{id}", id), null, admin, 200).path("status").asText()).isEqualTo("INACTIVE");
        expect(post(path), contact, admin, 409);
        expect(patch(path + "/{id}/status", id), Map.of("status", "ACTIVE", "version", 2), admin, 200);

        var audits = jdbc.queryForList("""
                select action, actor_id, before_values::text as before, after_values::text as after
                from audit_logs where entity_type=? and entity_id=? order by id
                """, table.substring(0, table.length() - 1).toUpperCase(Locale.ROOT), "" + id);
        assertThat(audits).hasSize(4).allSatisfy(audit -> {
            assertThat(audit.get("actor_id")).isEqualTo(actorId);
            assertThat(audit.get("before").toString() + audit.get("after"))
                    .doesNotContain("contact@example.test", phone, "Floor 2");
        });
        assertThat(audits.get(1).get("after").toString()).contains("changedFields", "\"email\"", "\"phone\"", "\"address\"");
    }

    @ParameterizedTest
    @ValueSource(strings = {"suppliers", "customers"})
    void serializesCompetingWritesAndReservesLegacyCodes(String table) throws Exception {
        String path = API + table;
        var body = Map.of("code", code, "name", "Concurrent");
        assertThat(race(() -> status(post(path), body, admin),
                () -> status(post(path), Map.of("code", code.toLowerCase(Locale.ROOT), "name", "Other"), admin)))
                .containsExactlyInAnyOrder(201, 409);
        long id = jdbc.queryForObject("select id from " + table + " where code=?", Long.class, code);
        assertThat(race(() -> status(put(path + "/{id}", id), Map.of("name", "Left", "version", 0), admin),
                () -> status(put(path + "/{id}", id), Map.of("name", "Right", "version", 0), admin)))
                .containsExactlyInAnyOrder(200, 409);
        assertThat(race(() -> status(patch(path + "/{id}/status", id), Map.of("status", "INACTIVE", "version", 1), admin),
                () -> status(patch(path + "/{id}/status", id), Map.of("status", "INACTIVE", "version", 1), admin)))
                .containsExactlyInAnyOrder(200, 409);
        assertThat(jdbc.queryForObject("select version from " + table + " where id=?", Long.class, id)).isEqualTo(2);
        jdbc.update("insert into " + table + "(code,name,deleted_at) values (?, 'Legacy', now())",
                " " + code.toLowerCase(Locale.ROOT) + "-legacy ");
        expect(post(path), Map.of("code", code + "-LEGACY", "name", "New"), admin, 409);
    }

    @Test
    void keepsIndependentNamespacesAndBothSetsOfDocumentReferences() throws Exception {
        long supplier = expect(post(API + "suppliers"), Map.of("code", code, "name", "Supplier"), admin, 201)
                .path("id").asLong();
        long customer = expect(post(API + "customers"), Map.of("code", code, "name", "Customer"), admin, 201)
                .path("id").asLong();
        long warehouse = jdbc.queryForObject("insert into warehouses(code,name) values (?,?) returning id",
                Long.class, code, code);
        long purchase = jdbc.queryForObject("insert into purchase_orders(code,supplier_id) values (?,?) returning id",
                Long.class, code, supplier);
        long sale = jdbc.queryForObject("insert into sales_orders(code,customer_id) values (?,?) returning id",
                Long.class, code, customer);
        jdbc.update("insert into goods_receipts(code,warehouse_id,supplier_id,purchase_order_id) values (?,?,?,?)",
                code, warehouse, supplier, purchase);
        jdbc.update("insert into goods_issues(code,warehouse_id,customer_id,sales_order_id) values (?,?,?,?)",
                code, warehouse, customer, sale);
        expect(patch(API + "suppliers/{id}/status", supplier), Map.of("status", "INACTIVE", "version", 0), admin, 200);
        expect(patch(API + "customers/{id}/status", customer), Map.of("status", "INACTIVE", "version", 0), admin, 200);
        assertThat(jdbc.queryForObject("select count(*) from goods_receipts g join purchase_orders p "
                + "on p.id=g.purchase_order_id where g.supplier_id=? and p.supplier_id=? and g.code=? and p.code=?",
                Integer.class, supplier, supplier, code, code)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from goods_issues g join sales_orders s "
                + "on s.id=g.sales_order_id where g.customer_id=? and s.customer_id=? and g.code=? and s.code=?",
                Integer.class, customer, customer, code, code)).isEqualTo(1);
        expect(delete(API + "suppliers/{id}", supplier), null, admin, 405);
        expect(delete(API + "customers/{id}", customer), null, admin, 405);
    }

    @Test
    void separatesPermissionsAndImmediatelyAppliesRevocation() throws Exception {
        var body = Map.of("code", code, "name", "Dedicated");
        expect(get(API + "suppliers"), null, null, 401);
        String reader = login(account("ACCOUNTANT"));
        expect(get(API + "suppliers"), null, reader, 200);
        expect(get(API + "customers"), null, reader, 200);
        expect(post(API + "suppliers"), body, reader, 403);
        expect(post(API + "customers"), body, reader, 403);
        for (String type : List.of("supplier", "customer")) {
            long user = account(null);
            long role = jdbc.queryForObject("insert into roles(code,name) values (?,?) returning id", Long.class,
                    code + "-" + type, type);
            jdbc.update("insert into user_roles(user_id,role_id) values (?,?)", user, role);
            jdbc.update("insert into role_permissions(role_id,permission_id) select ?,id from permissions where code=?",
                    role, type.toUpperCase(Locale.ROOT) + "_MANAGE");
            String token = login(user);
            String own = API + type + "s";
            String opposite = API + (type.equals("supplier") ? "customers" : "suppliers");
            long id = expect(post(own), body, token, 201).path("id").asLong();
            expect(post(opposite), body, token, 403);
            expect(patch(own + "/{id}/status", id), Map.of("status", "INACTIVE", "version", 0), reader, 403);
            jdbc.update("delete from role_permissions where role_id=?", role);
            expect(patch(own + "/{id}/status", id), Map.of("status", "INACTIVE", "version", 0), token, 403);
        }
    }

    @Test
    void rollsBackPartnerRowsAndAuditsTogether() {
        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                new SessionPrincipal(actorId, UUID.randomUUID(), 0), null, List.of(
                        new SimpleGrantedAuthority("SUPPLIER_MANAGE"), new SimpleGrantedAuthority("CUSTOMER_MANAGE"))));
        SecurityContextHolder.setContext(context);
        var ids = new long[2];
        try {
            assertThatThrownBy(() -> transactions.executeWithoutResult(state -> {
                var request = new CreatePartner(code, "Rollback", null, null, null);
                ids[0] = suppliers.create(request).id();
                ids[1] = customers.create(request).id();
                throw new IllegalStateException("rollback");
            })).isInstanceOf(IllegalStateException.class).hasMessage("rollback");
        } finally {
            SecurityContextHolder.clearContext();
        }
        assertThat(ids[0]).isPositive();
        assertThat(ids[1]).isPositive();
        assertThat(jdbc.queryForObject("select count(*) from suppliers where id=?", Integer.class, ids[0])).isZero();
        assertThat(jdbc.queryForObject("select count(*) from customers where id=?", Integer.class, ids[1])).isZero();
        assertThat(jdbc.queryForObject("""
                select count(*) from audit_logs where (entity_type='SUPPLIER' and entity_id=?)
                  or (entity_type='CUSTOMER' and entity_id=?)
                """, Integer.class, "" + ids[0], "" + ids[1])).isZero();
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
