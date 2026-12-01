package com.nguyentandung.stockflow.wms;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

import com.nguyentandung.stockflow.wms.auth.application.SessionPrincipal;
import com.nguyentandung.stockflow.wms.warehouse.application.LocationModels.CreateLocation;
import com.nguyentandung.stockflow.wms.warehouse.application.LocationService;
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

@SpringBootTest(properties = "spring.application.name=stockflow-location-tests")
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class LocationIntegrationTests {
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
    void normalizesCodesWithinEachWarehouseAndProtectsOwnership() throws Exception {
        long a = create("A"), b = create("B");
        var first = expect(post(collection(a)), Map.of("code", "\u2003 a-01 ", "name", " Main %_ "), admin, 201);
        long id = first.path("id").asLong();
        assertThat(first.path("code").asText()).isEqualTo("A-01");
        assertThat(first.path("warehouseId").asLong()).isEqualTo(a);
        expect(post(collection(a)), Map.of("code", "a-01", "name", "Duplicate"), admin, 409);
        expect(post(collection(b)), Map.of("code", "a-01", "name", "Allowed"), admin, 201);
        jdbc.update("insert into locations(warehouse_id,code,name,deleted_at) values (?,' legacy ','Legacy',now())", a);
        expect(post(collection(a)), Map.of("code", "LEGACY", "name", "Reserved"), admin, 409);
        expect(get(collection(a) + "/" + id), null, admin, 200);
        expect(get(collection(b) + "/" + id), null, admin, 404);
        expect(put(collection(b) + "/" + id), Map.of("name", "Denied", "version", 0), admin, 404);
        expect(patch(collection(b) + "/" + id + "/status"), change("INACTIVE", 0), admin, 404);
        expect(post(collection(Long.MAX_VALUE)), Map.of("code", "A", "name", "Missing"), admin, 404);
        expect(put(collection(a) + "/" + id), Map.of("warehouseId", b, "name", "Denied", "version", 0), admin, 400);
        expect(put(collection(a) + "/" + id), Map.of("code", "RENAME", "name", "Denied", "version", 0), admin, 400);
        expect(post(collection(a)), Map.of("code", "bad code", "name", " "), admin, 400);
        expect(post(collection(a)), Map.of("code", "A".repeat(61), "name", "Name"), admin, 400);
        expect(post(collection(a)), Map.of("code", "A", "name", "A".repeat(161)), admin, 400);
        expect(post(collection(a)), Map.of("code", "A"), admin, 400);
        expect(get(collection(a)).param("sort", "warehouseId,asc"), null, admin, 400);
        expect(get(collection(a)).param("size", "101"), null, admin, 400);
        assertThat(expect(get(collection(a)).param("search", "%_").param("size", "1"), null, admin, 200)
                .path("totalElements").asLong()).isEqualTo(1);
        expect(post(collection(a)), Map.of("code", "A-02", "name", "Second"), admin, 201);
        assertThat(expect(get(collection(a)).param("search", "A-0").param("size", "1")
                .param("page", "1").param("sort", "code,asc"), null, admin, 200)
                .path("content").get(0).path("code").asText()).isEqualTo("A-02");
        var edited = expect(put(collection(a) + "/" + id), Map.of("name", " New name ", "version", 0), admin, 200);
        assertThat(edited.path("name").asText()).isEqualTo("New name");
        assertThat(edited.path("version").asLong()).isEqualTo(1);
        expect(put(collection(a) + "/" + id), Map.of("name", "Stale", "version", 0), admin, 409);
        expect(delete(collection(a) + "/" + id), null, admin, 405);
    }

    @Test
    void enforcesPermissionScopeAndCurrentGrantAndAssignmentRevocation() throws Exception {
        long a = create("A"), b = create("B");
        long id = location(a,"SHARED"), other = location(b,"SHARED");
        long viewer = account("VIEWER");
        long manager = account("WAREHOUSE_MANAGER");
        String viewToken = login(viewer), manageToken = login(manager);
        expect(get(collection(a)), null, null, 401);
        expect(get(collection(a)), null, login(account(null)), 403);
        expect(get(collection(a)), null, viewToken, 404);
        for (long user : List.of(viewer,manager)) {
            expect(put(ASSIGNMENT,user), Map.of("warehouseIds",List.of(a)),admin,200);
        }
        var page = expect(get(collection(a)).param("status","ALL").param("search","SHARED").param("size","1"),
                null,viewToken,200);
        assertThat(page.path("totalElements").asInt()).isEqualTo(1);
        assertThat(page.path("content").get(0).path("id").asLong()).isEqualTo(id);
        expect(get(collection(b)).param("search","SHARED"),null,viewToken,404);
        expect(get(collection(b)+"/"+other),null,manageToken,404);
        expect(put(collection(b)+"/"+other),Map.of("name","Denied","version",0),manageToken,404);
        expect(post(collection(a)),Map.of("code","DENIED","name","Denied"),viewToken,403);
        expect(patch(collection(a)+"/"+id+"/status"),change("INACTIVE",0),viewToken,403);
        expect(put(collection(a)+"/"+id),Map.of("name","Assigned edit","version",0),manageToken,200);
        expect(put(ASSIGNMENT,viewer),Map.of("warehouseIds",List.of()),admin,200);
        expect(get(collection(a)),null,viewToken,404);
        jdbc.update("delete from user_roles where user_id=?",manager);
        expect(get(collection(a)),null,manageToken,403);
    }

    @Test
    void gatesInactiveParentsWithoutRewritingIndependentLocationStatus() throws Exception {
        long a=create("LIFE");
        long id=location(a,"ACTIVE"), retired=location(a,"RETIRED");
        String child=collection(a)+"/"+retired;
        expect(patch(child+"/status"),change("INACTIVE",0),admin,200);
        expect(patch(child+"/status"),change("ACTIVE",0),admin,409);
        assertThat(expect(get(collection(a)).param("status","INACTIVE"),null,admin,200)
                .path("totalElements").asLong()).isEqualTo(1);
        expect(patch(STATUS,a),change("INACTIVE",0),admin,200);
        assertThat(expect(get(collection(a)+"/"+id),null,admin,200).path("status").asText()).isEqualTo("ACTIVE");
        expect(get(collection(a)).param("status","ALL"),null,admin,200);
        expect(post(collection(a)),Map.of("code","DENIED","name","Denied"),admin,409);
        expect(patch(child+"/status"),change("ACTIVE",1),admin,409);
        expect(put(child),Map.of("name","Denied","version",1),admin,409);
        expect(patch(STATUS,a),change("ACTIVE",1),admin,200);
        assertThat(expect(get(child),null,admin,200).path("status").asText()).isEqualTo("INACTIVE");
        expect(patch(child+"/status"),change("ACTIVE",1),admin,200);
        var audits=jdbc.queryForList("""
                select action,actor_id,after_values->>'warehouseId' as warehouse from audit_logs
                where entity_type='LOCATION' and entity_id=? order by id
                """,""+retired);
        assertThat(audits).extracting(row -> row.get("action"))
                .containsExactly("LOCATION_CREATED","LOCATION_DEACTIVATED","LOCATION_ACTIVATED");
        assertThat(audits).allSatisfy(row -> {
            assertThat(row.get("actor_id")).isEqualTo(actorId);
            assertThat(row.get("warehouse")).isEqualTo(""+a);
        });
    }

    @Test
    void protectsLocationStockReservationsAndDocumentLinesIncludingBothTransferEnds() throws Exception {
        long a=create("A"), b=create("B"), id=location(a,"STOCK"), other=location(b,"DESTINATION");
        String status=collection(a)+"/"+id+"/status";
        long unit=jdbc.queryForObject("insert into units(code,name) values (?,?) returning id",Long.class,code,code);
        long product=jdbc.queryForObject("insert into products(sku,name,base_unit_id) values (?,?,?) returning id",
                Long.class,code,code,unit);
        long balance=jdbc.queryForObject("""
                insert into stock_balances(warehouse_id,location_id,product_id,quantity_on_hand)
                values (?,?,?,1) returning id
                """,Long.class,a,id,product);
        expect(patch(status),change("INACTIVE",0),admin,409);
        jdbc.update("update stock_balances set quantity_on_hand=0 where id=?",balance);
        long customer=jdbc.queryForObject("insert into customers(code,name) values (?,?) returning id",Long.class,code,code);
        long sale=jdbc.queryForObject("insert into sales_orders(code,customer_id) values (?,?) returning id",Long.class,code,customer);
        long line=jdbc.queryForObject("""
                insert into sales_order_items(sales_order_id,product_id,quantity,unit_price) values (?,?,1,0)
                returning id
                """,Long.class,sale,product);
        long reservation=jdbc.queryForObject("""
                insert into stock_reservations(stock_balance_id,sales_order_item_id,product_id,quantity)
                values (?,?,?,1) returning id
                """,Long.class,balance,line,product);
        expect(patch(status),change("INACTIVE",0),admin,409);
        jdbc.update("update stock_reservations set status='RELEASED' where id=?",reservation);
        long supplier=jdbc.queryForObject("insert into suppliers(code,name) values (?,?) returning id",Long.class,code,code);
        long receipt=jdbc.queryForObject("insert into goods_receipts(code,warehouse_id,supplier_id) values (?,?,?) returning id",
                Long.class,code,a,supplier);
        long receiptLine=jdbc.queryForObject("""
                insert into goods_receipt_items(goods_receipt_id,warehouse_id,location_id,product_id,quantity,unit_cost)
                values (?,?,?,?,1,0) returning id
                """,Long.class,receipt,a,id,product);
        expect(patch(status),change("INACTIVE",0),admin,409);
        for (String state : List.of("PENDING_APPROVAL","CONFIRMED","COMPLETED")) {
            jdbc.update("update goods_receipts set status=? where id=?",state,receipt);
        }
        jdbc.update("""
                insert into stock_movements(movement_type,product_id,warehouse_id,location_id,quantity,unit_cost,
                    ref_type,ref_id,ref_line_id,posting_key,created_by)
                values ('RECEIPT',?,?,?,1,0,'GOODS_RECEIPT',?,?,?,?)
                """,product,a,id,receipt,receiptLine,code,actorId);
        long issue=jdbc.queryForObject("insert into goods_issues(code,warehouse_id) values (?,?) returning id",Long.class,code,a);
        jdbc.update("""
                insert into goods_issue_items(goods_issue_id,warehouse_id,location_id,product_id,quantity,unit_cost)
                values (?,?,?,?,1,0)
                """,issue,a,id,product);
        expect(patch(status),change("INACTIVE",0),admin,409);
        jdbc.update("update goods_issues set status='CANCELLED' where id=?",issue);
        long adjustment=jdbc.queryForObject("""
                insert into stock_adjustments(code,warehouse_id,reason) values (?,?,'Verification') returning id
                """,Long.class,code,a);
        jdbc.update("""
                insert into stock_adjustment_items(stock_adjustment_id,warehouse_id,location_id,product_id,system_quantity,counted_quantity)
                values (?,?,?,?,0,0)
                """,adjustment,a,id,product);
        expect(patch(status),change("INACTIVE",0),admin,409);
        jdbc.update("update stock_adjustments set status='CANCELLED' where id=?",adjustment);
        long transfer=jdbc.queryForObject("""
                insert into stock_transfers(code,source_warehouse_id,destination_warehouse_id) values (?,?,?) returning id
                """,Long.class,code,a,b);
        jdbc.update("""
                insert into stock_transfer_items(stock_transfer_id,source_warehouse_id,destination_warehouse_id,
                    source_location_id,destination_location_id,product_id,quantity) values (?,?,?,?,?,?,1)
                """,transfer,a,b,id,other,product);
        expect(patch(status),change("INACTIVE",0),admin,409);
        expect(patch(collection(b)+"/"+other+"/status"),change("INACTIVE",0),admin,409);
        jdbc.update("update stock_transfers set status='CANCELLED' where id=?",transfer);
        expect(patch(status),change("INACTIVE",0),admin,200);
        assertThat(jdbc.queryForObject("select count(*) from stock_movements where location_id=?",Integer.class,id)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from goods_receipt_items where id=?",Integer.class,receiptLine)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from stock_balances where id=?",Integer.class,balance)).isEqualTo(1);
    }

    @Test
    void serializesDuplicatesUpdatesAndStatusChanges() throws Exception {
        long warehouse=create("CONCURRENT");
        String path=collection(warehouse);
        assertThat(race(() -> status(post(path),Map.of("code","A-01","name","Left"),admin),
                () -> status(post(path),Map.of("code","a-01","name","Right"),admin))).containsExactlyInAnyOrder(201,409);
        long id=jdbc.queryForObject("select id from locations where warehouse_id=?",Long.class,warehouse);
        assertThat(race(() -> status(put(path+"/"+id),Map.of("name","First edit","version",0),admin),
                () -> status(put(path+"/"+id),Map.of("name","Second edit","version",0),admin))).containsExactlyInAnyOrder(200,409);
        assertThat(race(() -> status(patch(path+"/"+id+"/status"),change("INACTIVE",1),admin),
                () -> status(patch(path+"/"+id+"/status"),change("INACTIVE",1),admin))).containsExactlyInAnyOrder(200,409);
        assertThat(jdbc.queryForObject("select version from locations where id=?",Long.class,id)).isEqualTo(2);
        assertThat(jdbc.queryForList("""
                select action from audit_logs where entity_type='LOCATION' and entity_id=? order by id
                """,String.class,""+id)).containsExactly("LOCATION_CREATED","LOCATION_UPDATED","LOCATION_DEACTIVATED");
    }

    @Test
    void coordinatesWarehouseDeactivationWithLocationCreateAndActivate() throws Exception {
        long a=create("CREATE-RACE"), b=create("ACTIVATE-RACE");
        var creation=race(() -> status(post(collection(a)),Map.of("code","RACE","name","Race"),admin),
                () -> status(patch(STATUS,a),change("INACTIVE",0),admin));
        assertThat(creation).isIn(List.of(201,200),List.of(409,200));
        assertThat(jdbc.queryForObject("select count(*) from locations where warehouse_id=?",Integer.class,a))
                .isEqualTo(creation.getFirst()==201?1:0);
        long id=location(b,"RACE");
        String path=collection(b)+"/"+id+"/status";
        expect(patch(path),change("INACTIVE",0),admin,200);
        var activation=race(() -> status(patch(path),change("ACTIVE",1),admin),
                () -> status(patch(STATUS,b),change("INACTIVE",0),admin));
        assertThat(activation).isIn(List.of(200,200),List.of(409,200));
        assertThat(jdbc.queryForObject("select status from locations where id=?",String.class,id))
                .isEqualTo(activation.getFirst()==200?"ACTIVE":"INACTIVE");
    }

    @Test
    void rollsBackLocationAndAuditTogether() throws Exception {
        long warehouse=create("ROLLBACK");
        var context=SecurityContextHolder.createEmptyContext();
        context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                new SessionPrincipal(actorId,UUID.randomUUID(),0,
                        new com.nguyentandung.stockflow.wms.auth.application.AuthorizationGrants(
                                List.of("ADMIN"),List.of("LOCATION_MANAGE","WAREHOUSE_ACCESS_GLOBAL"))),
                null,List.of(new SimpleGrantedAuthority("LOCATION_MANAGE"))));
        SecurityContextHolder.setContext(context);
        var id=new long[1];
        try {
            assertThatThrownBy(() -> transactions.executeWithoutResult(state -> {
                id[0]=locations.create(warehouse,new CreateLocation(code,"Rollback")).id();
                throw new IllegalStateException("rollback");
            })).isInstanceOf(IllegalStateException.class).hasMessage("rollback");
        } finally {
            SecurityContextHolder.clearContext();
        }
        assertThat(id[0]).isPositive();
        assertThat(jdbc.queryForObject("select count(*) from locations where id=?",Integer.class,id[0])).isZero();
        assertThat(jdbc.queryForObject("select count(*) from audit_logs where entity_type='LOCATION' and entity_id=?",
                Integer.class,""+id[0])).isZero();
    }

    private static String collection(long warehouse) {
        return WAREHOUSES + "/" + warehouse + "/locations";
    }

    private long location(long warehouse, String locationCode) throws Exception {
        return expect(post(collection(warehouse)),Map.of("code",locationCode,"name","Location"),admin,201).path("id").asLong();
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
