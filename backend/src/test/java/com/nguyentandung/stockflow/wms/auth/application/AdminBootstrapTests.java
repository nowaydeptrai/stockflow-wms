package com.nguyentandung.stockflow.wms.auth.application;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import com.nguyentandung.stockflow.wms.auth.domain.AccountStatus;
import com.nguyentandung.stockflow.wms.auth.infrastructure.AdminRepository;
import com.nguyentandung.stockflow.wms.system.application.SecurityAudit;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.security.crypto.password.PasswordEncoder;

class AdminBootstrapTests {
    private static final String PASSWORD = "bootstrap-test-password";
    private final MockEnvironment environment = new MockEnvironment();
    private final AdminRepository data = mock(AdminRepository.class);
    private final PermissionResolver permissions = mock(PermissionResolver.class);
    private final PasswordEncoder passwords = mock(PasswordEncoder.class);
    private final SecurityAudit audit = mock(SecurityAudit.class);
    private final AdminBootstrap bootstrap = new AdminBootstrap(environment, data, permissions, passwords, audit);

    @Test
    void disabledBootstrapDoesNotTouchDatabase() {
        bootstrap.run(null);
        verifyNoInteractions(data, permissions, passwords, audit);
    }

    @Test
    void missingOrReusedCredentialsFailWithoutWriting() {
        environment.setProperty("app.admin.bootstrap-enabled", "true");
        assertThatThrownBy(() -> bootstrap.run(null)).isInstanceOf(IllegalStateException.class);
        enable();
        environment.setProperty("spring.datasource.password", PASSWORD);
        assertThatThrownBy(() -> bootstrap.run(null)).isInstanceOf(IllegalStateException.class);
        verifyNoInteractions(data, passwords);
    }

    @Test
    void firstStartupCreatesAndAuditsAdministratorAndSecondPreservesIt() {
        enable();
        when(data.lockAdministration()).thenReturn(4L);
        when(data.userIdByUsername("dedicated-admin")).thenReturn(Optional.empty(), Optional.of(9L));
        when(passwords.encode(PASSWORD)).thenReturn("encoded-test-value");
        when(data.create("dedicated-admin", "encoded-test-value", AccountStatus.ACTIVE, null)).thenReturn(9L);
        when(permissions.resolveAccount(9L)).thenReturn(new AuthorizationGrants(List.of("ADMIN"), List.of()));

        bootstrap.run(null);
        bootstrap.run(null);

        verify(data).create("dedicated-admin", "encoded-test-value", AccountStatus.ACTIVE, null);
        verify(data).replaceRoles(9L, Set.of(4L));
        verify(passwords).encode(PASSWORD);
        verify(audit).recordAdministration(isNull(), eq("ADMIN_BOOTSTRAPPED"), eq("USER"), eq("9"), anyMap(), anyMap());
    }

    @Test
    void ordinaryAccountIsNeverPromoted() {
        enable();
        when(data.userIdByUsername("dedicated-admin")).thenReturn(Optional.of(9L));
        when(permissions.resolveAccount(9L)).thenReturn(new AuthorizationGrants(List.of("VIEWER"), List.of()));
        assertThatThrownBy(() -> bootstrap.run(null)).isInstanceOf(IllegalStateException.class);
        verify(data, never()).replaceRoles(anyLong(), anySet());
        verifyNoInteractions(passwords, audit);
    }

    @Test
    void secondAdministratorCannotBeCreatedThroughBootstrap() {
        enable();
        when(data.userIdByUsername("dedicated-admin")).thenReturn(Optional.empty());
        when(data.countActiveAdministrators()).thenReturn(1L);
        assertThatThrownBy(() -> bootstrap.run(null)).isInstanceOf(IllegalStateException.class);
        verifyNoInteractions(passwords, audit);
    }

    private void enable() {
        environment.setProperty("app.admin.bootstrap-enabled", "true");
        environment.setProperty("app.admin.username", "dedicated-admin");
        environment.setProperty("app.admin.password", PASSWORD);
    }
}
