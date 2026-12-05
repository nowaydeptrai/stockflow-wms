package com.nguyentandung.stockflow.wms.auth.application;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

import com.nguyentandung.stockflow.wms.auth.infrastructure.RefreshTokenRepository;
import com.nguyentandung.stockflow.wms.auth.infrastructure.UserRepository;
import org.springframework.stereotype.Component;

@Component
public class PermissionResolver {
    private final UserRepository users;
    private final RefreshTokenRepository sessions;

    PermissionResolver(UserRepository users, RefreshTokenRepository sessions) {
        this.users = users;
        this.sessions = sessions;
    }

    public Optional<AuthorizationGrants> resolveSession(SessionPrincipal session) {
        var rows = sessions.findSessionRolePermissions(session.userId(), session.familyId(),
                session.securityVersion(), Instant.now());
        return rows.isEmpty() ? Optional.empty() : Optional.of(grants(rows));
    }

    public Optional<AuthorizationGrants> resolveEligibleAccount(long userId) {
        return users.findById(userId).filter(user -> user.canAuthenticate(Instant.now()))
                .map(user -> resolveAccount(userId));
    }

    AuthorizationGrants resolveAccount(long userId) {
        return grants(users.findRolePermissions(userId));
    }

    private AuthorizationGrants grants(List<UserRepository.RolePermission> rows) {
        var roles = rows.stream().map(UserRepository.RolePermission::getRoleCode)
                .filter(Objects::nonNull).distinct().sorted().toList();
        var permissions = rows.stream().map(UserRepository.RolePermission::getPermissionCode)
                .filter(Objects::nonNull).distinct().sorted().toList();
        return new AuthorizationGrants(roles, permissions);
    }
}
