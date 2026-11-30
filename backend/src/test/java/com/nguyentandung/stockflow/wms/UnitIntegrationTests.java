package com.nguyentandung.stockflow.wms;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.math.BigDecimal;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import com.nguyentandung.stockflow.wms.auth.application.SessionPrincipal;
import com.nguyentandung.stockflow.wms.catalog.application.UnitModels.CreateUnit;
import com.nguyentandung.stockflow.wms.catalog.application.UnitService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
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

@SpringBootTest(properties = "spring.application.name=stockflow-unit-tests")
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class UnitIntegrationTests {
    private static final String UNITS = "/api/v1/units";
    private static final String CONVERSIONS = "/api/v1/unit-conversions";
    private static final String PASSWORD = "unit-test-fixture";

    @Autowired MockMvc mvc;
    @Autowired JsonMapper json;
    @Autowired JdbcTemplate jdbc;
    @Autowired PasswordEncoder passwords;
    @Autowired UnitService units;
    @Autowired TransactionTemplate transactions;

    private String prefix;
    private long actorId;
    private String admin;

    @BeforeEach
    void authenticate() throws Exception {
        prefix = "UNIT-" + UUID.randomUUID().toString().substring(0, 10).toUpperCase(Locale.ROOT);
        actorId = account("ADMIN");
        admin = login(actorId);
    }

    @Test
    void managesUnitsWithNormalizedCodesAndStableSearch() throws Exception {
        long first = createUnit(" " + prefix.toLowerCase(Locale.ROOT) + "-A ", "Name %_");
        long second = createUnit(prefix + "-B", "Name %_");
        mvc.perform(bearer(get(UNITS + "/{id}", first), admin)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.code").value(prefix + "-A"))
                .andExpect(jsonPath("$.data.version").value(0));
        var listed = perform(get(UNITS).param("search", "%_").param("sort", "name,asc")
                .param("page", "1").param("size", "1"), null, admin, 200);
        assertThat(listed.path("totalElements").asLong()).isEqualTo(2);
        assertThat(listed.path("content").get(0).path("id").asLong()).isEqualTo(second);
        assertThat(submit(post(UNITS), Map.of("code", prefix + "-A", "name", "Duplicate"), admin)).isEqualTo(409);
        assertThat(submit(post(UNITS), Map.of("code", "Bad/code", "name", "Name"), admin)).isEqualTo(400);
        assertThat(submit(post(UNITS), Map.of("code", prefix + "-NEW", "name", " "), admin)).isEqualTo(400);
        assertThat(submit(put(UNITS + "/{id}", first), Map.of("name", "Renamed", "version", 0), admin)).isEqualTo(200);
        assertThat(submit(put(UNITS + "/{id}", first), Map.of("name", "Stale", "version", 0), admin)).isEqualTo(409);
        assertThat(submit(put(UNITS + "/{id}", first), Map.of("name", "Overpost", "version", 1, "code", "NEW"),
                admin)).isEqualTo(400);
        assertThat(setStatus(UNITS, first, "INACTIVE", 1)).isEqualTo(200);
        assertThat(perform(get(UNITS).param("status", "INACTIVE").param("search", prefix), null, admin, 200)
                .path("totalElements").asLong()).isEqualTo(1);
        assertThat(setStatus(UNITS, first, "ACTIVE", 2)).isEqualTo(200);
        assertThat(events("UNIT", first)).containsExactly("UNIT_CREATED", "UNIT_UPDATED", "UNIT_DEACTIVATED",
                "UNIT_ACTIVATED");
    }

    @Test
    void previewsGlobalConversionsInBothDirectionsAndRetiresThem() throws Exception {
        long kg = insertUnit("KG");
        long g = insertUnit("G");
        long id = perform(post(CONVERSIONS), definition(kg, g, null, "1000"), admin, 201).path("id").asLong();
        var forward = preview(kg, g, null, "1.234567", 200);
        assertThat(forward.path("targetQuantity").decimalValue()).isEqualByComparingTo("1234.567");
        assertThat(forward.path("conversionId").asLong()).isEqualTo(id);
        assertThat(forward.path("direction").asText()).isEqualTo("DIRECT");
        assertThat(preview(g, kg, null, "1234.567", 200).path("targetQuantity").decimalValue())
                .isEqualByComparingTo("1.234567");
        assertThat(preview(g, kg, null, "1234.567", 200).path("direction").asText()).isEqualTo("RECIPROCAL");
        assertThat(preview(g, g, null, "0.01", 200).path("direction").asText()).isEqualTo("IDENTITY");
        perform(get(CONVERSIONS + "/{id}", id), null, admin, 200);
        assertThat(perform(get(CONVERSIONS).param("scope", "GLOBAL").param("fromUnitId", "" + kg)
                .param("sort", "toUnitId,desc"), null, admin, 200).path("totalElements").asLong()).isEqualTo(1);
        assertThat(submit(post(CONVERSIONS), definition(g, kg, null, "0.001"), admin)).isEqualTo(409);
        assertThatThrownBy(() -> jdbc.update("""
                insert into unit_conversions(from_unit_id,to_unit_id,factor) values (?,?,0.001)
                """, g, kg)).isInstanceOf(DataIntegrityViolationException.class);
        assertThat(setStatus(UNITS, kg, "INACTIVE", 0)).isEqualTo(409);
        assertThat(setStatus(CONVERSIONS, id, "INACTIVE", 0)).isEqualTo(200);
        preview(kg, g, null, "1", 422);
        assertThat(submit(post(CONVERSIONS), definition(g, kg, null, "0.001"), admin)).isEqualTo(409);
        assertThat(setStatus(UNITS, kg, "INACTIVE", 0)).isEqualTo(200);
        assertThat(setStatus(CONVERSIONS, id, "ACTIVE", 1)).isEqualTo(422);
        assertThat(setStatus(UNITS, kg, "ACTIVE", 1)).isEqualTo(200);
        assertThat(setStatus(CONVERSIONS, id, "ACTIVE", 1)).isEqualTo(200);
        assertThat(events("UNIT_CONVERSION", id)).containsExactly("UNIT_CONVERSION_CREATED",
                "UNIT_CONVERSION_RETIRED", "UNIT_CONVERSION_ACTIVATED");
    }

    @Test
    void usesProductScopeBeforeGlobalAndNeverFallsBackFromRetirement() throws Exception {
        long liter = insertUnit("L");
        long milliliter = insertUnit("ML");
        long carton = insertUnit(prefix + "-CT");
        long a = product(liter, "A");
        long b = product(liter, "B");
        perform(post(CONVERSIONS), definition(liter, milliliter, null, "1000"), admin, 201);
        assertThat(preview(liter, milliliter, a, "1", 200).path("definitionProductId").isNull()).isTrue();
        long specific = perform(post(CONVERSIONS), definition(milliliter, liter, a, "0.002"), admin, 201)
                .path("id").asLong();
        assertThat(preview(liter, milliliter, a, "1", 200).path("targetQuantity").decimalValue())
                .isEqualByComparingTo("500");
        assertThat(preview(liter, milliliter, b, "1", 200).path("targetQuantity").decimalValue())
                .isEqualByComparingTo("1000");
        assertThat(setStatus(CONVERSIONS, specific, "INACTIVE", 0)).isEqualTo(200);
        preview(liter, milliliter, a, "1", 422);
        perform(post(CONVERSIONS), definition(carton, liter, a, "24"), admin, 201);
        perform(post(CONVERSIONS), definition(carton, liter, b, "30"), admin, 201);
        assertThat(preview(carton, liter, a, "1", 200).path("targetQuantity").decimalValue())
                .isEqualByComparingTo("24");
        assertThat(preview(carton, liter, b, "1", 200).path("targetQuantity").decimalValue())
                .isEqualByComparingTo("30");
        assertThat(submit(post(CONVERSIONS), definition(carton, milliliter, b, "4"), admin)).isEqualTo(422);
        assertThat(submit(post(CONVERSIONS), definition(carton, liter, Long.MAX_VALUE, "4"), admin)).isEqualTo(404);
        jdbc.update("update products set status='INACTIVE' where id=?", b);
        preview(carton, liter, b, "1", 422);
    }

    @Test
    void rejectsInvalidInputsAndProtectsActiveProductBaseUnit() throws Exception {
        long first = insertUnit(prefix + "-FIRST");
        long second = insertUnit(prefix + "-SECOND");
        long product = product(first, "A");
        assertThat(setStatus(UNITS, first, "INACTIVE", 0)).isEqualTo(409);
        assertThat(submit(post(CONVERSIONS), definition(first, second, null, "5"), admin)).isEqualTo(422);
        assertThat(submit(post(CONVERSIONS), definition(first, first, product, "5"), admin)).isEqualTo(422);
        assertThat(submit(post(CONVERSIONS), definition(first, Long.MAX_VALUE, product, "5"), admin)).isEqualTo(404);
        for (String factor : List.of("0", "-1", "0.0000000000001", "1000000000000")) {
            assertThat(submit(post(CONVERSIONS), definition(first, second, product, factor), admin)).isEqualTo(400);
        }
        preview(first, second, product, "1", 422);
        preview(first, second, product, "-1", 400);
        preview(first, second, product, "NaN", 400);
        jdbc.update("update products set status='INACTIVE' where id=?", product);
        assertThat(setStatus(UNITS, first, "INACTIVE", 0)).isEqualTo(200);
        assertThat(jdbc.queryForObject("select base_unit_id from products where id=?", Long.class, product))
                .isEqualTo(first);
    }

    @Test
    void concurrentCodesPairsFactorEditsAndDeactivationStayConsistent() throws Exception {
        assertThat(race(() -> submit(post(UNITS), Map.of("code", prefix, "name", "First"), admin),
                () -> submit(post(UNITS), Map.of("code", prefix.toLowerCase(Locale.ROOT), "name", "Second"), admin)))
                .containsExactlyInAnyOrder(201, 409);
        long base = insertUnit(prefix + "-BASE");
        long pack = insertUnit(prefix + "-PACK");
        long product = product(base, "A");
        assertThat(race(() -> submit(post(CONVERSIONS), definition(pack, base, product, "24"), admin),
                () -> submit(post(CONVERSIONS), definition(base, pack, product, "0.04"), admin)))
                .containsExactlyInAnyOrder(201, 409);
        long id = jdbc.queryForObject("select id from unit_conversions where product_id=?", Long.class, product);
        assertThat(race(() -> submit(put(CONVERSIONS + "/{id}", id), Map.of("factor", 25, "version", 0), admin),
                () -> submit(put(CONVERSIONS + "/{id}", id), Map.of("factor", 26, "version", 0), admin)))
                .containsExactlyInAnyOrder(200, 409);
        assertThat(events("UNIT_CONVERSION", id)).containsExactly("UNIT_CONVERSION_CREATED",
                "UNIT_CONVERSION_FACTOR_CHANGED");
        long other = insertUnit(prefix + "-OTHER");
        var outcome = race(() -> submit(post(CONVERSIONS), definition(other, base, product, "3"), admin),
                () -> setStatus(UNITS, other, "INACTIVE", 0));
        assertThat(outcome).isIn(List.of(201, 409), List.of(422, 200));
        assertThat(jdbc.queryForObject("""
                select count(*) from unit_conversions c join units u on c.from_unit_id=u.id or c.to_unit_id=u.id
                where u.id=? and u.status='INACTIVE' and c.status='ACTIVE'
                """, Integer.class, other)).isZero();
    }

    @Test
    void enforcesReadWriteCompositionAndFreshPermissionRevocation() throws Exception {
        mvc.perform(get(UNITS)).andExpect(status().isUnauthorized());
        String viewer = login(account("VIEWER"));
        perform(get(UNITS), null, viewer, 200);
        assertThat(submit(post(UNITS), Map.of("code", prefix, "name", "No"), viewer)).isEqualTo(403);
        long base = insertUnit(prefix + "-BASE");
        long pack = insertUnit(prefix + "-PACK");
        long product = product(base, "A");
        long scoped = perform(post(CONVERSIONS), definition(pack, base, product, "4"), admin, 201).path("id").asLong();
        long account = account(null);
        long role = jdbc.queryForObject("insert into roles(code,name) values (?,?) returning id",
                Long.class, prefix, prefix);
        jdbc.update("insert into user_roles(user_id,role_id) values (?,?)", account, role);
        jdbc.update("""
                insert into role_permissions(role_id,permission_id) select ?,id from permissions
                where code in ('UNIT_READ','UNIT_MANAGE')
                """, role);
        String token = login(account);
        assertThat(perform(get(CONVERSIONS), null, token, 200).path("content").valueStream()
                .noneMatch(item -> item.path("id").asLong() == scoped)).isTrue();
        perform(get(CONVERSIONS + "/{id}", scoped), null, token, 403);
        assertThat(submit(put(CONVERSIONS + "/{id}", scoped), Map.of("factor", 2, "version", 0), token)).isEqualTo(403);
        assertThat(submit(post(UNITS), Map.of("code", prefix, "name", "Allowed"), token)).isEqualTo(201);
        jdbc.update("""
                delete from role_permissions where role_id=? and permission_id=(select id from permissions where code='UNIT_MANAGE')
                """, role);
        assertThat(submit(post(UNITS), Map.of("code", prefix + "-NEW", "name", "No"), token)).isEqualTo(403);
    }

    @Test
    void rollsBackUnitAndAuditAtomically() {
        var security = SecurityContextHolder.createEmptyContext();
        security.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(new SessionPrincipal(actorId,
                UUID.randomUUID(), 0), null, List.of(new SimpleGrantedAuthority("UNIT_MANAGE"))));
        SecurityContextHolder.setContext(security);
        long[] id = new long[1];
        try {
            assertThatThrownBy(() -> transactions.executeWithoutResult(transaction -> {
                id[0] = units.create(new CreateUnit(prefix, "Rollback")).id();
                throw new IllegalStateException("rollback test");
            })).isInstanceOf(IllegalStateException.class);
        } finally {
            SecurityContextHolder.clearContext();
        }
        assertThat(id[0]).isPositive();
        assertThat(jdbc.queryForObject("select count(*) from units where id=?", Integer.class, id[0])).isZero();
        assertThat(events("UNIT", id[0])).isEmpty();
    }

    private long createUnit(String code, String name) throws Exception {
        return perform(post(UNITS), Map.of("code", code, "name", name), admin, 201).path("id").asLong();
    }

    private long insertUnit(String code) {
        return jdbc.queryForObject("insert into units(code,name) values (?,?) returning id", Long.class, code, code);
    }

    private long product(long base, String suffix) {
        return jdbc.queryForObject("insert into products(sku,name,base_unit_id) values (?,?,?) returning id",
                Long.class, prefix + "-" + suffix, suffix, base);
    }

    private Map<String, Object> definition(long from, long to, Long product, String factor) {
        var data = new java.util.HashMap<String, Object>();
        data.put("fromUnitId", from);
        data.put("toUnitId", to);
        data.put("productId", product);
        data.put("factor", new BigDecimal(factor));
        return data;
    }

    private JsonNode preview(long from, long to, Long product, String quantity, int expected) throws Exception {
        var request = get(CONVERSIONS + "/quantity").param("fromUnitId", "" + from)
                .param("toUnitId", "" + to).param("quantity", quantity);
        if (product != null) {
            request.param("productId", "" + product);
        }
        return perform(request, null, admin, expected);
    }

    private int setStatus(String path, long id, String value, int version) throws Exception {
        return submit(patch(path + "/{id}/status", id), Map.of("status", value, "version", version), admin);
    }

    private List<String> events(String type, long id) {
        return jdbc.queryForList("""
                select action from audit_logs where entity_type=? and entity_id=? and actor_id=? order by id
                """, String.class, type, "" + id, actorId);
    }

    private long account(String role) {
        long id = jdbc.queryForObject("insert into users(username,password_hash) values (?,?) returning id",
                Long.class, UUID.randomUUID().toString(), passwords.encode(PASSWORD));
        if (role != null) {
            jdbc.update("insert into user_roles(user_id,role_id) select ?,id from roles where code=?", id, role);
        }
        return id;
    }

    private String login(long id) throws Exception {
        String username = jdbc.queryForObject("select username from users where id=?", String.class, id);
        return perform(post("/api/v1/auth/login").with(request -> {
            request.setRemoteAddr("192.0.2." + id % 250);
            return request;
        }), Map.of("username", username, "password", PASSWORD), null, 200).path("accessToken").asText();
    }

    private JsonNode perform(MockHttpServletRequestBuilder request, Object data, String token, int expected)
            throws Exception {
        var result = mvc.perform(body(bearer(request, token), data)).andExpect(status().is(expected)).andReturn();
        return json.readTree(result.getResponse().getContentAsString()).path("data");
    }

    private int submit(MockHttpServletRequestBuilder request, Object data, String token) throws Exception {
        return mvc.perform(body(bearer(request, token), data)).andReturn().getResponse().getStatus();
    }

    private MockHttpServletRequestBuilder body(MockHttpServletRequestBuilder request, Object data) {
        return data == null ? request : request.contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(data));
    }

    private MockHttpServletRequestBuilder bearer(MockHttpServletRequestBuilder request, String token) {
        return token == null ? request : request.header("Authorization", "Bearer " + token);
    }

    private List<Integer> race(Callable<Integer> first, Callable<Integer> second) throws Exception {
        var barrier = new CyclicBarrier(2);
        try (var workers = Executors.newFixedThreadPool(2)) {
            var left = workers.submit(() -> {
                barrier.await(5, TimeUnit.SECONDS);
                return first.call();
            });
            var right = workers.submit(() -> {
                barrier.await(5, TimeUnit.SECONDS);
                return second.call();
            });
            return List.of(left.get(15, TimeUnit.SECONDS), right.get(15, TimeUnit.SECONDS));
        }
    }
}
