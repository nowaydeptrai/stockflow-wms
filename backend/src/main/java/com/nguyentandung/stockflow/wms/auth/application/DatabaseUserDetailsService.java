package com.nguyentandung.stockflow.wms.auth.application;

import java.time.Instant;
import java.util.Collection;
import java.util.List;

import com.nguyentandung.stockflow.wms.auth.domain.AccountStatus;
import com.nguyentandung.stockflow.wms.auth.domain.User;
import com.nguyentandung.stockflow.wms.auth.infrastructure.UserRepository;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class DatabaseUserDetailsService implements UserDetailsService {
    private final UserRepository users;

    DatabaseUserDetailsService(UserRepository users) {
        this.users = users;
    }

    @Override
    @Transactional(noRollbackFor = UsernameNotFoundException.class)
    public AccountDetails loadUserByUsername(String username) {
        return users.lockByUsername(username).map(AccountDetails::new)
                .orElseThrow(() -> new UsernameNotFoundException("Invalid credentials"));
    }

    record AccountDetails(User account) implements UserDetails {
        @Override
        public String getUsername() {
            return account.getUsername();
        }

        @Override
        public String getPassword() {
            return account.getPasswordHash();
        }

        @Override
        public Collection<? extends GrantedAuthority> getAuthorities() {
            return List.of();
        }

        @Override
        public boolean isEnabled() {
            return account.getStatus() != AccountStatus.INACTIVE && account.getDeletedAt() == null;
        }

        @Override
        public boolean isAccountNonLocked() {
            return account.getStatus() != AccountStatus.LOCKED
                    && (account.getLockedUntil() == null || !account.getLockedUntil().isAfter(Instant.now()));
        }
    }
}
