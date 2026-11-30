package com.nguyentandung.stockflow.wms.catalog.application;

import static com.nguyentandung.stockflow.wms.shared.persistence.MasterStatus.ACTIVE;
import static org.springframework.http.HttpStatus.BAD_REQUEST;
import static org.springframework.http.HttpStatus.CONFLICT;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import com.nguyentandung.stockflow.wms.auth.application.SessionPrincipal;
import com.nguyentandung.stockflow.wms.auth.domain.User;
import com.nguyentandung.stockflow.wms.catalog.domain.Product;
import com.nguyentandung.stockflow.wms.catalog.domain.Unit;
import com.nguyentandung.stockflow.wms.catalog.infrastructure.ProductRepository;
import com.nguyentandung.stockflow.wms.catalog.infrastructure.UnitRepository;
import com.nguyentandung.stockflow.wms.shared.exception.BusinessException;
import com.nguyentandung.stockflow.wms.shared.exception.ResourceNotFoundException;
import com.nguyentandung.stockflow.wms.shared.persistence.MasterStatus;
import com.nguyentandung.stockflow.wms.system.application.SecurityAudit;
import jakarta.persistence.EntityManager;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

@Component
class UnitCatalogSupport {
    private static final Pattern CODE = Pattern.compile("[A-Za-z0-9][A-Za-z0-9._-]{0,39}");
    private final UnitRepository units;
    private final ProductRepository products;
    private final EntityManager entities;
    private final SecurityAudit audit;
    private final Set<String> approvedPairs;

    UnitCatalogSupport(UnitRepository units, ProductRepository products, EntityManager entities, SecurityAudit audit,
            @Value("${stockflow.catalog.global-unit-pairs:G:KG,L:ML,CM:M}") String pairs) {
        this.units = units;
        this.products = products;
        this.entities = entities;
        this.audit = audit;
        approvedPairs = pairs.isBlank() ? Set.of() : Arrays.stream(pairs.split(",", -1)).map(entry -> {
            String[] codes = entry.split(":", -1);
            if (codes.length != 2) {
                throw new IllegalArgumentException("Global unit pairs must use CODE:CODE");
            }
            String first = normalizeCode(codes[0]);
            String second = normalizeCode(codes[1]);
            if (first.equals(second)) {
                throw new IllegalArgumentException("Global unit pair must contain distinct codes");
            }
            return pair(first, second);
        }).collect(Collectors.toUnmodifiableSet());
    }

    Unit unit(long id) {
        return units.findByIdAndDeletedAtIsNull(id)
                .orElseThrow(() -> new ResourceNotFoundException("Unit not found"));
    }

    Unit activeUnit(long id) {
        Unit unit = unit(id);
        if (unit.getStatus() != ACTIVE) {
            throw new BusinessException("Conversion requires active units");
        }
        return unit;
    }

    Product activeProduct(long id) {
        Product product = products.findByIdAndDeletedAtIsNull(id)
                .orElseThrow(() -> new ResourceNotFoundException("Product not found"));
        if (product.getStatus() != ACTIVE) {
            throw new BusinessException("Conversion requires an active product");
        }
        return product;
    }

    void validatePair(Product product, Unit from, Unit to) {
        if (product == null) {
            if (!approvedPairs.contains(pair(from.getCode(), to.getCode()))) {
                throw new BusinessException("Global conversion is not approved for this unit pair");
            }
        } else if (!product.getBaseUnit().getId().equals(from.getId())
                && !product.getBaseUnit().getId().equals(to.getId())) {
            throw new BusinessException("Product conversion must include the product base unit");
        }
    }

    static String normalizeCode(String raw) {
        String code = raw.strip();
        if (!CODE.matcher(code).matches()) {
            throw new ResponseStatusException(BAD_REQUEST, "Invalid unit code");
        }
        return code.toUpperCase(Locale.ROOT);
    }

    private static String pair(String first, String second) {
        return first.compareTo(second) < 0 ? first + ":" + second : second + ":" + first;
    }

    static MasterStatus statusFilter(String status) {
        return switch (status) {
            case "ALL" -> null;
            case "ACTIVE" -> ACTIVE;
            case "INACTIVE" -> MasterStatus.INACTIVE;
            default -> throw new ResponseStatusException(BAD_REQUEST, "Unsupported status filter");
        };
    }

    static Sort sort(String expression, Map<String, String> fields) {
        String[] parts = expression.split(",", -1);
        if (parts.length != 2 || !fields.containsKey(parts[0])
                || !(parts[1].equals("asc") || parts[1].equals("desc"))) {
            throw new ResponseStatusException(BAD_REQUEST, "Unsupported sort");
        }
        Sort order = Sort.by(Sort.Direction.fromString(parts[1]), fields.get(parts[0]));
        return parts[0].equals("id") ? order : order.and(Sort.by("id"));
    }

    static boolean hasAuthority(String name) {
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        return authentication != null && authentication.getAuthorities().stream()
                .anyMatch(authority -> authority.getAuthority().equals(name));
    }

    static void requireProductAuthority(Long productId, String name) {
        if (productId != null && !hasAuthority(name)) {
            throw new AccessDeniedException("Access denied");
        }
    }

    User actor() {
        var principal = (SessionPrincipal) SecurityContextHolder.getContext().getAuthentication().getPrincipal();
        return entities.getReference(User.class, principal.userId());
    }

    void record(User actor, String action, String type, long id, Map<String, ?> before, Map<String, ?> after) {
        audit.recordAdministration(actor.getId(), action, type, Long.toString(id), before, after);
    }

    static void checkVersion(long actual, BigDecimal expected) {
        if (expected == null || expected.compareTo(BigDecimal.valueOf(actual)) != 0) {
            throw new ResponseStatusException(CONFLICT, "Version is stale");
        }
    }

    static void persist(Supplier<?> operation, Set<String> uniqueConstraints, String conflictMessage) {
        try {
            operation.get();
        } catch (OptimisticLockingFailureException exception) {
            throw new ResponseStatusException(CONFLICT, "Version is stale", exception);
        } catch (DataIntegrityViolationException exception) {
            for (Throwable cause = exception.getCause(); cause != null; cause = cause.getCause()) {
                if (cause instanceof ConstraintViolationException constraint
                        && constraint.getConstraintName() != null
                        && uniqueConstraints.contains(constraint.getConstraintName())) {
                    throw new ResponseStatusException(CONFLICT, conflictMessage, exception);
                }
            }
            throw exception;
        }
    }
}
