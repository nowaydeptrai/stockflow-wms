package com.nguyentandung.stockflow.wms;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import com.nguyentandung.stockflow.wms.auth.application.WarehouseAccessService;
import com.nguyentandung.stockflow.wms.auth.application.WarehouseAssignmentService;
import com.nguyentandung.stockflow.wms.auth.domain.UserWarehouseAccessId;
import com.nguyentandung.stockflow.wms.auth.infrastructure.UserWarehouseAccessRepository;
import com.nguyentandung.stockflow.wms.warehouse.domain.Warehouse;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestComponent;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest
@AutoConfigureMockMvc
@Import({TestcontainersConfiguration.class, AuthorizationIntegrationTests.ProbeConfiguration.class})
class AuthorizationIntegrationTests {
    private static final String AUTH = "/api/v1/auth";
    private static final String PROBE = "/test/authorization";
    private static final String PASSWORD = "authorization-fixture";
    private static final AtomicInteger CLIENTS = new AtomicInteger();

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired PasswordEncoder passwords;
    @Autowired JsonMapper json;
    @Autowired UserWarehouseAccessRepository assignments;
    long first;
    long second;
    long inactive;
    long deleted;

    @BeforeEach
    void createWarehouseFixtures() {
        first = warehouse("ACTIVE");
        second = warehouse("ACTIVE");
        inactive = warehouse("INACTIVE");
        deleted = warehouse("ACTIVE");
        jdbc.update("update warehouses set deleted_at=now() where id=?", deleted);
    }

    @Test
    void requiresPermissionAndWarehouseScopeAtServiceBoundary() throws Exception {
        var viewer = user("VIEWER");
        assign(viewer.id(), first, viewer.id());
        String token = login(viewer);
        mvc.perform(get(PROBE + "/warehouse/{id}", first)).andExpect(status().isUnauthorized());
        mvc.perform(bearer(get(PROBE + "/warehouse/{id}", first), token)).andExpect(status().isOk());
        mvc.perform(bearer(get(PROBE + "/warehouse/{id}", second), token)).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.success").value(false));
        mvc.perform(bearer(get(PROBE + "/warehouse/{id}", Long.MAX_VALUE), token)).andExpect(status().isForbidden());
        mvc.perform(bearer(get(PROBE + "/write"), token)).andExpect(status().isForbidden());
    }

    @Test
    void unionsPermissionsAndDeduplicatesThemForMultipleRoles() throws Exception {
        var user = user("WAREHOUSE_STAFF", "VIEWER");
        assign(user.id(), first, user.id());
        String token = login(user);
        var me = json.readTree(mvc.perform(bearer(get(AUTH + "/me"), token)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString()).path("data");
        assertThat(me.path("roles").valueStream().map(value -> value.asText()).toList())
                .containsExactly("VIEWER", "WAREHOUSE_STAFF");
        assertThat(me.path("permissions").valueStream().map(value -> value.asText()).toList())
                .doesNotHaveDuplicates().contains("PRODUCT_READ", "GOODS_RECEIPT_CREATE");
        mvc.perform(bearer(get(PROBE + "/write"), token)).andExpect(status().isOk());
    }

    @Test
    void authenticatesAccountWithNoRoleAndDeniesBusinessPermission() throws Exception {
        String token = login(user());
        mvc.perform(bearer(get(AUTH + "/me"), token)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.permissions").isEmpty())
                .andExpect(jsonPath("$.data.warehouseScope.warehouseIds").isEmpty());
        mvc.perform(bearer(get(PROBE + "/warehouses"), token)).andExpect(status().isForbidden());
    }

    @Test
    void sameTokenPicksUpPermissionGrantsAndRevocationsAfterCommit() throws Exception {
        var user = user("VIEWER");
        String role = "custom-" + UUID.randomUUID();
        jdbc.update("insert into roles(code,name) values (?,?)", role, role);
        addRole(user.id(), role);
        String token = login(user);
        mvc.perform(bearer(get(PROBE + "/write"), token)).andExpect(status().isForbidden());
        jdbc.update("""
                insert into role_permissions(role_id, permission_id)
                select r.id, p.id from roles r cross join permissions p where r.code=? and p.code='GOODS_RECEIPT_CREATE'
                """, role);
        mvc.perform(bearer(get(PROBE + "/write"), token)).andExpect(status().isOk());
        jdbc.update("delete from role_permissions where role_id=(select id from roles where code=?)", role);
        mvc.perform(bearer(get(PROBE + "/write"), token)).andExpect(status().isForbidden());
        jdbc.update("update users set status='INACTIVE' where id=?", user.id());
        mvc.perform(bearer(get(PROBE + "/write"), token)).andExpect(status().isUnauthorized());
    }

    @ParameterizedTest
    @ValueSource(strings = {"ACCOUNTANT", "VIEWER"})
    void assignedWarehouseScopeFiltersListsAndRequiresBothTransferEndpoints(String role) throws Exception {
        var account = user(role);
        String token = login(account);
        mvc.perform(bearer(get(PROBE + "/warehouses"), token)).andExpect(status().isOk())
                .andExpect(jsonPath("$").isEmpty());
        assign(account.id(), first, account.id());
        assign(account.id(), inactive, account.id());
        mvc.perform(bearer(get(PROBE + "/warehouses"), token)).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1)).andExpect(jsonPath("$[0]").value(first));
        mvc.perform(bearer(get(PROBE + "/transfer/{source}/{destination}", first, second), token))
                .andExpect(status().isForbidden());
        assign(account.id(), second, account.id());
        mvc.perform(bearer(get(PROBE + "/transfer/{source}/{destination}", first, second), token))
                .andExpect(status().isOk());
        jdbc.update("delete from user_warehouse_access where user_id=? and warehouse_id=?", account.id(), first);
        mvc.perform(bearer(get(PROBE + "/warehouses"), token)).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1)).andExpect(jsonPath("$[0]").value(second));
    }

    @Test
    void globalPermissionCoversActiveWarehousesAndRejectsUnavailableOnes() throws Exception {
        var admin = user("ADMIN");
        String token = login(admin);
        mvc.perform(bearer(get(AUTH + "/me"), token)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.warehouseScope.globalAccess").value(true));
        mvc.perform(bearer(get(PROBE + "/warehouse/{id}", first), token)).andExpect(status().isOk());
        mvc.perform(bearer(get(PROBE + "/warehouse/{id}", second), token)).andExpect(status().isOk());
        mvc.perform(bearer(get(PROBE + "/warehouse/{id}", inactive), token)).andExpect(status().isForbidden());
        mvc.perform(bearer(get(PROBE + "/warehouse/{id}", deleted), token)).andExpect(status().isForbidden());
    }

    @Test
    void internalAssignmentIsProtectedAuditedAndRejectsDuplicateOrInvalidReferences() throws Exception {
        var admin = user("ADMIN");
        var viewer = user("VIEWER");
        String adminToken = login(admin);
        String viewerToken = login(viewer);
        String path = PROBE + "/assign/{account}/{warehouse}";
        mvc.perform(bearer(post(path, viewer.id(), first), viewerToken)).andExpect(status().isForbidden());
        mvc.perform(bearer(post(path, admin.id(), first), adminToken)).andExpect(status().isForbidden());
        mvc.perform(bearer(post(path, viewer.id(), inactive), adminToken)).andExpect(status().isNotFound());
        mvc.perform(bearer(post(path, viewer.id(), first), adminToken)).andExpect(status().isOk());
        mvc.perform(bearer(post(path, viewer.id(), first), adminToken)).andExpect(status().isConflict());
        var mapped = assignments.findById(new UserWarehouseAccessId(viewer.id(), first)).orElseThrow();
        assertThat(mapped.getAssignedBy()).isEqualTo(admin.id());
        assertThat(mapped.getAssignedAt()).isNotNull();
        mvc.perform(bearer(get(PROBE + "/warehouse/{id}", first), viewerToken)).andExpect(status().isOk());
        mvc.perform(bearer(delete(path, viewer.id(), first), adminToken)).andExpect(status().isOk());
        mvc.perform(bearer(get(PROBE + "/warehouse/{id}", first), viewerToken)).andExpect(status().isForbidden());
        assertThat(jdbc.queryForList("""
                select action from audit_logs where actor_id=? and entity_type='USER_WAREHOUSE_ACCESS'
                and entity_id=? order by id
                """, String.class, admin.id(), viewer.id() + ":" + first))
                .containsExactly("AUTH_WAREHOUSE_ACCESS_ASSIGNED", "AUTH_WAREHOUSE_ACCESS_REMOVED");
    }

    @Test
    void databaseRejectsDuplicateAssignmentsAndDanglingReferences() {
        var user = user();
        assign(user.id(), first, user.id());
        assertThatThrownBy(() -> assign(user.id(), first, user.id())).isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> assign(user.id(), Long.MAX_VALUE, user.id()))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> assign(user.id(), second, Long.MAX_VALUE))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> assign(Long.MAX_VALUE, second, user.id()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    private long warehouse(String status) {
        return jdbc.queryForObject("insert into warehouses(code,name,status) values (?, ?, ?) returning id",
                Long.class, UUID.randomUUID().toString(), "Verification warehouse", status);
    }

    private Account user(String... roles) {
        String username = "authorization-" + UUID.randomUUID();
        long id = jdbc.queryForObject("insert into users(username,password_hash) values (?,?) returning id",
                Long.class, username, passwords.encode(PASSWORD));
        for (String role : roles) {
            addRole(id, role);
        }
        return new Account(id, username);
    }

    private void addRole(long userId, String code) {
        jdbc.update("insert into user_roles(user_id,role_id) select ?,id from roles where code=?", userId, code);
    }

    private void assign(long userId, long warehouseId, long actorId) {
        jdbc.update("insert into user_warehouse_access(user_id,warehouse_id,assigned_by) values (?,?,?)",
                userId, warehouseId, actorId);
    }

    private String login(Account account) throws Exception {
        var response = mvc.perform(post(AUTH + "/login").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("username", account.username(), "password", PASSWORD)))
                        .with(request -> {
                            request.setRemoteAddr("192.0.2." + CLIENTS.incrementAndGet());
                            return request;
                        }))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return json.readTree(response).path("data").path("accessToken").asText();
    }

    private MockHttpServletRequestBuilder bearer(MockHttpServletRequestBuilder request, String token) {
        return request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
    }

    record Account(long id, String username) {}

    @TestConfiguration(proxyBeanMethods = false)
    static class ProbeConfiguration {
        @Bean
        ProbeService probeService(WarehouseAccessService access, EntityManager entities) {
            return new ProbeService(access, entities);
        }

        @Bean
        ProbeController probeController(ProbeService service, WarehouseAssignmentService assignments) {
            return new ProbeController(service, assignments);
        }
    }

    static class ProbeService {
        private final WarehouseAccessService access;
        private final EntityManager entities;

        ProbeService(WarehouseAccessService access, EntityManager entities) {
            this.access = access;
            this.entities = entities;
        }

        @PreAuthorize("hasAuthority('WAREHOUSE_READ')")
        public void warehouse(long id) {
            access.requireAccess(id);
        }

        @PreAuthorize("hasAuthority('WAREHOUSE_READ')")
        public void transfer(long source, long destination) {
            access.requireAll(List.of(source, destination));
        }

        @PreAuthorize("hasAuthority('GOODS_RECEIPT_CREATE')")
        public void write() {}

        @Transactional(readOnly = true)
        @PreAuthorize("hasAuthority('WAREHOUSE_READ')")
        public List<Long> warehouses() {
            var criteria = entities.getCriteriaBuilder();
            var query = criteria.createQuery(Long.class);
            var warehouse = query.from(Warehouse.class);
            var id = warehouse.<Long>get("id");
            query.select(id).where(access.currentScope().restrict(id, criteria)).orderBy(criteria.asc(id));
            return entities.createQuery(query).getResultList();
        }
    }

    @TestComponent
    @RestController
    static class ProbeController {
        private final ProbeService service;
        private final WarehouseAssignmentService assignments;

        ProbeController(ProbeService service, WarehouseAssignmentService assignments) {
            this.service = service;
            this.assignments = assignments;
        }

        @GetMapping(PROBE + "/warehouse/{id}")
        public void warehouse(@PathVariable long id) {
            service.warehouse(id);
        }

        @GetMapping(PROBE + "/transfer/{source}/{destination}")
        public void transfer(@PathVariable long source, @PathVariable long destination) {
            service.transfer(source, destination);
        }

        @GetMapping(PROBE + "/write")
        public void write() {
            service.write();
        }

        @GetMapping(PROBE + "/warehouses")
        public List<Long> warehouses() {
            return service.warehouses();
        }

        @PostMapping(PROBE + "/assign/{account}/{warehouse}")
        public void assign(@PathVariable long account, @PathVariable long warehouse) {
            assignments.assign(account, warehouse);
        }

        @DeleteMapping(PROBE + "/assign/{account}/{warehouse}")
        public void remove(@PathVariable long account, @PathVariable long warehouse) {
            assignments.remove(account, warehouse);
        }
    }
}
