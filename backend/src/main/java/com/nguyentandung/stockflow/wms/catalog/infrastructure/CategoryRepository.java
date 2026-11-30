package com.nguyentandung.stockflow.wms.catalog.infrastructure;

import java.util.List;
import java.util.Optional;

import com.nguyentandung.stockflow.wms.catalog.domain.Category;
import com.nguyentandung.stockflow.wms.shared.persistence.MasterStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CategoryRepository extends JpaRepository<Category, Long> {
    @EntityGraph(attributePaths = "parent")
    Optional<Category> findByIdAndDeletedAtIsNull(long id);

    @EntityGraph(attributePaths = "parent")
    List<Category> findTop101ByStatusAndDeletedAtIsNullOrderByIdAsc(MasterStatus status);

    @EntityGraph(attributePaths = "parent")
    @Query("""
            select c from Category c
            where c.deletedAt is null
              and (:status is null or c.status = :status)
              and (:parentId is null or c.parent.id = :parentId)
              and (:root is null or (:root = true and c.parent is null)
                                or (:root = false and c.parent is not null))
              and (lower(c.code) like :pattern escape '!' or lower(c.name) like :pattern escape '!')
            """)
    Page<Category> search(@Param("status") MasterStatus status, @Param("parentId") Long parentId,
            @Param("root") Boolean root, @Param("pattern") String pattern, Pageable pageable);

    boolean existsByParent_IdAndStatusAndDeletedAtIsNull(long parentId, MasterStatus status);

    @Query("select exists (select 1 from Product p where p.category.id = :id and p.status = :status and p.deletedAt is null)")
    boolean hasProducts(@Param("id") long id, @Param("status") MasterStatus status);

    // Shared by all category writers. A separate statement ensures checks take a fresh READ COMMITTED snapshot.
    @Query(value = "select 1 from pg_advisory_xact_lock(941401, 1)", nativeQuery = true)
    int lockCategoryWrites();

    @Query(value = """
            with recursive subtree(id, depth) as (
                select id, 1 from categories where id = :id
                union all
                select c.id, s.depth + 1 from categories c join subtree s on c.parent_id = s.id
                where s.depth < 33 and c.deleted_at is null
            )
            select max(depth) from subtree
            """, nativeQuery = true)
    int subtreeHeight(@Param("id") long id);
}
