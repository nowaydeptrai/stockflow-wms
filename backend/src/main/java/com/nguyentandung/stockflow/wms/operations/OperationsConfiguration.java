package com.nguyentandung.stockflow.wms.operations;

import io.micrometer.core.instrument.config.MeterFilter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;

@Configuration(proxyBeanMethods = false)
@Profile("prod")
public class OperationsConfiguration {
    @Bean @Order(0)
    SecurityFilterChain localOperations(HttpSecurity http) {
        return http.securityMatcher(request -> request.getLocalPort() == 9090)
                .csrf(AbstractHttpConfigurer::disable).requestCache(AbstractHttpConfigurer::disable)
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(request -> !request.getRemoteAddr().equals("127.0.0.1") && !request.getRemoteAddr().equals("0:0:0:0:0:0:0:1") && !request.getRemoteAddr().equals("::1")).denyAll()
                        .requestMatchers(HttpMethod.GET, "/actuator/health", "/actuator/health/**", "/actuator/metrics", "/actuator/metrics/**").permitAll()
                        .anyRequest().denyAll())
                .build();
    }
    @Bean public MeterFilter excludeManagementTraffic() {
        return MeterFilter.deny(id -> id.getName().equals("http.server.requests") && id.getTag("uri") != null && id.getTag("uri").startsWith("/actuator"));
    }
    @Bean public MeterFilter boundHttpUriTags() {
        return MeterFilter.maximumAllowableTags("http.server.requests", "uri", 100, MeterFilter.deny());
    }
}
