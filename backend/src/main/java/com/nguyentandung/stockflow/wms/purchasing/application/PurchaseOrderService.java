package com.nguyentandung.stockflow.wms.purchasing.application;

import static com.nguyentandung.stockflow.wms.purchasing.application.PurchaseOrderModels.*;

import com.nguyentandung.stockflow.wms.auth.application.WarehouseAccessService;
import com.nguyentandung.stockflow.wms.catalog.application.QuantityConversionService;
import com.nguyentandung.stockflow.wms.purchasing.infrastructure.PurchaseOrderDraftStore;
import com.nguyentandung.stockflow.wms.shared.exception.BusinessException;
import com.nguyentandung.stockflow.wms.shared.exception.ResourceNotFoundException;
import com.nguyentandung.stockflow.wms.shared.persistence.DocumentStatus;
import com.nguyentandung.stockflow.wms.system.application.SecurityAudit;
import java.math.BigDecimal;
import com.nguyentandung.stockflow.wms.purchasing.domain.AcquisitionCost;
import java.time.Instant;
import java.time.ZoneId;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class PurchaseOrderService {
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

    private final PurchaseOrderDraftStore store;
    private final WarehouseAccessService access;
    private final QuantityConversionService conversions;
    private final SecurityAudit audit;
    private final String currency;

    PurchaseOrderService(PurchaseOrderDraftStore store, WarehouseAccessService access,
                         QuantityConversionService conversions, SecurityAudit audit,
                         @Value("${stockflow.inventory.currency:VND}") String currency) {
        this.store = store;
        this.access = access;
        this.conversions = conversions;
        this.audit = audit;
        this.currency = currency;
    }

    @PreAuthorize("hasAuthority('PURCHASE_ORDER_READ')")
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Page list(Filter filter) {
        String order = sort(filter.sort());
        if (filter.createdFrom() != null && filter.createdBefore() != null
                && !filter.createdFrom().isBefore(filter.createdBefore())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid creation range");
        }
        var scope = access.currentScope().warehouseIds();
        if (filter.warehouseId() != null && !scope.contains(filter.warehouseId())) {
            throw new AccessDeniedException("Warehouse access denied");
        }
        return scope.isEmpty() ? new Page(List.of(), filter.page(), filter.size(), 0)
                : store.page(scope, filter, order, financial());
    }

    @PreAuthorize("hasAuthority('PURCHASE_ORDER_READ')")
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Detail get(long id) {
        return detail(id, financial());
    }

    @PreAuthorize("hasAuthority('PURCHASE_ORDER_CREATE')")
    @Transactional
    public Detail create(Create request) {
        long actor = WarehouseAccessService.currentPrincipal().userId();
        long warehouse = request.warehouseId();
        access.requireAccess(warehouse);
        var changes = changes(request.lines());
        verifyInput(changes, Map.of(), Set.of());
        var prepared = prepare(actor, changes, Map.of(), request.supplierId(), Set.of(warehouse));
        String pinned = store.pinnedCurrency().orElse(currency);
        if (!pinned.equals(currency) || !pinned.matches("[A-Z]{3}")) {
            throw conflict("Inventory currency requires reconciliation");
        }

        int year = Instant.now().atZone(BUSINESS_ZONE).getYear();
        Optional<Long> inserted;
        do {
            String code = String.format(Locale.ROOT, "DH-%04d-%06d", year, store.nextNumber(year));
            inserted = store.insert(code, warehouse, request.supplierId(), pinned, request.expectedDeliveryOn(),
                    request.note(), actor);
        } while (inserted.isEmpty());
        long id = inserted.orElseThrow();
        prepared.forEach(line -> store.saveLine(id, line));
        record(actor, "PURCHASE_ORDER_CREATED", id, null, detail(id, false));
        return detail(id, financial());
    }

    @PreAuthorize("hasAuthority('PURCHASE_ORDER_UPDATE')")
    @Transactional
    public Detail update(long id, Update request) {
        long actor = WarehouseAccessService.currentPrincipal().userId();
        var candidate = header(id, false, false);
        long version = request.version().longValueExact();
        requireDraft(candidate, version);
        long warehouse = request.warehouseId() == null ? candidate.warehouseId() : request.warehouseId();
        long supplier = request.supplierId() == null ? candidate.supplierId() : request.supplierId();
        Set<Long> scope = new TreeSet<>(List.of(candidate.warehouseId(), warehouse));
        access.requireAll(scope);

        var changes = changes(request.lines());
        var removed = new TreeSet<Long>();
        if (request.removeLineIds() != null) {
            removed.addAll(request.removeLineIds());
            if (removed.size() != request.removeLineIds().size()) {
                throw invalid("Duplicate removed purchase order line");
            }
        }
        var existing = store.lines(id, true).stream().collect(Collectors.toMap(Line::id, Function.identity()));
        verifyInput(changes, existing, removed);
        if (supplier != candidate.supplierId() && !existing.isEmpty()) {
            requirePriceWrite();
        }
        var prepared = prepare(actor, changes, existing, supplier, scope);
        var locked = header(id, true, false);
        requireDraft(locked, version);
        if (locked.warehouseId() != candidate.warehouseId() || locked.supplierId() != candidate.supplierId()) {
            throw conflict("Purchase order changed");
        }
        // The header version protects line reads taken before coordination.
        var touchedIds = new HashSet<>(removed);
        prepared.stream().map(Line::id).filter(lineId -> lineId != 0).forEach(touchedIds::add);
        if (store.hasReceiptReference(id, touchedIds)) {
            throw conflict("Purchase order line has a receipt reference");
        }

        var delivery = patch(request.expectedDeliveryOn(), request.clearExpectedDeliveryOn(), locked.expectedDeliveryOn());
        var note = patch(request.note(), request.clearNote(), locked.note());
        var before = detail(id, false);
        store.update(id, warehouse, supplier, delivery, note, actor);
        store.deleteLines(id, removed);
        prepared.forEach(line -> store.saveLine(id, line));
        record(actor, "PURCHASE_ORDER_UPDATED", id, before, detail(id, false));
        return detail(id, financial());
    }

    @PreAuthorize("hasAuthority('PURCHASE_ORDER_UPDATE')")
    @Transactional
    public Detail submit(long id, Transition request) {
        return advance(id, request.version().longValueExact(), DocumentStatus.DRAFT,
                DocumentStatus.PENDING_APPROVAL, "PURCHASE_ORDER_SUBMITTED");
    }

    @PreAuthorize("hasAuthority('PURCHASE_ORDER_APPROVE')")
    @Transactional
    public Detail approve(long id, Transition request) {
        return advance(id, request.version().longValueExact(), DocumentStatus.PENDING_APPROVAL,
                DocumentStatus.CONFIRMED, "PURCHASE_ORDER_APPROVED");
    }

    @PreAuthorize("hasAuthority('PURCHASE_ORDER_CANCEL')")
    @Transactional
    public Detail cancel(long id, Cancel request) {
        long actor = WarehouseAccessService.currentPrincipal().userId();
        var candidate = header(id, false, false);
        long version = request.version().longValueExact();
        store.lockActor(actor);
        lockWarehouses(Set.of(candidate.warehouseId()));
        var locked = header(id, true, false);
        if (locked.version() != version || locked.warehouseId() != candidate.warehouseId()
                || locked.status() == DocumentStatus.COMPLETED || locked.status() == DocumentStatus.CANCELLED) {
            throw conflict("Purchase order cannot be cancelled at the expected version");
        }
        if (store.hasCancellationBlocker(id)) {
            throw conflict("Purchase order has an open receipt or posted fulfillment evidence");
        }
        return transition(actor, locked, DocumentStatus.CANCELLED, "PURCHASE_ORDER_CANCELLED",
                request.reason().strip());
    }

    private Detail advance(long id, long version, DocumentStatus from, DocumentStatus to, String action) {
        long actor = WarehouseAccessService.currentPrincipal().userId();
        var candidate = header(id, false, true);
        requireState(candidate, from, version);
        var lines = store.lines(id, true);
        var baseUnits = lockOperational(actor, lines.stream().map(Line::productId).toList(),
                candidate.supplierId(), Set.of(candidate.warehouseId()));
        var locked = header(id, true, true);
        requireState(locked, from, version);
        if (locked.warehouseId() != candidate.warehouseId() || locked.supplierId() != candidate.supplierId()
                || !Objects.equals(locked.currency(), candidate.currency()) || !lines.equals(store.lines(id, true))) {
            throw conflict("Purchase order changed during lifecycle admission");
        }
        if (lines.isEmpty()) {
            throw invalid("Purchase order requires at least one line");
        }
        if (!currency.equals(locked.currency()) || !store.pinnedCurrency().orElse(currency).equals(locked.currency())) {
            throw conflict("Inventory currency requires reconciliation");
        }
        for (var line : lines) {
            verifyLifecycleLine(line, baseUnits.get(line.productId()), from == DocumentStatus.DRAFT);
        }
        return transition(actor, locked, to, action, null);
    }

    private void verifyLifecycleLine(Line line, long currentBase, boolean submitting) {
        if (submitting) {
            var current = conversions.convert(line.orderUnitId(), currentBase, line.productId(), line.quantity());
            if (currentBase != line.baseUnitId() || !Objects.equals(line.conversionId(), current.conversionId())
                    || !Objects.equals(line.conversionVersion(), current.conversionVersion())
                    || line.conversionFactor().compareTo(current.factor()) != 0
                    || !line.conversionDirection().equals(current.direction().name())
                    || line.baseQuantity().compareTo(current.targetQuantity()) != 0) {
                throw conflict("Conversion snapshot changed and requires authorized draft review");
            }
        } else if (currentBase != line.baseUnitId() || !store.activeUnit(line.orderUnitId())
                || !store.activeUnit(line.baseUnitId())
                || (line.conversionId() != null && !store.activeConversion(line.conversionId()))) {
            throw invalid("Frozen order units or conversion are no longer eligible");
        }
        if (line.unitPrice().signum() <= 0) {
            throw invalid("Purchase price must be positive");
        }
        AcquisitionCost.perBaseUnit(line.unitPrice(), line.conversionFactor(), line.conversionDirection());
    }

    private Detail transition(long actor, Header order, DocumentStatus to, String action, String reason) {
        store.transition(order.id(), to, actor);
        var after = new HashMap<String, Object>(Map.of("status", to.name(),
                "version", order.version() + 1, "warehouseId", order.warehouseId()));
        if (reason != null) {
            after.put("reason", reason);
        }
        audit.recordAdministration(actor, action, "PURCHASE_ORDER", Long.toString(order.id()),
                Map.of("status", order.status().name(), "version", order.version()), after);
        return detail(order.id(), financial());
    }

    private List<Line> prepare(long actor, List<LineChange> changes, Map<Long, Line> existing, long supplier,
                               Set<Long> warehouses) {
        var baseUnits = lockOperational(actor, changes.stream().map(change -> product(change, existing)).toList(),
                supplier, warehouses);
        return changes.stream().map(change -> prepareLine(change, existing, baseUnits)).toList();
    }

    private Map<Long, Long> lockOperational(long actor, List<Long> products, long supplier, Set<Long> warehouses) {
        store.lockActorAndUnits(actor);
        Map<Long, Long> baseUnits = new HashMap<>();
        products.stream().distinct().sorted()
                .forEach(id -> baseUnits.put(id, store.lockProduct(id)
                        .orElseThrow(() -> invalid("Product must be active"))));
        if (!store.lockSupplier(supplier)) {
            throw invalid("Supplier must be active");
        }
        lockWarehouses(warehouses);
        return baseUnits;
    }

    private void lockWarehouses(Set<Long> warehouses) {
        for (long warehouse : warehouses.stream().sorted().toList()) {
            if (!store.lockWarehouse(warehouse)) {
                throw invalid("Warehouse must be active");
            }
        }
        access.requireAll(warehouses);
    }

    private Line prepareLine(LineChange change, Map<Long, Line> existing, Map<Long, Long> baseUnits) {
        var old = change.id() == null ? null : existing.get(change.id());
        long product = product(change, existing);
        long unit = change.orderUnitId() == null ? old.orderUnitId() : change.orderUnitId();
        BigDecimal quantity = change.quantity() == null ? old.quantity() : change.quantity();
        BigDecimal price = change.unitPrice() == null ? old.unitPrice() : change.unitPrice();
        long base = baseUnits.get(product);
        var snapshot = conversions.convert(unit, base, product, quantity);
        if (old != null && change.unitPrice() == null && change.orderUnitId() == null && change.productId() == null
                && (base != old.baseUnitId() || !Objects.equals(old.conversionId(), snapshot.conversionId())
                || !Objects.equals(old.conversionVersion(), snapshot.conversionVersion())
                || old.conversionFactor().compareTo(snapshot.factor()) != 0
                || !old.conversionDirection().equals(snapshot.direction().name()))) {
            throw conflict("Conversion changed and requires authorized price-basis review");
        }

        AcquisitionCost.perBaseUnit(price, snapshot.factor(), snapshot.direction().name());
        return new Line(old == null ? 0 : old.id(), product, unit, base, quantity, snapshot.targetQuantity(),
                snapshot.conversionId(), snapshot.conversionVersion(), snapshot.factor(), snapshot.direction().name(), price);
    }

    private static void verifyInput(List<LineChange> changes, Map<Long, Line> existing, Set<Long> removed) {
        if (!existing.keySet().containsAll(removed)) {
            throw new ResourceNotFoundException("Purchase order line not found");
        }
        var touched = new HashSet<>(removed);
        for (var change : changes) {
            if (change.id() == null) {
                requirePriceWrite();
                if (change.productId() == null || change.orderUnitId() == null
                        || change.quantity() == null || change.unitPrice() == null) {
                    throw invalid("New lines require product, unit, quantity and unit price");
                }
            } else {
                if (!existing.containsKey(change.id())) {
                    throw new ResourceNotFoundException("Purchase order line not found");
                }
                if (!touched.add(change.id())) {
                    throw invalid("Duplicate purchase order line operation");
                }
                if (change.unitPrice() != null || change.orderUnitId() != null || change.productId() != null) {
                    requirePriceWrite();
                }
            }
        }
    }

    private static long product(LineChange change, Map<Long, Line> existing) {
        return change.productId() == null ? existing.get(change.id()).productId() : change.productId();
    }

    private Header header(long id, boolean lock, boolean financial) {
        var scope = access.currentScope().warehouseIds();
        if (!scope.isEmpty()) {
            var result = store.header(id, scope, lock, financial);
            if (result.isPresent()) {
                return result.get();
            }
        }
        throw new ResourceNotFoundException("Purchase order not found");
    }

    private Detail detail(long id, boolean financial) {
        return new Detail(header(id, false, financial), store.lines(id, financial));
    }

    private void record(long actor, String action, long id, Detail before, Detail after) {
        audit.recordAdministration(actor, action, "PURCHASE_ORDER", Long.toString(id),
                before == null ? Map.of() : auditFields(before), auditFields(after));
    }

    private static Map<String, Object> auditFields(Detail detail) {
        var order = detail.order();
        return Map.of("warehouseId", order.warehouseId(), "supplierId", order.supplierId(),
                "version", order.version(), "status", order.status().name(),
                "lines", detail.lines().stream().map(line -> Map.of("id", line.id(), "productId", line.productId(),
                        "quantity", line.quantity(), "baseQuantity", line.baseQuantity())).toList());
    }

    private static <T> T patch(T value, Boolean clear, T old) {
        if (Boolean.TRUE.equals(clear)) {
            if (value != null) {
                throw invalid("Cannot set and clear the same field");
            }
            return null;
        }
        return value == null ? old : value;
    }

    private static List<LineChange> changes(List<LineChange> lines) {
        return lines == null ? List.of() : lines;
    }

    private static void requireDraft(Header order, long version) {
        if (order.status() != DocumentStatus.DRAFT || order.version() != version) {
            throw conflict("Purchase order is not an editable draft at the expected version");
        }
    }

    private static void requireState(Header order, DocumentStatus status, long version) {
        if (order.status() != status || order.version() != version) {
            throw conflict("Purchase order is not in the required state at the expected version");
        }
    }

    private static String sort(String sort) {
        return switch (sort) {
            case "createdAt,asc" -> "o.created_at ASC";
            case "createdAt,desc" -> "o.created_at DESC";
            case "code,asc" -> "o.code ASC";
            case "code,desc" -> "o.code DESC";
            case "status,asc" -> "o.status ASC";
            case "status,desc" -> "o.status DESC";
            default -> throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported purchase order sort");
        };
    }

    private static boolean financial() {
        return has("PURCHASE_ORDER_READ") && has("PURCHASE_COST_READ");
    }

    private static void requirePriceWrite() {
        if (!has("PURCHASE_PRICE_WRITE")) {
            throw new AccessDeniedException("Purchase price write access denied");
        }
    }

    private static boolean has(String permission) {
        return SecurityContextHolder.getContext().getAuthentication().getAuthorities().stream()
                .anyMatch(grant -> permission.equals(grant.getAuthority()));
    }

    private static BusinessException invalid(String message) {
        return new BusinessException(message);
    }

    private static ResponseStatusException conflict(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT, message);
    }
}
