package com.nguyentandung.stockflow.wms.catalog.infrastructure;

import com.nguyentandung.stockflow.wms.catalog.domain.Customer;
import com.nguyentandung.stockflow.wms.shared.persistence.MasterStatus;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CustomerRepository extends JpaRepository<Customer, Long> {
    Optional<Customer> findByIdAndDeletedAtIsNull(long id);

    @Query(value = "select * from customers where id = :id and deleted_at is null for update", nativeQuery = true)
    Optional<Customer> findForUpdate(@Param("id") long id);

    @Query("""
            select p from Customer p where p.deletedAt is null and (:status is null or p.status = :status)
              and (lower(p.code) like :pattern escape '!' or lower(p.name) like :pattern escape '!'
                   or lower(p.email) like :pattern escape '!' or lower(p.phone) like :pattern escape '!')
            """)
    Page<Customer> search(@Param("status") MasterStatus status, @Param("pattern") String pattern, Pageable pageable);
}
