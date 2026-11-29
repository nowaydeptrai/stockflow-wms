package com.nguyentandung.stockflow.wms.auth.application;

import static org.springframework.http.HttpStatus.BAD_REQUEST;
import static org.springframework.http.HttpStatus.CONFLICT;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import com.nguyentandung.stockflow.wms.auth.infrastructure.AdminRepository;
import com.nguyentandung.stockflow.wms.auth.infrastructure.UserWarehouseAccessRepository;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

@Component
class AdministrationPolicy {
    static final String ADMIN = "ADMIN";
    private final AdminRepository data;
    private final PermissionResolver resolver;
    private final UserWarehouseAccessRepository assignments;

    AdministrationPolicy(AdminRepository data, PermissionResolver resolver, UserWarehouseAccessRepository assignments) {
        this.data = data;
        this.resolver = resolver;
        this.assignments = assignments;
    }

    Actor begin(String permission) {
        var principal = WarehouseAccessService.currentPrincipal();
        long adminRole = data.lockAdministration();
        var grants = resolver.resolveSession(principal).orElseThrow(AuthenticationRejected::new);
        var actor = new Actor(principal.userId(), adminRole, grants);
        actor.require(permission);
        return actor;
    }

    AuthorizationGrants validateTarget(Actor actor, long targetId) {
        var target = resolver.resolveAccount(targetId);
        actor.requireDelegation(target.roles(), target.permissions());
        if (!actor.grants().hasGlobalWarehouseAccess()
                && !Set.copyOf(assignments.findActiveWarehouseIds(actor.id(), false))
                        .containsAll(assignments.findActiveWarehouseIds(targetId, false))) {
            throw new AccessDeniedException("Administrative warehouse scope exceeded");
        }
        return target;
    }

    void protectLastAdministrator(boolean removingActiveAdministrator) {
        if (removingActiveAdministrator && data.countActiveAdministrators() <= 1) {
            throw new ResponseStatusException(CONFLICT, "The last active administrator must be retained");
        }
    }

    static Set<Long> distinctIds(List<Long> values) {
        var unique = new LinkedHashSet<>(values);
        if (unique.size() != values.size()) {
            throw new ResponseStatusException(BAD_REQUEST);
        }
        return unique;
    }

    record Actor(long id, long adminRoleId, AuthorizationGrants grants) {
        void require(String permission) {
            if (!grants.permissions().contains(permission)) {
                throw new AccessDeniedException("Administrative permission required");
            }
        }

        void requireOther(long target) {
            if (id == target) {
                throw new AccessDeniedException("Self-administration denied");
            }
        }

        void requireDelegation(Collection<String> roles, Collection<String> permissions) {
            if ((roles.contains(ADMIN) && !grants.roles().contains(ADMIN))
                    || !grants.permissions().containsAll(permissions)) {
                throw new AccessDeniedException("Administrative delegation denied");
            }
        }
    }
}
