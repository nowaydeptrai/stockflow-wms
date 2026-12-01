package com.nguyentandung.stockflow.wms;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

import java.util.List;
import java.time.Instant;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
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

@SpringBootTest(properties = "spring.application.name=stockflow-warehouse-authorization-tests")
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class WarehouseAuthorizationIntegrationTests {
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
    @Autowired JwtDecoder decoder;
    @Autowired JwtEncoder encoder;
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
    void allTenRoutesRejectInvalidExpiredRevokedInactiveAndPasswordInvalidatedSessions() throws Exception {
        long warehouse = create("AUTH");
        long child = location(warehouse);
        long inactive = account("ADMIN");
        String inactiveToken = login(inactive);
        expect(patch(API + "users/{id}/status", inactive), Map.of("status", "INACTIVE"), admin, 200);
        String revoked = login(account("ADMIN"));
        expect(post(API + "auth/logout"), null, revoked, 200);
        String changed = login(account("ADMIN"));
        expect(post(API + "auth/change-password"), Map.of("currentPassword", PASSWORD,
                "newPassword", "different-warehouse-fixture"), changed, 200);
        var now = Instant.now();
        var expiredClaims = JwtClaimsSet.builder().claims(claims -> claims.putAll(decoder.decode(admin).getClaims()))
                .issuedAt(now.minusSeconds(180)).expiresAt(now.minusSeconds(120)).build();
        String expired = encoder.encode(JwtEncoderParameters.from(JwsHeader.with(SignatureAlgorithm.RS256).build(),
                expiredClaims)).getTokenValue();
        checkUnauthenticatedRoutes(warehouse, child, null);
        for (String token : List.of("invalid.jwt.token", expired, revoked, inactiveToken, changed)) {
            checkUnauthenticatedRoutes(warehouse, child, token);
        }
        assertThat(jdbc.queryForObject("select version from warehouses where id=?", Long.class, warehouse)).isZero();
        assertThat(jdbc.queryForObject("select version from locations where id=?", Long.class, child)).isZero();
    }

    @Test
    void deniesCrossWarehouseAndReadOnlyWritesWithoutStateOrAuditChanges() throws Exception {
        long a = create("A"), b = create("B"), x = location(a), y = location(b);
        long manager = account("WAREHOUSE_MANAGER"), viewer = account("VIEWER");
        String m = login(manager), v = login(viewer);
        expect(get(collection(a)), null, m, 404);
        for (long account : List.of(manager, viewer)) {
            expect(put(ASSIGNMENT, account), Map.of("warehouseIds", List.of(a)), admin, 200);
        }
        long visibleAudits = businessAudits(a, b, x, y);
        for (String token : List.of(m, v)) {
            var page = expect(get(WAREHOUSES).param("search", code).param("status", "ALL")
                    .param("size", "1").param("sort", "code,desc"), null, token, 200);
            assertThat(page.path("content").get(0).path("id").asLong()).isEqualTo(a);
            assertThat(page.path("totalElements").asLong()).isEqualTo(1);
            var empty = expect(get(WAREHOUSES).param("search", code).param("size", "1").param("page", "1"),
                    null, token, 200);
            assertThat(empty.path("content")).isEmpty();
            assertThat(empty.path("totalElements").asLong()).isEqualTo(1);
            assertThat(expect(get(WAREHOUSES).param("search", code + "-B"), null, token, 200)
                    .path("totalElements").asLong()).isZero();
            expect(get(DETAIL, b), null, token, 404);
            assertThat(expect(get(collection(a)).param("search", "SHARED").param("status", "ALL").param("size", "1"),
                    null, token, 200).path("totalElements").asInt()).isEqualTo(1);
            expect(get(collection(b)), null, token, 404);
            expect(get(collection(a)+"/"+y), null, token, 404);
            expect(get(collection(b)+"/"+y), null, token, 404);
            expect(post(WAREHOUSES), warehouseBody(), token, 403);
            expect(patch(STATUS, a), change("INACTIVE", 0), token, 403);
            expect(put(ASSIGNMENT, manager), Map.of("warehouseIds", List.of(b)), token, 403);
            expect(get(ASSIGNMENT, manager), null, token, 403);
            expect(get(API+"permissions"), null, token, 403);
            expect(put(API+"roles/1/permissions"), Map.of("permissionIds", List.of()), token, 403);
        }
        expect(put(DETAIL, a), edit(), v, 403);
        expect(post(collection(a)), locationBody(), v, 403);
        expect(put(collection(a)+"/"+x), edit(), v, 403);
        expect(patch(collection(a)+"/"+x+"/status"), change("INACTIVE", 0), v, 403);
        expect(put(DETAIL, b), edit(), m, 404);
        expect(post(collection(b)), locationBody(), m, 404);
        expect(put(collection(b)+"/"+y), edit(), m, 404);
        expect(patch(collection(b)+"/"+y+"/status"), change("INACTIVE", 0), m, 404);
        for (String token : List.of(m, admin)) {
            expect(get(collection(a)+"/"+y), null, token, 404);
            expect(put(collection(a)+"/"+y), edit(), token, 404);
            expect(patch(collection(a)+"/"+y+"/status"), change("INACTIVE", 0), token, 404);
        }
        for (String field : List.of("warehouseId", "id", "createdBy", "updatedBy", "deletedAt", "status",
                "permissions", "roleIds", "warehouseIds")) {
            var payload = new java.util.HashMap<>(edit());
            payload.put(field, 1);
            expect(put(DETAIL, a), payload, admin, 400);
            expect(put(collection(a)+"/"+x), payload, admin, 400);
        }
        assertThat(businessAudits(a,b,x,y)).isEqualTo(visibleAudits);
        assertThat(jdbc.queryForObject("select count(*) from user_warehouse_access where warehouse_id=?",
                Integer.class,b)).isZero();
        assertThat(jdbc.queryForObject("select count(*) from locations where warehouse_id in (?,?)",Integer.class,a,b))
                .isEqualTo(2);
        assertThat(jdbc.queryForObject("select sum(version) from locations where id in (?,?)",Long.class,x,y)).isZero();
        assertThat(jdbc.queryForObject("select sum(version) from warehouses where id in (?,?)",Long.class,a,b)).isZero();
    }

    @Test
    void sameBearerHonorsPermissionRoleAndDormantAssignmentChanges() throws Exception {
        long a = create("REVOCATION"), x = location(a), user = account(null);
        long role = jdbc.queryForObject("insert into roles(code,name) values (?,?) returning id",
                Long.class, code, code);
        List<Long> reads = jdbc.queryForList("select id from permissions where code in ('WAREHOUSE_READ','LOCATION_READ')",
                Long.class);
        List<Long> all = jdbc.queryForList("""
                select id from permissions where code in ('WAREHOUSE_READ','LOCATION_READ','WAREHOUSE_MANAGE','LOCATION_MANAGE')
                """,Long.class);
        expect(put(API+"roles/{id}/permissions",role),Map.of("permissionIds",all),admin,200);
        expect(put(API+"users/{id}/roles",user),Map.of("roleIds",List.of(role)),admin,200);
        expect(put(ASSIGNMENT,user),Map.of("warehouseIds",List.of(a)),admin,200);
        String token=login(user);
        expect(put(DETAIL,a),edit(),token,200);
        expect(put(collection(a)+"/"+x),edit(),token,200);
        expect(put(API+"roles/{id}/permissions",role),Map.of("permissionIds",reads),admin,200);
        expect(put(DETAIL,a),edit(),token,403);
        expect(put(collection(a)+"/"+x),edit(),token,403);
        expect(get(DETAIL,a),null,token,200);
        expect(get(collection(a)+"/"+x),null,token,200);
        expect(patch(STATUS,a),change("INACTIVE",1),admin,200);
        expect(get(DETAIL,a),null,admin,200);
        expect(get(collection(a)+"/"+x),null,admin,200);
        expect(post(collection(a)),locationBody(),admin,409);
        expect(get(DETAIL,a),null,token,404);
        expect(get(collection(a)+"/"+x),null,token,404);
        assertThat(expect(get(ASSIGNMENT,user),null,admin,200).get(0).path("warehouseId").asLong()).isEqualTo(a);
        expect(patch(STATUS,a),change("ACTIVE",2),admin,200);
        expect(get(collection(a)+"/"+x),null,token,200);
        expect(patch(STATUS,a),change("INACTIVE",3),admin,200);
        expect(put(ASSIGNMENT,user),Map.of("warehouseIds",List.of()),admin,200);
        expect(patch(STATUS,a),change("ACTIVE",4),admin,200);
        assertThat(expect(get(WAREHOUSES).param("status","ALL"),null,token,200).path("totalElements").asInt()).isZero();
        expect(get(DETAIL,a),null,token,404);
        expect(get(collection(a)+"/"+x),null,token,404);
        expect(put(ASSIGNMENT,user),Map.of("warehouseIds",List.of(a)),admin,200);
        expect(put(API+"users/{id}/roles",user),Map.of("roleIds",List.of()),admin,200);
        expect(get(WAREHOUSES),null,token,403);
        expect(get(collection(a)),null,token,403);
    }

    @Test
    void warehouseAndLocationWritersRecheckScopeAfterWaitingForWarehouseLock() throws Exception {
        for (boolean locationWrite : List.of(false,true)) {
            long a=create(locationWrite?"LOCATION-RACE":"WAREHOUSE-RACE");
            long x=location(a);
            long manager=account("WAREHOUSE_MANAGER");
            expect(put(ASSIGNMENT,manager),Map.of("warehouseIds",List.of(a)),admin,200);
            String token=login(manager);
            String path=locationWrite?collection(a)+"/"+x:WAREHOUSES+"/"+a;
            try (var workers=Executors.newSingleThreadExecutor()) {
                var waiting=transactions.execute(state -> {
                    jdbc.queryForObject("select id from warehouses where id=? for update",Long.class,a);
                    var response=workers.submit(() -> status(put(path),edit(),token));
                    long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(8);
                    boolean blocked=false;
                    while (!blocked && System.nanoTime()<deadline) {
                        jdbc.execute("select pg_stat_clear_snapshot()");
                        blocked=Boolean.TRUE.equals(jdbc.queryForObject("""
                                select exists(select 1 from pg_stat_activity where pg_backend_pid()=any(pg_blocking_pids(pid))
                                  and lower(query) like '%warehouses%for update%')
                                """,Boolean.class));
                        if (!blocked) java.util.concurrent.locks.LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(20));
                    }
                    assertThat(blocked).isTrue();
                    jdbc.update("delete from user_warehouse_access where user_id=? and warehouse_id=?",manager,a);
                    return response;
                });
                assertThat(waiting.get(10,TimeUnit.SECONDS)).isEqualTo(404);
            }
            assertThat(businessAudits(a,a,x,x)).isEqualTo(2);
        }
    }

    private void checkUnauthenticatedRoutes(long warehouse, long location, String token) throws Exception {
        String child=collection(warehouse)+"/"+location;
        expect(get(WAREHOUSES),null,token,401);
        expect(get(DETAIL,warehouse),null,token,401);
        expect(post(WAREHOUSES),warehouseBody(),token,401);
        expect(put(DETAIL,warehouse),edit(),token,401);
        expect(patch(STATUS,warehouse),change("INACTIVE",0),token,401);
        expect(get(collection(warehouse)),null,token,401);
        expect(get(child),null,token,401);
        expect(post(collection(warehouse)),locationBody(),token,401);
        expect(put(child),edit(),token,401);
        expect(patch(child+"/status"),change("INACTIVE",0),token,401);
    }

    private long businessAudits(long a,long b,long x,long y) {
        return jdbc.queryForObject("""
                select count(*) from audit_logs where (entity_type='WAREHOUSE' and entity_id in (?,?))
                  or (entity_type='LOCATION' and entity_id in (?,?))
                """,Long.class,""+a,""+b,""+x,""+y);
    }

    private Map<String,String> warehouseBody() { return Map.of("code",code+"-DENIED","name","Denied"); }
    private static Map<String,String> locationBody() { return Map.of("code","DENIED","name","Denied"); }
    private static Map<String,Object> edit() { return Map.of("name","Updated name","version",0); }
    private static String collection(long warehouse) { return WAREHOUSES+"/"+warehouse+"/locations"; }

    private long location(long warehouse) throws Exception {
        return expect(post(collection(warehouse)),Map.of("code","SHARED","name","Fixture location"),admin,201)
                .path("id").asLong();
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
