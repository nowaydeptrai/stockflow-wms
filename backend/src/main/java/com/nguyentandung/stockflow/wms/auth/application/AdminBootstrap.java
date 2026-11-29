package com.nguyentandung.stockflow.wms.auth.application;

import java.util.Map;
import java.util.Set;

import com.nguyentandung.stockflow.wms.auth.domain.AccountStatus;
import com.nguyentandung.stockflow.wms.auth.infrastructure.AdminRepository;
import com.nguyentandung.stockflow.wms.system.application.SecurityAudit;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.core.env.Environment;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class AdminBootstrap implements ApplicationRunner {
    private final Environment environment;
    private final AdminRepository data;
    private final PermissionResolver permissions;
    private final PasswordEncoder passwords;
    private final SecurityAudit audit;

    AdminBootstrap(Environment environment, AdminRepository data, PermissionResolver permissions,
            PasswordEncoder passwords, SecurityAudit audit) {
        this.environment = environment;
        this.data = data;
        this.permissions = permissions;
        this.passwords = passwords;
        this.audit = audit;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (!environment.getProperty("app.admin.bootstrap-enabled", Boolean.class, false)) {
            return;
        }
        String username = environment.getProperty("app.admin.username");
        String password = environment.getProperty("app.admin.password");
        if (username == null || username.isBlank() || username.length() > 80 || password == null
                || password.length() > 72 || !AuthenticationService.validNewPassword(password)
                || password.equals(environment.getProperty("spring.datasource.password"))) {
            throw new IllegalStateException("Administrator bootstrap requires valid dedicated credentials");
        }
        long adminRole = data.lockAdministration();
        var existing = data.userIdByUsername(username);
        if (existing.isPresent()) {
            if (!permissions.resolveAccount(existing.get()).roles().contains(AdministrationPolicy.ADMIN)) {
                throw new IllegalStateException("Administrator bootstrap username belongs to an existing account");
            }
            return;
        }
        if (data.countActiveAdministrators() != 0) {
            throw new IllegalStateException("Administrator bootstrap requires an uninitialized administrator account");
        }
        long id = data.create(username, passwords.encode(password), AccountStatus.ACTIVE, null);
        data.replaceRoles(id, Set.of(adminRole));
        audit.recordAdministration(null, "ADMIN_BOOTSTRAPPED", "USER", Long.toString(id),
                Map.of(), Map.of("username", username, "role", AdministrationPolicy.ADMIN));
    }
}
