package com.nguyentandung.stockflow.wms.auth.application;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

@Profile("dev & !prod")
@Component
class DevelopmentAccountProvisioner implements ApplicationRunner {
    private final Environment environment;
    private final JdbcTemplate jdbc;
    private final PasswordEncoder passwords;

    DevelopmentAccountProvisioner(Environment environment, JdbcTemplate jdbc, PasswordEncoder passwords) {
        this.environment = environment;
        this.jdbc = jdbc;
        this.passwords = passwords;
    }

    @Override
    public void run(ApplicationArguments args) {
        String username = environment.getProperty("DEV_AUTH_USERNAME");
        String password = environment.getProperty("DEV_AUTH_PASSWORD");
        if (username == null && password == null) {
            return;
        }
        if (environment.getProperty("app.admin.bootstrap-enabled", Boolean.class, false)
                && username != null && username.equals(environment.getProperty("app.admin.username"))) {
            throw new IllegalStateException("Development administrator and ordinary account names must be distinct");
        }
        if (username == null || username.isBlank() || username.length() > 80
                || password == null || !AuthenticationService.validNewPassword(password)) {
            throw new IllegalStateException("Development account provisioning requires a valid username and password");
        }
        jdbc.update("insert into users (username, password_hash) values (?, ?) on conflict (username) do nothing",
                username, passwords.encode(password));
    }
}
