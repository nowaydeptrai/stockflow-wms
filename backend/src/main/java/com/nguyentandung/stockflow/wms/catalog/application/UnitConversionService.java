package com.nguyentandung.stockflow.wms.catalog.application;

import static com.nguyentandung.stockflow.wms.catalog.application.UnitCatalogSupport.*;
import static com.nguyentandung.stockflow.wms.catalog.application.UnitModels.*;
import static com.nguyentandung.stockflow.wms.shared.persistence.MasterStatus.ACTIVE;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

import com.nguyentandung.stockflow.wms.auth.domain.User;
import com.nguyentandung.stockflow.wms.catalog.domain.UnitConversion;
import com.nguyentandung.stockflow.wms.catalog.infrastructure.UnitConversionRepository;
import com.nguyentandung.stockflow.wms.catalog.infrastructure.UnitRepository;
import com.nguyentandung.stockflow.wms.shared.exception.BusinessException;
import com.nguyentandung.stockflow.wms.shared.exception.ResourceNotFoundException;
import com.nguyentandung.stockflow.wms.shared.persistence.MasterStatus;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional(readOnly = true)
public class UnitConversionService {
    private static final Map<String, String> SORT_FIELDS = Map.of("id", "id",
            "fromUnitId", "fromUnit.id", "toUnitId", "toUnit.id");
    private final UnitRepository units;
    private final UnitConversionRepository conversions;
    private final UnitCatalogSupport support;

    UnitConversionService(UnitRepository units, UnitConversionRepository conversions, UnitCatalogSupport support) {
        this.units = units;
        this.conversions = conversions;
        this.support = support;
    }

    @PreAuthorize("hasAuthority('UNIT_READ')")
    public CatalogPage<ConversionView> list(String status, Scope scope, Long productId, Long fromId, Long toId,
            int page, int size, String order) {
        if (scope == Scope.GLOBAL && productId != null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Global scope cannot have a product");
        }
        boolean canReadProducts = hasAuthority("PRODUCT_READ");
        if (!canReadProducts && (scope == Scope.PRODUCT || productId != null)) {
            throw new AccessDeniedException("Access denied");
        }
        var result = conversions.search(statusFilter(status), scope == Scope.GLOBAL || !canReadProducts,
                scope == Scope.PRODUCT, productId, fromId, toId, PageRequest.of(page, size, sort(order, SORT_FIELDS)));
        return new CatalogPage<>(result.map(UnitConversionService::view).getContent(), page, size,
                result.getTotalElements());
    }

    @PreAuthorize("hasAuthority('UNIT_READ')")
    public ConversionView get(long id) {
        var conversion = conversion(id);
        requireProductAuthority(productId(conversion), "PRODUCT_READ");
        return view(conversion);
    }

    @PreAuthorize("hasAuthority('UNIT_MANAGE')")
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ConversionView create(CreateConversion request) {
        requireProductAuthority(request.productId(), "PRODUCT_UPDATE");
        if (request.fromUnitId().equals(request.toUnitId())) {
            throw new BusinessException("Conversion requires distinct units");
        }
        units.lockUnitWrites();
        var from = support.activeUnit(request.fromUnitId());
        var to = support.activeUnit(request.toUnitId());
        var product = request.productId() == null ? null : support.activeProduct(request.productId());
        support.validatePair(product, from, to);
        var conversion = new UnitConversion(from, to);
        conversion.setProduct(product);
        conversion.setFactor(request.factor());
        var actor = support.actor();
        conversion.setCreatedBy(actor);
        return save(conversion, actor, "UNIT_CONVERSION_CREATED", Map.of());
    }

    @PreAuthorize("hasAuthority('UNIT_MANAGE')")
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ConversionView update(long id, UpdateConversion request) {
        units.lockUnitWrites();
        var conversion = editable(id, request.version());
        if (conversion.getFactor().compareTo(request.factor()) == 0) {
            return view(conversion);
        }
        if (conversion.getStatus() == ACTIVE) {
            validateEligibility(conversion);
        }
        var before = snapshot(conversion);
        conversion.setFactor(request.factor());
        return save(conversion, support.actor(), "UNIT_CONVERSION_FACTOR_CHANGED", before);
    }

    @PreAuthorize("hasAuthority('UNIT_MANAGE')")
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ConversionView changeStatus(long id, ChangeStatus request) {
        units.lockUnitWrites();
        var conversion = editable(id, request.version());
        var status = MasterStatus.valueOf(request.status());
        if (conversion.getStatus() == status) {
            return view(conversion);
        }
        if (status == ACTIVE) {
            validateEligibility(conversion);
        }
        var before = snapshot(conversion);
        conversion.setStatus(status);
        return save(conversion, support.actor(), status == ACTIVE ? "UNIT_CONVERSION_ACTIVATED"
                : "UNIT_CONVERSION_RETIRED", before);
    }

    private UnitConversion editable(long id, java.math.BigDecimal version) {
        var conversion = conversion(id);
        requireProductAuthority(productId(conversion), "PRODUCT_UPDATE");
        checkVersion(conversion.getVersion(), version);
        return conversion;
    }

    private void validateEligibility(UnitConversion conversion) {
        Long id = productId(conversion);
        var product = id == null ? null : support.activeProduct(id);
        support.validatePair(product, support.activeUnit(conversion.getFromUnit().getId()),
                support.activeUnit(conversion.getToUnit().getId()));
    }

    private UnitConversion conversion(long id) {
        return conversions.findById(id).orElseThrow(() -> new ResourceNotFoundException("Conversion not found"));
    }

    private ConversionView save(UnitConversion conversion, User actor, String action, Map<String, ?> before) {
        conversion.setUpdatedBy(actor);
        persist(() -> conversions.saveAndFlush(conversion),
                Set.of("uq_unit_conversions_1", "uq_unit_conversions_unordered_pair"),
                "Conversion already exists for this unit pair and scope");
        support.record(actor, action, "UNIT_CONVERSION", conversion.getId(), before, snapshot(conversion));
        return view(conversion);
    }

    private static Long productId(UnitConversion conversion) {
        return conversion.getProduct() == null ? null : conversion.getProduct().getId();
    }

    private static ConversionView view(UnitConversion conversion) {
        return new ConversionView(conversion.getId(), productId(conversion), conversion.getFromUnit().getId(),
                conversion.getToUnit().getId(), conversion.getFactor(), conversion.getStatus(),
                conversion.getVersion(), conversion.getCreatedAt(), conversion.getUpdatedAt());
    }

    private Map<String, Object> snapshot(UnitConversion conversion) {
        Map<String, Object> values = new HashMap<>();
        values.put("productId", productId(conversion));
        values.put("fromUnitId", conversion.getFromUnit().getId());
        values.put("toUnitId", conversion.getToUnit().getId());
        values.put("factor", conversion.getFactor());
        values.put("status", conversion.getStatus().name());
        values.put("version", conversion.getVersion());
        return values;
    }
}
