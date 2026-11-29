package com.nguyentandung.stockflow.wms.auth.infrastructure;

import java.util.Optional;
import java.util.List;

import com.nguyentandung.stockflow.wms.auth.domain.User;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface UserRepository extends JpaRepository<User, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from User u where u.id = :id")
    Optional<User> lockById(long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from User u where u.username = :username")
    Optional<User> lockByUsername(String username);

    @Query("""
            select r.code as roleCode, p.code as permissionCode from User u
            left join u.roles r left join r.permissions p where u.id = :userId
            """)
    List<RolePermission> findRolePermissions(long userId);

    interface RolePermission {
        String getRoleCode();
        String getPermissionCode();
    }
}
