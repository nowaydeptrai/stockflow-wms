package com.nguyentandung.stockflow.wms.auth.infrastructure.security;

import java.util.UUID;

import com.nguyentandung.stockflow.wms.auth.application.PermissionResolver;
import com.nguyentandung.stockflow.wms.auth.application.SessionPrincipal;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;

@Component
class SessionJwtAuthenticationConverter implements Converter<Jwt, AbstractAuthenticationToken> {
    private final PermissionResolver permissions;

    SessionJwtAuthenticationConverter(PermissionResolver permissions) {
        this.permissions = permissions;
    }

    @Override
    public AbstractAuthenticationToken convert(Jwt jwt) {
        SessionPrincipal principal = readPrincipal(jwt);
        var grants = permissions.resolveSession(principal)
                .orElseThrow(() -> new BadCredentialsException("Invalid session"));
        var authenticated = new SessionPrincipal(principal.userId(), principal.familyId(), principal.securityVersion(), grants);
        var authorities = grants.permissions().stream().map(SimpleGrantedAuthority::new).toList();
        return UsernamePasswordAuthenticationToken.authenticated(authenticated, null, authorities);
    }

    private SessionPrincipal readPrincipal(Jwt jwt) {
        try {
            Object version = jwt.getClaim("ver");
            String family = jwt.getClaimAsString("sid");
            if (!(version instanceof Integer || version instanceof Long) || family == null || jwt.getSubject() == null) {
                throw new BadCredentialsException("Invalid session");
            }
            long user = Long.parseLong(jwt.getSubject());
            long revision = ((Number) version).longValue();
            UUID familyId = UUID.fromString(family);
            if (user <= 0 || revision < 0 || !familyId.toString().equals(family)) {
                throw new BadCredentialsException("Invalid session");
            }
            return new SessionPrincipal(user, familyId, revision);
        } catch (IllegalArgumentException exception) {
            throw new BadCredentialsException("Invalid session");
        }
    }
}
