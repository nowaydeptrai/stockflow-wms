package com.nguyentandung.stockflow.wms.auth.infrastructure;

import com.nguyentandung.stockflow.wms.auth.domain.RefreshToken;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface RefreshTokenRepository extends JpaRepository<RefreshToken, Long> {

    Optional<RefreshToken> findByTokenHash(String tokenHash);

    @Query("select t.user.id from RefreshToken t where t.tokenHash = :hash")
    Optional<Long> findOwner(String hash);

    String ACTIVE_SESSION = """
            where u.id = :userId and t.familyId = :family and t.revokedAt is null and t.expiresAt > :now
              and u.securityVersion = :version and u.status = com.nguyentandung.stockflow.wms.auth.domain.AccountStatus.ACTIVE
              and u.deletedAt is null and (u.lockedUntil is null or u.lockedUntil <= :now)
            """;

    @Query("select (count(t) > 0) from RefreshToken t join t.user u " + ACTIVE_SESSION)
    boolean isSessionActive(long userId, UUID family, long version, Instant now);

    @Query("""
            select distinct r.code as roleCode, p.code as permissionCode from RefreshToken t join t.user u
            left join u.roles r left join r.permissions p
            """ + ACTIVE_SESSION)
    List<UserRepository.RolePermission> findSessionRolePermissions(long userId, UUID family, long version, Instant now);

    @Modifying(flushAutomatically = true)
    @Query("""
            update RefreshToken t set t.revokedAt = :now
            where t.user.id = :userId and t.familyId = :family and t.revokedAt is null
            """)
    int revokeFamily(long userId, UUID family, Instant now);

    @Modifying(flushAutomatically = true)
    @Query("update RefreshToken t set t.revokedAt = :now where t.user.id = :userId and t.revokedAt is null")
    int revokeAll(long userId, Instant now);
}
