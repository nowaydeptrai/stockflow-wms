package com.nguyentandung.stockflow.wms.catalog.infrastructure;

import java.util.Optional;

import com.nguyentandung.stockflow.wms.catalog.domain.Unit;
import com.nguyentandung.stockflow.wms.shared.persistence.MasterStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface UnitRepository extends JpaRepository<Unit, Long> {
    Optional<Unit> findByIdAndDeletedAtIsNull(long id);

    @Query("""
            select u from Unit u where u.deletedAt is null and (:status is null or u.status = :status)
              and (lower(u.code) like :pattern escape '!' or lower(u.name) like :pattern escape '!')
            """)
    Page<Unit> search(@Param("status") MasterStatus status, @Param("pattern") String pattern, Pageable pageable);

    @Query("select exists (select 1 from Product p where p.baseUnit.id = :id and p.status = :status and p.deletedAt is null)")
    boolean hasProducts(@Param("id") long id, @Param("status") MasterStatus status);

    // Take before any unit/conversion write checks. Product writes that affect these invariants use the same lock.
    @Query(value = "select 1 from pg_advisory_xact_lock(941401, 2)", nativeQuery = true)
    int lockUnitWrites();
}
