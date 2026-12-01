package com.nguyentandung.stockflow.wms.catalog.application;

import static com.nguyentandung.stockflow.wms.catalog.application.PartnerModels.*;
import static com.nguyentandung.stockflow.wms.catalog.application.PartnerSupport.*;
import static com.nguyentandung.stockflow.wms.catalog.application.UnitCatalogSupport.*;
import static com.nguyentandung.stockflow.wms.shared.persistence.MasterStatus.ACTIVE;

import com.nguyentandung.stockflow.wms.catalog.application.UnitModels.CatalogPage;
import com.nguyentandung.stockflow.wms.catalog.application.UnitModels.ChangeStatus;
import com.nguyentandung.stockflow.wms.catalog.domain.Supplier;
import com.nguyentandung.stockflow.wms.catalog.infrastructure.SupplierRepository;
import com.nguyentandung.stockflow.wms.shared.exception.ResourceNotFoundException;
import com.nguyentandung.stockflow.wms.shared.persistence.MasterStatus;
import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class SupplierService {
    private final SupplierRepository suppliers;
    private final UnitCatalogSupport support;

    SupplierService(SupplierRepository suppliers, UnitCatalogSupport support) {
        this.suppliers = suppliers;
        this.support = support;
    }

    @PreAuthorize("hasAuthority('SUPPLIER_READ')")
    public CatalogPage<PartnerView> list(String search, String status, int page, int size, String order) {
        var result = suppliers.search(statusFilter(status), CategoryService.searchPattern(search), page(page, size, order));
        return new CatalogPage<>(result.map(SupplierService::view).getContent(), page, size, result.getTotalElements());
    }

    @PreAuthorize("hasAuthority('SUPPLIER_READ')")
    public PartnerView get(long id) {
        return view(suppliers.findByIdAndDeletedAtIsNull(id)
                .orElseThrow(() -> new ResourceNotFoundException("Supplier not found")));
    }

    @PreAuthorize("hasAuthority('SUPPLIER_MANAGE')")
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public PartnerView create(CreatePartner request) {
        var partner = new Supplier(request.code(), request.name());
        partner.setEmail(request.email());
        partner.setPhone(request.phone());
        partner.setAddress(request.address());
        return save(partner, "SUPPLIER_CREATED", Map.of(), List.of());
    }

    @PreAuthorize("hasAuthority('SUPPLIER_MANAGE')")
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public PartnerView update(long id, UpdatePartner request) {
        var partner = editable(id, request.version());
        var before = view(partner);
        var changed = changedFields(before, request);
        if (changed.isEmpty()) {
            return before;
        }
        partner.setName(request.name());
        partner.setEmail(request.email());
        partner.setPhone(request.phone());
        partner.setAddress(request.address());
        return save(partner, "SUPPLIER_UPDATED", snapshot(before), changed);
    }

    @PreAuthorize("hasAuthority('SUPPLIER_MANAGE')")
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public PartnerView changeStatus(long id, ChangeStatus request) {
        var partner = editable(id, request.version());
        var status = MasterStatus.valueOf(request.status());
        if (partner.getStatus() == status) {
            return view(partner);
        }
        var before = snapshot(view(partner));
        partner.setStatus(status);
        return save(partner, status == ACTIVE ? "SUPPLIER_ACTIVATED" : "SUPPLIER_DEACTIVATED",
                before, List.of("status"));
    }

    private Supplier editable(long id, BigDecimal version) {
        var partner = suppliers.findForUpdate(id)
                .orElseThrow(() -> new ResourceNotFoundException("Supplier not found"));
        checkVersion(partner.getVersion(), version);
        return partner;
    }

    private PartnerView save(Supplier partner, String action, Map<String, ?> before, List<String> changed) {
        var actor = support.actor();
        if (partner.getId() == null) {
            partner.setCreatedBy(actor);
        }
        partner.setUpdatedBy(actor);
        persist(() -> suppliers.saveAndFlush(partner),
                Set.of("uq_suppliers_1", "uq_suppliers_canonical_code"), "Supplier code already exists");
        var result = view(partner);
        var after = new HashMap<>(snapshot(result));
        after.put("changedFields", changed);
        support.record(actor, action, "SUPPLIER", partner.getId(), before, after);
        return result;
    }

    private static PartnerView view(Supplier partner) {
        return new PartnerView(partner.getId(), partner.getCode(), partner.getName(), partner.getEmail(),
                partner.getPhone(), partner.getAddress(), partner.getStatus(), partner.getVersion(),
                partner.getCreatedAt(), partner.getUpdatedAt());
    }
}
