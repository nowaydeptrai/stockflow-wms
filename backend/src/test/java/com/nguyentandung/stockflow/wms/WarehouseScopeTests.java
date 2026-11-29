package com.nguyentandung.stockflow.wms;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;

import com.nguyentandung.stockflow.wms.auth.application.WarehouseScope;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.Path;
import jakarta.persistence.criteria.Predicate;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

class WarehouseScopeTests {
    @Test
    void emptyScopeCreatesFalsePredicateEvenWithGlobalPrivilege() {
        Path<Long> path = Mockito.mock();
        CriteriaBuilder criteria = mock(CriteriaBuilder.class);
        Predicate deny = mock(Predicate.class);
        when(criteria.disjunction()).thenReturn(deny);

        assertThat(new WarehouseScope(true, List.of()).restrict(path, criteria)).isSameAs(deny);
    }

    @Test
    void globalPrivilegeStillRestrictsQueryToEligibleWarehouseIds() {
        Path<Long> path = Mockito.mock();
        CriteriaBuilder criteria = mock(CriteriaBuilder.class);
        Predicate onlyEligible = mock(Predicate.class);
        var ids = List.of(4L, 7L);
        when(path.in(ids)).thenReturn(onlyEligible);

        assertThat(new WarehouseScope(true, ids).restrict(path, criteria)).isSameAs(onlyEligible);
    }
}
