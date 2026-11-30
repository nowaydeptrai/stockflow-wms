package com.nguyentandung.stockflow.wms;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import com.nguyentandung.stockflow.wms.auth.application.SessionPrincipal;
import com.nguyentandung.stockflow.wms.catalog.application.ProductModels.CreateProduct;
import com.nguyentandung.stockflow.wms.catalog.application.ProductService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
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

@SpringBootTest(properties = "spring.application.name=stockflow-product-tests")
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class ProductIntegrationTests {
    private static final String PRODUCTS = "/api/v1/products";
    private static final String CONVERSIONS = "/api/v1/unit-conversions";
    private static final String PASSWORD = "product-test-fixture";
    @Autowired MockMvc mvc;
    @Autowired JsonMapper json;
    @Autowired JdbcTemplate jdbc;
    @Autowired PasswordEncoder passwords;
    @Autowired ProductService products;
    @Autowired TransactionTemplate transactions;

    private String prefix;
    private long actorId;
    private long unit;
    private long category;
    private String admin;

    @BeforeEach
    void setUp() throws Exception {
        prefix = "P-" + UUID.randomUUID().toString().substring(0, 12).toUpperCase(Locale.ROOT);
        actorId = account("ADMIN");
        admin = login(actorId);
        unit = fixture("units", "UNIT", "ACTIVE");
        category = fixture("categories", "CAT", "ACTIVE");
    }

    @Test
    void createsNormalizesAndListsProductsWithStablePagination() throws Exception {
        var first = create("A", "Literal %_ title");
        var second = create("B", "Literal %_ title");
        assertThat(first.path("sku").asText()).isEqualTo(prefix + "-A");
        assertThat(first.path("version").asLong()).isZero();
        long id = first.path("id").asLong();
        assertThat(read(get(PRODUCTS + "/{id}", id), admin).path("categoryId").asLong()).isEqualTo(category);
        assertThat(read(get(PRODUCTS + "/sku/{sku}", (prefix + "-A").toLowerCase(Locale.ROOT)), admin)
                .path("id").asLong()).isEqualTo(id);
        var page = read(get(PRODUCTS).param("search", "%_ TITLE").param("categoryId", "" + category)
                .param("baseUnitId", "" + unit).param("trackBatch", "false").param("trackExpiry", "false")
                .param("sort", "name,asc").param("size", "1").param("page", "1"), admin);
        assertThat(page.path("totalElements").asLong()).isEqualTo(2);
        assertThat(page.path("content").get(0).path("id").asLong()).isEqualTo(second.path("id").asLong());
        assertThat(submit(post(PRODUCTS), createBody(" " + (prefix + "-A").toLowerCase(Locale.ROOT) + " ",
                "Duplicate", unit, category), admin)).isEqualTo(409);
        assertThat(getStatus(get(PRODUCTS).param("size", "101"), admin)).isEqualTo(400);
    }

    @Test
    void validatesOptionalCategoryReferencesTrackingAndDecimalBounds() throws Exception {
        Map<String, Object> body = createBody(prefix, "Product", unit, null);
        assertThat(write(post(PRODUCTS), body, admin, 201).path("categoryId").isNull()).isTrue();
        body = createBody(prefix + "-BAD", "Product", unit, Long.MAX_VALUE);
        assertThat(submit(post(PRODUCTS), body, admin)).isEqualTo(404);
        body.put("categoryId", fixture("categories", "INACTIVE-CAT", "INACTIVE"));
        assertThat(submit(post(PRODUCTS), body, admin)).isEqualTo(422);
        body.remove("categoryId");
        body.put("baseUnitId", Long.MAX_VALUE);
        assertThat(submit(post(PRODUCTS), body, admin)).isEqualTo(404);
        body.put("baseUnitId", fixture("units", "INACTIVE-UNIT", "INACTIVE"));
        assertThat(submit(post(PRODUCTS), body, admin)).isEqualTo(422);
        body.put("baseUnitId", unit);
        body.put("trackExpiry", true);
        assertThat(submit(post(PRODUCTS), body, admin)).isEqualTo(422);
        body.put("trackBatch", true);
        body.put("minStock", 5);
        body.put("maxStock", 4);
        assertThat(submit(post(PRODUCTS), body, admin)).isEqualTo(422);
        body.remove("maxStock");
        for (var invalid : List.of(Map.entry("costPrice", "-1"), Map.entry("salePrice", "0.0000001"),
                Map.entry("minStock", "100000000000000"), Map.entry("maxStock", "-0.1"))) {
            var candidate = new HashMap<>(body);
            candidate.put(invalid.getKey(), new BigDecimal(invalid.getValue()));
            assertThat(submit(post(PRODUCTS), candidate, admin)).isEqualTo(400);
        }
        body.put("sku", "bad sku");
        assertThat(submit(post(PRODUCTS), body, admin)).isEqualTo(400);
        body.put("sku", prefix + "-BAD");
        body.put("name", " ");
        assertThat(submit(post(PRODUCTS), body, admin)).isEqualTo(400);
    }

    @Test
    void protectsTrackingAndHistoricalOrderLinesEvenWithoutStock() throws Exception {
        long id = create("TRACK", "Product").path("id").asLong();
        long otherUnit = fixture("units", "NEW-UNIT", "ACTIVE");
        var update = edit("Product", otherUnit, category, true, false, 0);
        var changed = write(put(PRODUCTS + "/{id}", id), update, admin, 200);
        assertThat(changed.path("baseUnitId").asLong()).isEqualTo(otherUnit);
        assertThat(changed.path("trackBatch").asBoolean()).isTrue();
        update.put("version", 1);
        update.put("trackExpiry", true);
        assertThat(submit(put(PRODUCTS + "/{id}", id), update, admin)).isEqualTo(422);
        long supplier = jdbc.queryForObject("insert into suppliers(code,name) values (?,?) returning id",
                Long.class, prefix, prefix);
        long po = jdbc.queryForObject("insert into purchase_orders(code,supplier_id) values (?,?) returning id",
                Long.class, prefix, supplier);
        jdbc.update("insert into purchase_order_items(purchase_order_id,product_id,quantity,unit_cost) values (?,?,1,0)",
                po, id);
        assertThat(submit(put(PRODUCTS + "/{id}", id), edit("Product", unit, category, true, false, 1), admin))
                .isEqualTo(409);
        assertThat(submit(put(PRODUCTS + "/{id}", id), edit("Product", otherUnit, category, false, false, 1), admin))
                .isEqualTo(409);
        assertThat(change(PRODUCTS, id, "INACTIVE", 1)).isEqualTo(200);
        assertThat(getStatus(delete(PRODUCTS + "/{id}", id), admin)).isEqualTo(405);
        assertThat(jdbc.queryForObject("select count(*) from purchase_order_items where product_id=?", Integer.class, id))
                .isEqualTo(1);
    }

    @Test
    void integratesConversionRetirementAndRevalidatesActivation() throws Exception {
        long id = create("LIFE", "Product").path("id").asLong();
        long pack = fixture("units", "PACK", "ACTIVE");
        long other = fixture("units", "OTHER", "ACTIVE");
        long conversion = write(post(CONVERSIONS), Map.of("productId", id, "fromUnitId", pack,
                "toUnitId", unit, "factor", 24), admin, 201).path("id").asLong();
        assertThat(change(PRODUCTS, id, "INACTIVE", 0)).isEqualTo(409);
        assertThat(submit(put(PRODUCTS + "/{id}", id), edit("Product", other, category, false, false, 0), admin))
                .isEqualTo(409);
        assertThat(change("/api/v1/categories", category, "INACTIVE", 0)).isEqualTo(409);
        assertThat(change("/api/v1/units", unit, "INACTIVE", 0)).isEqualTo(409);
        assertThat(change(CONVERSIONS, conversion, "INACTIVE", 0)).isEqualTo(200);
        assertThat(change(PRODUCTS, id, "INACTIVE", 0)).isEqualTo(200);
        assertThat(read(get(PRODUCTS).param("status", "INACTIVE").param("search", prefix), admin)
                .path("totalElements").asLong()).isEqualTo(1);
        assertThat(read(get(PRODUCTS + "/{id}", id), admin).path("status").asText()).isEqualTo("INACTIVE");
        assertThat(change("/api/v1/categories", category, "INACTIVE", 0)).isEqualTo(200);
        assertThat(change(PRODUCTS, id, "ACTIVE", 1)).isEqualTo(422);
        assertThat(change("/api/v1/categories", category, "ACTIVE", 1)).isEqualTo(200);
        assertThat(change("/api/v1/units", unit, "INACTIVE", 0)).isEqualTo(200);
        assertThat(change(PRODUCTS, id, "ACTIVE", 1)).isEqualTo(422);
        assertThat(change("/api/v1/units", unit, "ACTIVE", 1)).isEqualTo(200);
        assertThat(change(PRODUCTS, id, "ACTIVE", 1)).isEqualTo(200);
    }

    @Test
    void protectsPricingAcrossViewsAndSeparatesReadFromWrite() throws Exception {
        var body = createBody(prefix, "Priced", unit, null);
        body.put("costPrice", new BigDecimal("12.25"));
        body.put("salePrice", new BigDecimal("20.50"));
        long id = write(post(PRODUCTS), body, admin, 201).path("id").asLong();
        String viewer = login(account("VIEWER"));
        String accountant = login(account("ACCOUNTANT"));
        for (var request : List.of(get(PRODUCTS + "/{id}", id), get(PRODUCTS + "/sku/{sku}", prefix))) {
            var row = read(request, viewer);
            assertThat(row.has("costPrice")).isFalse();
            assertThat(row.has("salePrice")).isFalse();
        }
        var viewerList = read(get(PRODUCTS).param("search", prefix), viewer).path("content").get(0);
        assertThat(viewerList.has("costPrice")).isFalse();
        assertThat(viewerList.has("salePrice")).isFalse();
        var finance = read(get(PRODUCTS + "/{id}", id), accountant);
        assertThat(finance.path("costPrice").decimalValue()).isEqualByComparingTo("12.25");
        assertThat(finance.has("salePrice")).isFalse();
        assertThat(getStatus(get(PRODUCTS).param("sort", "costPrice,asc"), viewer)).isEqualTo(400);
        assertThat(getStatus(get(PRODUCTS).param("salePrice", "20"), viewer)).isEqualTo(400);
        long manager = account(null);
        long role = grant(manager, "PRODUCT_CREATE", "PRODUCT_UPDATE", "PRODUCT_COST_UPDATE");
        String editor = login(manager);
        var deniedCreate = createBody(prefix + "-DENIED", "Denied", unit, null);
        deniedCreate.put("salePrice", 1);
        assertThat(submit(post(PRODUCTS), deniedCreate, editor)).isEqualTo(403);
        var defaultPrice = write(post(PRODUCTS), createBody(prefix + "-DEFAULT", "Default", unit, null), editor, 201);
        assertThat(defaultPrice.has("costPrice") || defaultPrice.has("salePrice")).isFalse();
        assertThat(read(get(PRODUCTS + "/{id}", defaultPrice.path("id").asLong()), admin)
                .path("salePrice").decimalValue()).isEqualByComparingTo("0");
        var change = edit("New name", unit, null, false, false, 0);
        change.put("salePrice", 1);
        assertThat(submit(put(PRODUCTS + "/{id}", id), change, editor)).isEqualTo(403);
        change.remove("salePrice");
        change.put("costPrice", 30);
        assertThat(write(put(PRODUCTS + "/{id}", id), change, editor, 200).has("costPrice")).isFalse();
        var row = read(get(PRODUCTS + "/{id}", id), admin);
        assertThat(row.path("costPrice").decimalValue()).isEqualByComparingTo("30");
        assertThat(row.path("salePrice").decimalValue()).isEqualByComparingTo("20.50");
        jdbc.update("delete from role_permissions where role_id=? and permission_id=(select id from permissions where code='PRODUCT_COST_UPDATE')",
                role);
        change.put("version", 1);
        change.put("costPrice", 31);
        assertThat(submit(put(PRODUCTS + "/{id}", id), change, editor)).isEqualTo(403);
        assertThat(getStatus(get(PRODUCTS), null)).isEqualTo(401);
        assertThat(getStatus(get(PRODUCTS), editor)).isEqualTo(403);
        assertThat(jdbc.queryForList("select action from audit_logs where entity_type='PRODUCT' and entity_id=? order by id",
                String.class, "" + id)).contains("PRODUCT_REFERENCE_COST_CHANGED", "PRODUCT_SALE_PRICE_CHANGED");
        assertThat(jdbc.queryForObject("""
                select count(*) from audit_logs where entity_type='PRODUCT' and entity_id=?
                and (before_values::text ~ 'costPrice|salePrice|12[.]25|20[.]50'
                  or after_values::text ~ 'costPrice|salePrice|12[.]25|20[.]50')
                """, Integer.class, "" + id)).isZero();
    }

    @Test
    void handlesDuplicateCreationAndConcurrentProductEdits() throws Exception {
        var body = createBody(prefix, "Concurrent", unit, category);
        assertThat(race(() -> submit(post(PRODUCTS), body, admin),
                () -> submit(post(PRODUCTS), createBody(prefix.toLowerCase(Locale.ROOT), "Other", unit, category), admin)))
                .containsExactlyInAnyOrder(201, 409);
        long id = read(get(PRODUCTS + "/sku/{sku}", prefix), admin).path("id").asLong();
        assertThat(race(() -> submit(put(PRODUCTS + "/{id}", id), edit("First", unit, category, false, false, 0), admin),
                () -> submit(put(PRODUCTS + "/{id}", id), edit("Second", unit, category, false, false, 0), admin)))
                .containsExactlyInAnyOrder(200, 409);
        assertThat(read(get(PRODUCTS + "/{id}", id), admin).path("version").asLong()).isEqualTo(1);
    }

    @Test
    void coordinatesCategoryUnitAndConversionLifecycleRaces() throws Exception {
        var byCategory = race(() -> submit(post(PRODUCTS), createBody(prefix + "-CATEGORY", "Product", unit, category), admin),
                () -> change("/api/v1/categories", category, "INACTIVE", 0));
        assertThat(byCategory).isIn(List.of(201, 409), List.of(422, 200));
        long other = fixture("units", "UNIT-RACE", "ACTIVE");
        var byUnit = race(() -> submit(post(PRODUCTS), createBody(prefix + "-UNIT", "Product", other, null), admin),
                () -> change("/api/v1/units", other, "INACTIVE", 0));
        assertThat(byUnit).isIn(List.of(201, 409), List.of(422, 200));
        long id = write(post(PRODUCTS), createBody(prefix + "-CONVERT", "Product", unit, null), admin, 201)
                .path("id").asLong();
        long pack = fixture("units", "PACK-RACE", "ACTIVE");
        var byConversion = race(() -> submit(post(CONVERSIONS),
                Map.of("productId", id, "fromUnitId", pack, "toUnitId", unit, "factor", 24), admin),
                () -> change(PRODUCTS, id, "INACTIVE", 0));
        assertThat(byConversion).isIn(List.of(201, 409), List.of(422, 200));
    }

    @Test
    void rollsBackProductAndAuditTogether() {
        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                new SessionPrincipal(actorId, UUID.randomUUID(), 0), null,
                List.of(new SimpleGrantedAuthority("PRODUCT_CREATE"))));
        SecurityContextHolder.setContext(context);
        long[] created = new long[1];
        try {
            assertThatThrownBy(() -> transactions.executeWithoutResult(transaction -> {
                created[0] = products.create(new CreateProduct(prefix, "Rollback", category, unit, false, false,
                        null, null, null, null)).id();
                throw new IllegalStateException("rollback test");
            })).isInstanceOf(IllegalStateException.class);
        } finally {
            SecurityContextHolder.clearContext();
        }
        assertThat(created[0]).isPositive();
        assertThat(jdbc.queryForObject("select count(*) from products where id=?", Integer.class, created[0])).isZero();
        assertThat(jdbc.queryForObject("select count(*) from audit_logs where entity_type='PRODUCT' and entity_id=?",
                Integer.class, "" + created[0])).isZero();
    }

    private JsonNode create(String suffix, String name) throws Exception {
        return write(post(PRODUCTS), createBody(prefix + "-" + suffix, name, unit, category), admin, 201);
    }

    private Map<String, Object> createBody(String sku, String name, long base, Long cat) {
        var data = new HashMap<String, Object>(Map.of("sku", sku, "name", name, "baseUnitId", base));
        if (cat != null) {
            data.put("categoryId", cat);
        }
        return data;
    }

    private Map<String, Object> edit(String name, long base, Long cat, boolean batch, boolean expiry, int version) {
        var data = new HashMap<String, Object>(Map.of("name", name, "baseUnitId", base, "trackBatch", batch,
                "trackExpiry", expiry, "minStock", 0, "version", version));
        if (cat != null) {
            data.put("categoryId", cat);
        }
        return data;
    }

    private long fixture(String table, String code, String status) {
        return jdbc.queryForObject("insert into " + table + "(code,name,status) values (?,?,?) returning id",
                Long.class, prefix + "-" + code, code, status);
    }

    private long account(String role) {
        long id = jdbc.queryForObject("insert into users(username,password_hash) values (?,?) returning id",
                Long.class, UUID.randomUUID().toString(), passwords.encode(PASSWORD));
        if (role != null) {
            jdbc.update("insert into user_roles(user_id,role_id) select ?,id from roles where code=?", id, role);
        }
        return id;
    }

    private long grant(long account, String... codes) {
        long role = jdbc.queryForObject("insert into roles(code,name) values (?,?) returning id",
                Long.class, prefix, prefix);
        jdbc.update("insert into user_roles(user_id,role_id) values (?,?)", account, role);
        for (String code : codes) {
            jdbc.update("insert into role_permissions(role_id,permission_id) select ?,id from permissions where code=?",
                    role, code);
        }
        return role;
    }

    private String login(long id) throws Exception {
        String username = jdbc.queryForObject("select username from users where id=?", String.class, id);
        return write(post("/api/v1/auth/login").with(request -> {
            request.setRemoteAddr("192.0.2." + id % 250);
            return request;
        }), Map.of("username", username, "password", PASSWORD), null, 200).path("accessToken").asText();
    }

    private int change(String endpoint, long id, String status, int version) throws Exception {
        return submit(patch(endpoint + "/{id}/status", id), Map.of("status", status, "version", version), admin);
    }

    private JsonNode read(MockHttpServletRequestBuilder request, String token) throws Exception {
        return write(request, null, token, 200);
    }

    private JsonNode write(MockHttpServletRequestBuilder request, Object body, String token, int expected) throws Exception {
        var result = mvc.perform(prepare(request, body, token)).andExpect(status().is(expected)).andReturn();
        return json.readTree(result.getResponse().getContentAsString()).path("data");
    }

    private int submit(MockHttpServletRequestBuilder request, Object body, String token) throws Exception {
        return mvc.perform(prepare(request, body, token)).andReturn().getResponse().getStatus();
    }

    private int getStatus(MockHttpServletRequestBuilder request, String token) throws Exception {
        return submit(request, null, token);
    }

    private MockHttpServletRequestBuilder prepare(MockHttpServletRequestBuilder request, Object body, String token) {
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));
        }
        return request;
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
