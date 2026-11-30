package com.nguyentandung.stockflow.wms.catalog.application;

import static com.nguyentandung.stockflow.wms.catalog.application.UnitModels.*;
import static com.nguyentandung.stockflow.wms.catalog.application.UnitCatalogSupport.*;
import static com.nguyentandung.stockflow.wms.shared.persistence.MasterStatus.ACTIVE;

import java.util.Map;
import java.util.Set;

import com.nguyentandung.stockflow.wms.auth.domain.User;
import com.nguyentandung.stockflow.wms.catalog.domain.Unit;
import com.nguyentandung.stockflow.wms.catalog.infrastructure.UnitConversionRepository;
import com.nguyentandung.stockflow.wms.catalog.infrastructure.UnitRepository;
import com.nguyentandung.stockflow.wms.shared.persistence.MasterStatus;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional(readOnly = true)
public class UnitService {
    private static final Map<String, String> SORT_FIELDS = Map.of("id", "id", "code", "code", "name", "name");
    private final UnitRepository units;
    private final UnitConversionRepository conversions;
    private final UnitCatalogSupport support;

    UnitService(UnitRepository units, UnitConversionRepository conversions, UnitCatalogSupport support) {
        this.units = units;
        this.conversions = conversions;
        this.support = support;
    }

    @PreAuthorize("hasAuthority('UNIT_READ')")
    public CatalogPage<UnitView> list(String search, String status, int page, int size, String order) {
        var result = units.search(statusFilter(status), CategoryService.searchPattern(search),
                PageRequest.of(page, size, sort(order, SORT_FIELDS)));
        return new CatalogPage<>(result.map(UnitService::view).getContent(), page, size, result.getTotalElements());
    }

    @PreAuthorize("hasAuthority('UNIT_READ')")
    public UnitView get(long id) {
        return view(support.unit(id));
    }

    @PreAuthorize("hasAuthority('UNIT_MANAGE')")
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public UnitView create(CreateUnit request) {
        var unit = new Unit(normalizeCode(request.code()), request.name().strip());
        units.lockUnitWrites();
        var actor = support.actor();
        unit.setCreatedBy(actor);
        return save(unit, actor, "UNIT_CREATED", Map.of());
    }

    @PreAuthorize("hasAuthority('UNIT_MANAGE')")
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public UnitView update(long id, UpdateUnit request) {
        units.lockUnitWrites();
        var unit = support.unit(id);
        checkVersion(unit.getVersion(), request.version());
        String name = request.name().strip();
        if (unit.getName().equals(name)) {
            return view(unit);
        }
        var before = snapshot(unit);
        unit.setName(name);
        return save(unit, support.actor(), "UNIT_UPDATED", before);
    }

    @PreAuthorize("hasAuthority('UNIT_MANAGE')")
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public UnitView changeStatus(long id, ChangeStatus request) {
        units.lockUnitWrites();
        var unit = support.unit(id);
        checkVersion(unit.getVersion(), request.version());
        var status = MasterStatus.valueOf(request.status());
        if (unit.getStatus() == status) {
            return view(unit);
        }
        if (status != ACTIVE && (units.hasProducts(id, ACTIVE) || conversions.usesUnit(id, ACTIVE))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Unit is used by an active product or conversion");
        }
        var before = snapshot(unit);
        unit.setStatus(status);
        return save(unit, support.actor(), status == ACTIVE ? "UNIT_ACTIVATED" : "UNIT_DEACTIVATED", before);
    }

    private UnitView save(Unit unit, User actor, String action, Map<String, ?> before) {
        unit.setUpdatedBy(actor);
        persist(() -> units.saveAndFlush(unit), Set.of("uq_units_1"), "Unit code already exists");
        support.record(actor, action, "UNIT", unit.getId(), before, snapshot(unit));
        return view(unit);
    }

    private static UnitView view(Unit unit) {
        return new UnitView(unit.getId(), unit.getCode(), unit.getName(), unit.getStatus(), unit.getVersion(),
                unit.getCreatedAt(), unit.getUpdatedAt());
    }

    private Map<String, Object> snapshot(Unit unit) {
        return Map.of("code", unit.getCode(), "name", unit.getName(), "status", unit.getStatus().name(),
                "version", unit.getVersion());
    }
}
