package com.nguyentandung.stockflow.wms.catalog.application;

import static com.nguyentandung.stockflow.wms.catalog.application.PartnerModels.*;
import static com.nguyentandung.stockflow.wms.catalog.application.PartnerSupport.*;
import static com.nguyentandung.stockflow.wms.catalog.application.UnitCatalogSupport.*;
import static com.nguyentandung.stockflow.wms.shared.persistence.MasterStatus.ACTIVE;

import com.nguyentandung.stockflow.wms.catalog.application.UnitModels.CatalogPage;
import com.nguyentandung.stockflow.wms.catalog.application.UnitModels.ChangeStatus;
import com.nguyentandung.stockflow.wms.catalog.domain.Customer;
import com.nguyentandung.stockflow.wms.catalog.infrastructure.CustomerRepository;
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
public class CustomerService {
    private final CustomerRepository customers;
    private final UnitCatalogSupport support;

    CustomerService(CustomerRepository customers, UnitCatalogSupport support) {
        this.customers = customers;
        this.support = support;
    }

    @PreAuthorize("hasAuthority('CUSTOMER_READ')")
    public CatalogPage<PartnerView> list(String search, String status, int page, int size, String order) {
        var result = customers.search(statusFilter(status), CategoryService.searchPattern(search), page(page, size, order));
        return new CatalogPage<>(result.map(CustomerService::view).getContent(), page, size, result.getTotalElements());
    }

    @PreAuthorize("hasAuthority('CUSTOMER_READ')")
    public PartnerView get(long id) {
        return view(customers.findByIdAndDeletedAtIsNull(id)
                .orElseThrow(() -> new ResourceNotFoundException("Customer not found")));
    }

    @PreAuthorize("hasAuthority('CUSTOMER_MANAGE')")
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public PartnerView create(CreatePartner request) {
        var partner = new Customer(request.code(), request.name());
        partner.setEmail(request.email());
        partner.setPhone(request.phone());
        partner.setAddress(request.address());
        return save(partner, "CUSTOMER_CREATED", Map.of(), List.of());
    }

    @PreAuthorize("hasAuthority('CUSTOMER_MANAGE')")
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
        return save(partner, "CUSTOMER_UPDATED", snapshot(before), changed);
    }

    @PreAuthorize("hasAuthority('CUSTOMER_MANAGE')")
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public PartnerView changeStatus(long id, ChangeStatus request) {
        var partner = editable(id, request.version());
        var status = MasterStatus.valueOf(request.status());
        if (partner.getStatus() == status) {
            return view(partner);
        }
        var before = snapshot(view(partner));
        partner.setStatus(status);
        return save(partner, status == ACTIVE ? "CUSTOMER_ACTIVATED" : "CUSTOMER_DEACTIVATED",
                before, List.of("status"));
    }

    private Customer editable(long id, BigDecimal version) {
        var partner = customers.findForUpdate(id)
                .orElseThrow(() -> new ResourceNotFoundException("Customer not found"));
        checkVersion(partner.getVersion(), version);
        return partner;
    }

    private PartnerView save(Customer partner, String action, Map<String, ?> before, List<String> changed) {
        var actor = support.actor();
        if (partner.getId() == null) {
            partner.setCreatedBy(actor);
        }
        partner.setUpdatedBy(actor);
        persist(() -> customers.saveAndFlush(partner),
                Set.of("uq_customers_1", "uq_customers_canonical_code"), "Customer code already exists");
        var result = view(partner);
        var after = new HashMap<>(snapshot(result));
        after.put("changedFields", changed);
        support.record(actor, action, "CUSTOMER", partner.getId(), before, after);
        return result;
    }

    private static PartnerView view(Customer partner) {
        return new PartnerView(partner.getId(), partner.getCode(), partner.getName(), partner.getEmail(),
                partner.getPhone(), partner.getAddress(), partner.getStatus(), partner.getVersion(),
                partner.getCreatedAt(), partner.getUpdatedAt());
    }
}
