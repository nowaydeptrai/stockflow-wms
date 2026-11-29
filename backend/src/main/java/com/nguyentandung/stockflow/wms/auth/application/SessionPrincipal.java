package com.nguyentandung.stockflow.wms.auth.application;

import java.security.Principal;
import java.util.UUID;
import java.util.List;

public record SessionPrincipal(long userId, UUID familyId, long securityVersion, AuthorizationGrants grants)
        implements Principal {
    public SessionPrincipal(long userId, UUID familyId, long securityVersion) {
        this(userId, familyId, securityVersion, new AuthorizationGrants(List.of(), List.of()));
    }

    @Override
    public String getName() {
        return Long.toString(userId);
    }
}
