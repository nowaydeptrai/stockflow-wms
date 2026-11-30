package com.nguyentandung.stockflow.wms;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import com.nguyentandung.stockflow.wms.auth.application.SessionPrincipal;
import com.nguyentandung.stockflow.wms.catalog.application.CategoryModels.CreateCategory;
import com.nguyentandung.stockflow.wms.catalog.application.CategoryService;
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

@SpringBootTest(properties = "spring.application.name=stockflow-category-tests")
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class CategoryIntegrationTests {
    private static final String CATEGORIES = "/api/v1/categories";
    private static final String PASSWORD = "category-test-fixture";

    @Autowired MockMvc mvc;
    @Autowired JsonMapper json;
    @Autowired JdbcTemplate jdbc;
    @Autowired PasswordEncoder passwords;
    @Autowired CategoryService categories;
    @Autowired TransactionTemplate transactions;

    private String prefix;
    private long actorId;
    private String admin;

    @BeforeEach
    void setUp() throws Exception {
        prefix = "CAT-" + UUID.randomUUID().toString().substring(0, 12).toUpperCase(java.util.Locale.ROOT);
        actorId = account("ADMIN");
        admin = login(actorId);
    }

    @Test
    void createsRootsAndChildrenAndReadsDetailAndTree() throws Exception {
        var root = create("ROOT", " Root ", null);
        long rootId = root.path("id").asLong();
        long child = create("CHILD", "Child", rootId).path("id").asLong();
        assertThat(root.path("name").asText()).isEqualTo("Root");
        assertThat(root.path("version").asLong()).isZero();
        mvc.perform(bearer(get(CATEGORIES + "/{id}", child), admin)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.parentId").value(rootId))
                .andExpect(jsonPath("$.data.status").value("ACTIVE"));
        mvc.perform(bearer(get(CATEGORIES + "/tree"), admin)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data[?(@.category.id == " + rootId + ")].children[0].category.id")
                        .value(Math.toIntExact(child)));
        assertThat(jdbc.queryForObject("select created_by from categories where id=?", Long.class, child))
                .isEqualTo(actorId);
    }

    @Test
    void rejectsDuplicateAndInvalidInputWithoutExtraAudit() throws Exception {
        long id = create("DUP", "Valid", null).path("id").asLong();
        int duplicate = submit(post(CATEGORIES), Map.of("code", " " + (prefix + "-DUP").toLowerCase(java.util.Locale.ROOT)
                + " ", "name", "Other"), admin);
        assertThat(duplicate).isEqualTo(409);
        for (var body : List.of(Map.of("code", "invalid code", "name", "X"),
                Map.of("code", prefix, "name", " "), Map.of("code", prefix, "name", "x".repeat(161)),
                Map.of("code", prefix, "name", "X", "createdBy", actorId), Map.of("name", "Missing code"))) {
            assertThat(submit(post(CATEGORIES), body, admin)).isEqualTo(400);
        }
        assertThat(events(id)).containsExactly("CATEGORY_CREATED");
    }

    @Test
    void rejectsMissingDeletedInactiveParentsAndSelfOrIndirectCycles() throws Exception {
        long a = create("A", "A", null).path("id").asLong();
        long b = create("B", "B", a).path("id").asLong();
        long c = create("C", "C", b).path("id").asLong();
        assertThat(update(a, "A", a, 0)).isEqualTo(422);
        assertThat(update(a, "A", b, 0)).isEqualTo(422);
        assertThat(update(a, "A", c, 0)).isEqualTo(422);
        assertThat(update(a, "A", Long.MAX_VALUE, 0)).isEqualTo(404);
        long deleted = categoryRow("DELETED", "ACTIVE", null);
        jdbc.update("update categories set deleted_at = now() where id=?", deleted);
        assertThat(update(a, "A", deleted, 0)).isEqualTo(404);
        mvc.perform(bearer(get(CATEGORIES + "/{id}", deleted), admin)).andExpect(status().isNotFound());
        long inactive = categoryRow("INACTIVE", "INACTIVE", null);
        assertThat(update(a, "A", inactive, 0)).isEqualTo(422);
        assertThat(events(a)).containsExactly("CATEGORY_CREATED");
    }

    @Test
    void rejectsMovesThatWouldOverrunDepthAndBoundsTreeRead() throws Exception {
        long root = categoryRow("DEPTH-0", "ACTIVE", null);
        long parent = root;
        for (int i = 1; i < 32; i++) {
            parent = categoryRow("DEPTH-" + i, "ACTIVE", parent);
        }
        long other = categoryRow("OTHER", "ACTIVE", null);
        assertThat(update(other, "Other", parent, 0)).isEqualTo(422);
        assertThat(update(root, "Root", other, 0)).isEqualTo(422);
        try {
            for (int i = 0; i < 101; i++) {
                categoryRow("LIMIT-" + i, "ACTIVE", null);
            }
            mvc.perform(bearer(get(CATEGORIES + "/tree"), admin)).andExpect(status().is(422));
        } finally {
            jdbc.update("update categories set status='INACTIVE' where code like ?", prefix + "-LIMIT-%");
        }
    }

    @Test
    void listsByLiteralSearchStatusAndParentWithStablePagination() throws Exception {
        long root = create("LIST", "Parent", null).path("id").asLong();
        long first = create("FIRST", "Contains %_ token", root).path("id").asLong();
        long second = create("SECOND", "Contains %_ token", root).path("id").asLong();
        long inactive = categoryRow("OFF", "INACTIVE", root);
        categoryRow("WILDCARD", "ACTIVE", root);
        for (int page = 0; page < 2; page++) {
            mvc.perform(bearer(get(CATEGORIES).param("parentId", "" + root).param("search", "%_ TOKEN")
                    .param("sort", "name,asc").param("size", "1").param("page", "" + page), admin))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.data.totalElements").value(2))
                    .andExpect(jsonPath("$.data.content[0].id").value(page == 0 ? first : second));
        }
        mvc.perform(bearer(get(CATEGORIES).param("parentId", "" + root).param("status", "INACTIVE"), admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.content[0].id").value(inactive));
        mvc.perform(bearer(get(CATEGORIES).param("root", "true").param("search", prefix), admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.content[0].id").value(root));
        for (String[] filter : List.of(new String[]{"size", "101"}, new String[]{"sort", "version,asc"},
                new String[]{"status", "DELETED"}, new String[]{"unknown", "true"})) {
            mvc.perform(bearer(get(CATEGORIES).param(filter[0], filter[1]), admin))
                    .andExpect(status().isBadRequest());
        }
    }

    @Test
    void updatesParentAndNameAndRejectsStaleVersion() throws Exception {
        long first = create("FROM", "From", null).path("id").asLong();
        long second = create("TO", "To", null).path("id").asLong();
        long child = create("MOVE", "Before", first).path("id").asLong();
        mvc.perform(bearer(put(CATEGORIES + "/{id}", child).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("name", "After", "parentId", second, "version", 0))), admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.version").value(1))
                .andExpect(jsonPath("$.data.parentId").value(second));
        assertThat(update(child, "Stale", null, 0)).isEqualTo(409);
        assertThat(submit(put(CATEGORIES + "/{id}", child), Map.of("name", "Missing version"), admin)).isEqualTo(400);
        assertThat(submit(put(CATEGORIES + "/{id}", child), Map.of("name", "Fractional version", "version", 1.5),
                admin)).isEqualTo(400);
        assertThat(submit(put(CATEGORIES + "/{id}", child), Map.of("name", "Attempt", "version", 1,
                "code", "ILLEGAL"), admin)).isEqualTo(400);
        assertThat(events(child)).containsExactly("CATEGORY_CREATED", "CATEGORY_UPDATED", "CATEGORY_PARENT_CHANGED");
        assertThat(jdbc.queryForObject("""
                select before_values->>'name' from audit_logs
                where entity_type='CATEGORY' and entity_id=? and action='CATEGORY_UPDATED'
                """, String.class, "" + child)).isEqualTo("Before");
    }

    @Test
    void statusProtectsChildrenAndHistoricalProductReference() throws Exception {
        long root = create("STATUS", "Root", null).path("id").asLong();
        long child = create("STATUS-CHILD", "Child", root).path("id").asLong();
        assertThat(changeStatus(root, "INACTIVE", 0)).isEqualTo(409);
        assertThat(changeStatus(child, "INACTIVE", 0)).isEqualTo(200);
        long unit = jdbc.queryForObject("insert into units(code,name) values (?, 'Test') returning id",
                Long.class, prefix);
        long product = jdbc.queryForObject("""
                insert into products(sku,name,category_id,base_unit_id) values (?, 'Test', ?, ?) returning id
                """, Long.class, prefix, root, unit);
        assertThat(changeStatus(root, "INACTIVE", 0)).isEqualTo(409);
        jdbc.update("update products set status='INACTIVE' where id=?", product);
        assertThat(changeStatus(root, "INACTIVE", 0)).isEqualTo(200);
        mvc.perform(bearer(get(CATEGORIES + "/{id}", root), admin)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("INACTIVE"));
        assertThat(changeStatus(child, "ACTIVE", 1)).isEqualTo(422);
        assertThat(changeStatus(root, "ACTIVE", 0)).isEqualTo(409);
        assertThat(changeStatus(root, "ACTIVE", 1)).isEqualTo(200);
        assertThat(changeStatus(child, "ACTIVE", 1)).isEqualTo(200);
        mvc.perform(bearer(delete(CATEGORIES + "/{id}", root), admin)).andExpect(status().isMethodNotAllowed());
        assertThat(jdbc.queryForObject("select category_id from products where id=?", Long.class, product))
                .isEqualTo(root);
        assertThat(events(root)).containsExactly("CATEGORY_CREATED", "CATEGORY_DEACTIVATED", "CATEGORY_ACTIVATED");
    }

    @Test
    void serializesConcurrentReparentingAndRejectsStaleWrites() throws Exception {
        long a = categoryRow("RACE-A", "ACTIVE", null);
        long b = categoryRow("RACE-B", "ACTIVE", null);
        assertThat(race(() -> update(a, "A", b, 0), () -> update(b, "B", a, 0)))
                .containsExactlyInAnyOrder(200, 422);
        assertThat(jdbc.queryForObject("select count(*) from categories where id in (?,?) and parent_id is not null",
                Integer.class, a, b)).isEqualTo(1);
        long c = categoryRow("RACE-C", "ACTIVE", null);
        assertThat(race(() -> update(c, "First edit", null, 0), () -> update(c, "Second edit", null, 0)))
                .containsExactlyInAnyOrder(200, 409);
        assertThat(events(c)).containsExactly("CATEGORY_UPDATED");
    }

    @Test
    void hierarchyWriteWaitsForThePostgresTransactionLock() throws Exception {
        long root = categoryRow("LOCKED", "ACTIVE", null);
        try (var worker = Executors.newSingleThreadExecutor()) {
            var waiting = transactions.execute(transaction -> {
                jdbc.queryForObject("select 1 from pg_advisory_xact_lock(941401, 1)", Integer.class);
                var request = worker.submit(() -> update(root, "Changed after lock", null, 0));
                long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
                boolean queued = false;
                while (!queued && System.nanoTime() < deadline) {
                    queued = Boolean.TRUE.equals(jdbc.queryForObject("""
                            select exists (select 1 from pg_locks
                                where locktype='advisory' and classid=941401 and objid=1 and not granted)
                            """, Boolean.class));
                    if (!queued) {
                        java.util.concurrent.locks.LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(20));
                    }
                }
                assertThat(queued).isTrue();
                assertThat(request.isDone()).isFalse();
                return request;
            });
            assertThat(waiting.get(10, TimeUnit.SECONDS)).isEqualTo(200);
        }
    }

    @Test
    void concurrentCanonicalDuplicatesLeaveOneRowAndOneAuditEvent() throws Exception {
        String code = prefix + "-DUP-RACE";
        assertThat(race(() -> submit(post(CATEGORIES), Map.of("name", "First", "code", code), admin),
                () -> submit(post(CATEGORIES), Map.of("name", "Second", "code",
                        code.toLowerCase(java.util.Locale.ROOT)), admin))).containsExactlyInAnyOrder(201, 409);
        long id = jdbc.queryForObject("select id from categories where code=?", Long.class, code);
        assertThat(events(id)).containsExactly("CATEGORY_CREATED");
    }

    @Test
    void permissionsUseFreshGrantsAndDoNotRequireWarehouseAssignments() throws Exception {
        mvc.perform(get(CATEGORIES)).andExpect(status().isUnauthorized());
        long viewer = account("VIEWER");
        String token = login(viewer);
        mvc.perform(bearer(get(CATEGORIES), token)).andExpect(status().isOk());
        assertThat(submit(post(CATEGORIES), Map.of("code", prefix, "name", "Forbidden"), token)).isEqualTo(403);
        String role = prefix + "-ROLE";
        long roleId = jdbc.queryForObject("insert into roles(code,name) values (?,?) returning id", Long.class, role, role);
        jdbc.update("insert into user_roles(user_id,role_id) values (?,?)", viewer, roleId);
        jdbc.update("""
                insert into role_permissions(role_id,permission_id) select ?,id from permissions
                where code='CATEGORY_MANAGE'
                """, roleId);
        assertThat(submit(post(CATEGORIES), Map.of("code", prefix, "name", "Allowed"), token)).isEqualTo(201);
        jdbc.update("delete from role_permissions where role_id=?", roleId);
        assertThat(submit(post(CATEGORIES), Map.of("code", prefix + "-2", "name", "Forbidden"), token)).isEqualTo(403);
        mvc.perform(bearer(get(CATEGORIES), login(account(null)))).andExpect(status().isForbidden());
    }

    @Test
    void rollsBackCategoryAndAuditTogether() {
        var security = SecurityContextHolder.createEmptyContext();
        security.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                new SessionPrincipal(actorId, UUID.randomUUID(), 0), null,
                List.of(new SimpleGrantedAuthority("CATEGORY_MANAGE"))));
        SecurityContextHolder.setContext(security);
        final long[] created = new long[1];
        try {
            assertThatThrownBy(() -> transactions.executeWithoutResult(transaction -> {
                created[0] = categories.create(new CreateCategory(prefix, "Rollback", null)).id();
                throw new IllegalStateException("rollback test");
            })).isInstanceOf(IllegalStateException.class);
        } finally {
            SecurityContextHolder.clearContext();
        }
        assertThat(created[0]).isPositive();
        assertThat(jdbc.queryForObject("select count(*) from categories where code=?", Integer.class, prefix)).isZero();
        assertThat(events(created[0])).isEmpty();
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
        var result = mvc.perform(post("/api/v1/auth/login").with(request -> {
                    request.setRemoteAddr("192.0.2." + id % 250);
                    return request;
                }).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("username", username, "password", PASSWORD))))
                .andExpect(status().isOk()).andReturn();
        return json.readTree(result.getResponse().getContentAsString()).path("data").path("accessToken").asText();
    }

    private JsonNode create(String suffix, String name, Long parent) throws Exception {
        var body = new java.util.HashMap<String, Object>();
        body.put("code", prefix + "-" + suffix);
        body.put("name", name);
        body.put("parentId", parent);
        var result = mvc.perform(bearer(post(CATEGORIES).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(body)), admin)).andExpect(status().isCreated())
                .andExpect(header().string("Location", org.hamcrest.Matchers.startsWith(CATEGORIES + "/"))).andReturn();
        return json.readTree(result.getResponse().getContentAsString()).path("data");
    }

    private long categoryRow(String suffix, String status, Long parent) {
        return jdbc.queryForObject("insert into categories(code,name,status,parent_id) values (?,?,?,?) returning id",
                Long.class, prefix + "-" + suffix, suffix, status, parent);
    }

    private List<String> events(long id) {
        return jdbc.queryForList("""
                select action from audit_logs where entity_type='CATEGORY' and entity_id=? and actor_id=? order by id
                """, String.class, "" + id, actorId);
    }

    private int update(long id, String name, Long parent, int version) throws Exception {
        var body = new java.util.HashMap<String, Object>();
        body.put("name", name);
        body.put("parentId", parent);
        body.put("version", version);
        return submit(put(CATEGORIES + "/{id}", id), body, admin);
    }

    private int changeStatus(long id, String value, int version) throws Exception {
        return submit(patch(CATEGORIES + "/{id}/status", id), Map.of("status", value, "version", version), admin);
    }

    private int submit(MockHttpServletRequestBuilder request, Object body, String token) throws Exception {
        return mvc.perform(bearer(request.contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(body)), token)).andReturn().getResponse().getStatus();
    }

    private MockHttpServletRequestBuilder bearer(MockHttpServletRequestBuilder request, String token) {
        return request.header("Authorization", "Bearer " + token);
    }

    private List<Integer> race(Callable<Integer> first, Callable<Integer> second) throws Exception {
        var start = new CyclicBarrier(2);
        try (var workers = Executors.newFixedThreadPool(2)) {
            var left = workers.submit(() -> {
                start.await(5, TimeUnit.SECONDS);
                return first.call();
            });
            var right = workers.submit(() -> {
                start.await(5, TimeUnit.SECONDS);
                return second.call();
            });
            return List.of(left.get(15, TimeUnit.SECONDS), right.get(15, TimeUnit.SECONDS));
        }
    }
}
