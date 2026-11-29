package com.nguyentandung.stockflow.wms.auth.application;

import static com.nguyentandung.stockflow.wms.auth.application.AdminModels.*;
import static com.nguyentandung.stockflow.wms.auth.application.AdministrationPolicy.ADMIN;
import static org.springframework.http.HttpStatus.BAD_REQUEST;
import static org.springframework.http.HttpStatus.CONFLICT;
import static org.springframework.http.HttpStatus.NOT_FOUND;

import java.util.List;
import java.util.Map;
import java.util.Set;

import com.nguyentandung.stockflow.wms.auth.domain.AccountStatus;
import com.nguyentandung.stockflow.wms.auth.infrastructure.AdminRepository;
import com.nguyentandung.stockflow.wms.auth.infrastructure.UserWarehouseAccessRepository;
import com.nguyentandung.stockflow.wms.system.application.SecurityAudit;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class UserAdministrationService {
    private final AdminRepository data;
    private final AdministrationPolicy policy;
    private final UserWarehouseAccessRepository assignments;
    private final WarehouseAssignmentService warehouses;
    private final PasswordEncoder passwords;
    private final SecurityAudit audit;

    UserAdministrationService(AdminRepository data, AdministrationPolicy policy, UserWarehouseAccessRepository assignments,
            WarehouseAssignmentService warehouses, PasswordEncoder passwords, SecurityAudit audit) {
        this.data = data;
        this.policy = policy;
        this.assignments = assignments;
        this.warehouses = warehouses;
        this.passwords = passwords;
        this.audit = audit;
    }

    @PreAuthorize("hasAuthority('USER_READ')")
    @Transactional(readOnly = true)
    public UserPage list(String search, AccountStatus status, long role, long warehouse, int page, int size) {
        return data.search(search, status, role, warehouse, page, size);
    }

    @PreAuthorize("hasAuthority('USER_READ')")
    @Transactional(readOnly = true)
    public UserDetails get(long id) {
        return details(account(id, false));
    }

    @PreAuthorize("hasAuthority('USER_CREATE')")
    @Transactional
    public UserDetails create(CreateUser request) {
        var actor = policy.begin("USER_CREATE");
        validateStatus(request.status());
        var roleIds = AdministrationPolicy.distinctIds(request.roleIds());
        var warehouseIds = AdministrationPolicy.distinctIds(request.warehouseIds());
        if (!roleIds.isEmpty()) {
            actor.require("USER_ROLE_ASSIGN");
            validateRoles(actor, roleIds);
        }
        if (!warehouseIds.isEmpty()) {
            actor.require("WAREHOUSE_ACCESS_MANAGE");
            actor.require(AuthorizationGrants.GLOBAL_WAREHOUSE_ACCESS);
        }
        String hash = hash(request.password());
        long id;
        try {
            id = data.create(request.username(), hash, request.status(), actor.id());
        } catch (DuplicateKeyException exception) {
            throw new ResponseStatusException(CONFLICT, "Username is already in use");
        }
        data.replaceRoles(id, roleIds);
        if (!warehouseIds.isEmpty()) {
            warehouses.replace(id, warehouseIds);
        }
        auditUser(actor.id(), id, "USER_CREATED", Map.of(), Map.of("username", request.username(),
                "status", request.status().name(), "roleIds", roleIds));
        return details(account(id, false));
    }

    @PreAuthorize("hasAuthority('USER_UPDATE')")
    @Transactional
    public UserDetails update(long id, UpdateUser request) {
        var actor = policy.begin("USER_UPDATE");
        var before = account(id, true);
        policy.validateTarget(actor, id);
        if (!before.username().equals(request.username())) {
            try {
                data.rename(id, request.username(), actor.id());
            } catch (DuplicateKeyException exception) {
                throw new ResponseStatusException(CONFLICT, "Username is already in use");
            }
            auditUser(actor.id(), id, "USER_UPDATED", Map.of("username", before.username()),
                    Map.of("username", request.username()));
        }
        return details(account(id, false));
    }

    @PreAuthorize("hasAuthority('USER_STATUS_MANAGE')")
    @Transactional
    public UserDetails status(long id, AccountStatus requested) {
        var actor = policy.begin("USER_STATUS_MANAGE");
        validateStatus(requested);
        var before = account(id, true);
        var grants = policy.validateTarget(actor, id);
        if (before.status() != requested) {
            policy.protectLastAdministrator(before.status() == AccountStatus.ACTIVE
                    && requested == AccountStatus.INACTIVE && grants.roles().contains(ADMIN));
            data.changeStatus(id, requested, actor.id());
            auditUser(actor.id(), id, requested == AccountStatus.ACTIVE ? "USER_ACTIVATED" : "USER_DEACTIVATED",
                    Map.of("status", before.status().name()), Map.of("status", requested.name()));
        }
        return details(account(id, false));
    }

    @PreAuthorize("hasAuthority('USER_ROLE_ASSIGN')")
    @Transactional
    public UserDetails roles(long id, List<Long> requested) {
        var actor = policy.begin("USER_ROLE_ASSIGN");
        var target = account(id, true);
        var grants = policy.validateTarget(actor, id);
        var roleIds = AdministrationPolicy.distinctIds(requested);
        var before = data.userRoles(id).stream().map(RoleSummary::id).toList();
        if (!roleIds.equals(Set.copyOf(before))) {
            policy.protectLastAdministrator(target.status() == AccountStatus.ACTIVE && grants.roles().contains(ADMIN)
                    && !roleIds.contains(actor.adminRoleId()));
            actor.requireOther(id);
            validateRoles(actor, roleIds);
            data.replaceRoles(id, roleIds);
            auditUser(actor.id(), id, "USER_ROLES_CHANGED", Map.of("roleIds", before), Map.of("roleIds", roleIds));
        }
        return details(target);
    }

    @PreAuthorize("hasAuthority('USER_PASSWORD_RESET')")
    @Transactional
    public void resetPassword(long id, String password) {
        var actor = policy.begin("USER_PASSWORD_RESET");
        actor.requireOther(id);
        account(id, true);
        policy.validateTarget(actor, id);
        data.resetPassword(id, hash(password), actor.id());
        auditUser(actor.id(), id, "USER_PASSWORD_RESET", Map.of(), Map.of("sessionsRevoked", true));
    }

    @PreAuthorize("hasAuthority('USER_UNLOCK')")
    @Transactional
    public UserDetails unlock(long id) {
        var actor = policy.begin("USER_UNLOCK");
        actor.requireOther(id);
        var before = account(id, true);
        policy.validateTarget(actor, id);
        data.unlock(id, actor.id());
        var after = account(id, false);
        auditUser(actor.id(), id, "USER_UNLOCKED", Map.of("status", before.status().name(),
                "temporaryLockPresent", before.lockedUntil() != null), Map.of("status", after.status().name(),
                "temporaryLockPresent", false));
        return details(after);
    }

    @PreAuthorize("hasAuthority('USER_READ') and hasAuthority('WAREHOUSE_ACCESS_MANAGE') and hasAuthority('WAREHOUSE_ACCESS_GLOBAL')")
    @Transactional(readOnly = true)
    public List<WarehouseAssignment> warehouseAssignments(long id) {
        account(id, false);
        return readAssignments(id);
    }

    @PreAuthorize("hasAuthority('WAREHOUSE_ACCESS_MANAGE') and hasAuthority('WAREHOUSE_ACCESS_GLOBAL')")
    @Transactional
    public List<WarehouseAssignment> replaceWarehouses(long id, List<Long> requested) {
        var actor = policy.begin("WAREHOUSE_ACCESS_MANAGE");
        actor.require(AuthorizationGrants.GLOBAL_WAREHOUSE_ACCESS);
        actor.requireOther(id);
        account(id, true);
        policy.validateTarget(actor, id);
        warehouses.replace(id, AdministrationPolicy.distinctIds(requested));
        return readAssignments(id);
    }

    private List<WarehouseAssignment> readAssignments(long id) {
        return assignments.findAssignments(id).stream().map(a ->
                new WarehouseAssignment(a.getId().warehouseId(), a.getAssignedBy(), a.getAssignedAt())).toList();
    }

    private UserSummary account(long id, boolean lock) {
        return data.user(id, lock).orElseThrow(() -> new ResponseStatusException(NOT_FOUND));
    }

    private UserDetails details(UserSummary account) {
        return new UserDetails(account, data.userRoles(account.id()));
    }

    private void validateRoles(AdministrationPolicy.Actor actor, Set<Long> ids) {
        for (long id : ids) {
            var role = data.role(id).orElseThrow(() -> new ResponseStatusException(NOT_FOUND));
            actor.requireDelegation(List.of(role.code()), data.rolePermissions(id).stream().map(PermissionView::code).toList());
        }
    }

    private void validateStatus(AccountStatus status) {
        if (status == AccountStatus.LOCKED) {
            throw new ResponseStatusException(BAD_REQUEST);
        }
    }

    private String hash(String password) {
        if (password == null || password.length() > 72 || !AuthenticationService.validNewPassword(password)) {
            throw new ResponseStatusException(BAD_REQUEST);
        }
        return passwords.encode(password);
    }

    private void auditUser(long actor, long userId, String event, Map<String, ?> before, Map<String, ?> after) {
        audit.recordAdministration(actor, event, "USER", Long.toString(userId), before, after);
    }
}
