package com.nguyentandung.stockflow.wms.catalog.infrastructure;

import java.util.Optional;

import com.nguyentandung.stockflow.wms.catalog.domain.UnitConversion;
import com.nguyentandung.stockflow.wms.shared.persistence.MasterStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface UnitConversionRepository extends JpaRepository<UnitConversion, Long> {
    @EntityGraph(attributePaths = {"product", "fromUnit", "toUnit"})
    Optional<UnitConversion> findById(Long id);

    @EntityGraph(attributePaths = {"product", "fromUnit", "toUnit"})
    @Query("""
            select c from UnitConversion c
            where (:status is null or c.status = :status)
              and (:globalOnly = false or c.product is null)
              and (:productOnly = false or c.product is not null)
              and (:productId is null or c.product.id = :productId)
              and (:fromId is null or c.fromUnit.id = :fromId)
              and (:toId is null or c.toUnit.id = :toId)
            """)
    Page<UnitConversion> search(@Param("status") MasterStatus status, @Param("globalOnly") boolean globalOnly,
            @Param("productOnly") boolean productOnly, @Param("productId") Long productId,
            @Param("fromId") Long fromId, @Param("toId") Long toId, Pageable pageable);

    @Query(value = """
            select * from unit_conversions
            where product_id = cast(:productId as bigint)
              and least(from_unit_id, to_unit_id) = :low
              and greatest(from_unit_id, to_unit_id) = :high
            union all
            select * from unit_conversions
            where cast(:productId as bigint) is null and product_id is null
              and least(from_unit_id, to_unit_id) = :low
              and greatest(from_unit_id, to_unit_id) = :high
            """, nativeQuery = true)
    Optional<UnitConversion> findPair(@Param("productId") Long productId, @Param("low") long low,
            @Param("high") long high);

    @Query("""
            select exists (select 1 from UnitConversion c
                where c.status = :status and (c.fromUnit.id = :unitId or c.toUnit.id = :unitId))
            """)
    boolean usesUnit(@Param("unitId") long unitId, @Param("status") MasterStatus status);

    boolean existsByProduct_IdAndStatus(long productId, MasterStatus status);

    @Query("""
            select exists (select 1 from UnitConversion c
                where c.product.id = :id and c.status = :status
                and c.fromUnit.id <> :baseUnitId and c.toUnit.id <> :baseUnitId)
            """)
    boolean hasIncompatibleBaseUnit(@Param("id") long id, @Param("baseUnitId") long baseUnitId,
            @Param("status") MasterStatus status);
}
