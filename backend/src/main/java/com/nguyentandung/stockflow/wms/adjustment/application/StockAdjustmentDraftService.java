package com.nguyentandung.stockflow.wms.adjustment.application;

import static com.nguyentandung.stockflow.wms.adjustment.application.StockAdjustmentModels.*;

import com.nguyentandung.stockflow.wms.auth.application.AuthorizationGrants;
import com.nguyentandung.stockflow.wms.auth.application.PermissionResolver;
import com.nguyentandung.stockflow.wms.auth.application.WarehouseAccessService;
import com.nguyentandung.stockflow.wms.catalog.application.QuantityConversionService;
import com.nguyentandung.stockflow.wms.catalog.application.UnitModels;
import com.nguyentandung.stockflow.wms.inventory.application.StockAdjustmentPosting;
import com.nguyentandung.stockflow.wms.inventory.infrastructure.StockPostingRepository;
import com.nguyentandung.stockflow.wms.shared.exception.BusinessException;
import com.nguyentandung.stockflow.wms.shared.exception.ResourceNotFoundException;
import com.nguyentandung.stockflow.wms.shared.persistence.DocumentStatus;
import com.nguyentandung.stockflow.wms.system.application.SecurityAudit;
import com.nguyentandung.stockflow.wms.stocktaking.application.StocktakingCorrectionGuard;
import com.nguyentandung.stockflow.wms.adjustment.infrastructure.StockAdjustmentDraftStore;
import com.nguyentandung.stockflow.wms.adjustment.infrastructure.StockAdjustmentDraftStore.PostingOperation;
import com.nguyentandung.stockflow.wms.inventory.infrastructure.StockDocumentResourceLocks.Batch;
import com.nguyentandung.stockflow.wms.inventory.infrastructure.StockDocumentResourceLocks.Location;
import com.nguyentandung.stockflow.wms.inventory.infrastructure.StockDocumentResourceLocks.Product;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import com.nguyentandung.stockflow.wms.inventory.infrastructure.StockDocumentResourceLocks;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;

@Service
public class StockAdjustmentDraftService {
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private final StockAdjustmentDraftStore store;
    private final WarehouseAccessService access;
    private final PermissionResolver permissions;
    private final QuantityConversionService conversions;
    private final StockPostingRepository locks;
    private final SecurityAudit audit;
    private final StockDocumentResourceLocks resourceLocks;
    private final String currency;
    private final StockAdjustmentPosting inventory;
    private final JsonMapper json;
    private final StocktakingCorrectionGuard countCorrections;
    private static final String CREATE = "STOCK_ADJUSTMENT_CREATE";
    private static final String APPROVE = "STOCK_ADJUSTMENT_APPROVE";
    private static final String COMPLETE = "STOCK_ADJUSTMENT_COMPLETE";
    private static final String COST_WRITE = "STOCK_ADJUSTMENT_COST_WRITE";

    StockAdjustmentDraftService(StockAdjustmentDraftStore store, WarehouseAccessService access,
                              PermissionResolver permissions, QuantityConversionService conversions,
                              StockPostingRepository locks, StockDocumentResourceLocks resourceLocks, SecurityAudit audit,
                                  @Value("${stockflow.inventory.currency:VND}") String currency,
                                  StockAdjustmentPosting inventory, JsonMapper json, StocktakingCorrectionGuard countCorrections) {
        this.store = store;
        this.access = access;
        this.permissions = permissions;
        this.conversions = conversions;
        this.locks = locks;
        this.audit = audit;
        this.resourceLocks = resourceLocks;
        this.currency = currency;
        this.inventory = inventory;
        this.json = json;
        this.countCorrections = countCorrections;
    }

    @PreAuthorize("hasAuthority('STOCK_ADJUSTMENT_READ')")
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Page list(Filter filter) {
        String order = switch (filter.sort()) {
            case "createdAt,asc" -> "created_at ASC, id ASC";
            case "createdAt,desc" -> "created_at DESC, id DESC";
            case "code,asc" -> "code ASC, id ASC";
            case "code,desc" -> "code DESC, id DESC";
            default -> throw bad("Unsupported adjustment sort");
        };
        var scope = access.currentScope().warehouseIds();
        if (filter.warehouseId() != null && !scope.contains(filter.warehouseId())) {
            throw new AccessDeniedException("Warehouse access denied");
        }
        return scope.isEmpty() ? new Page(List.of(), filter.page(), filter.size(), 0) : store.list(filter, scope, order);
    }

    @PreAuthorize("hasAuthority('STOCK_ADJUSTMENT_READ')")
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Detail get(long id) {
        return project(detail(document(id, false)), WarehouseAccessService.currentPrincipal().grants());
    }

    @PreAuthorize("hasAuthority('STOCK_ADJUSTMENT_CREATE')")
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Object create(Create request) {
        long warehouse = request.warehouseId();
        access.requireAll(Set.of(warehouse));
        var inputs = changes(request.lines());
        if (inputs.stream().anyMatch(line -> line.id() != null)) {
            throw bad("New adjustment lines cannot include IDs");
        }
        long actor = WarehouseAccessService.currentPrincipal().userId();
        var resources = lockTerms(actor, warehouse, inputs, CREATE);
        boolean priced = containsIncrease(inputs);
        var effective = requireWarehouseAuthority(warehouse, CREATE);
        requireCatalogGrants(effective, inputs);
        requireCostGrant(effective, priced);
        var prepared = resolveTerms(warehouse, inputs, resources);
        int year = LocalDate.now(BUSINESS_ZONE).getYear();
        for (int attempt = 0; attempt < 100; attempt++) {
            String code = String.format(Locale.ROOT, "SA-%04d-%06d", year, store.nextNumber(year));
            effective = requireWarehouseAuthority(warehouse, CREATE);
            requireCatalogGrants(effective, inputs);
            requireCostGrant(effective, priced);
            var inserted = store.insert(code, request, actor);
            if (inserted.isPresent()) {
                var created = document(inserted.get(), false);
                prepared.forEach(line -> store.saveLine(created, line));
                var after = detail(created);
                audit.recordAdministration(actor, "STOCK_ADJUSTMENT_CREATED", "STOCK_ADJUSTMENT", Long.toString(created.id()),
                        Map.of(), auditFields(after));
                return mutationResponse(after, effective);
            }
        }
        throw conflict("Adjustment numbering conflict");
    }

    @PreAuthorize("hasAuthority('STOCK_ADJUSTMENT_CREATE')")
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Object update(long id, Patch request) {
        var candidate = document(id, false);
        long version = request.version();
        requireDraft(candidate, version);
        var inputs = changes(request.lines());
        var removed = request.removeLineIds() == null ? List.<Long>of() : request.removeLineIds();
        long actor = WarehouseAccessService.currentPrincipal().userId();
        var resources = lockTerms(actor, candidate.warehouseId(), inputs, CREATE);
        var locked = document(id, true);
        var effective = requireWarehouseAuthority(locked.warehouseId(), CREATE);
        requireCatalogGrants(effective, inputs);
        requireDraft(locked, version);
        var before = detail(locked);
        if (!inputs.isEmpty() || !removed.isEmpty()) {
            countCorrections.requireUnlinkedLines(id);
        }
        var touched = new HashSet<>(removed);
        inputs.stream().map(LineInput::id).filter(Objects::nonNull).forEach(touched::add);
        requireCostGrant(effective, containsIncrease(inputs)
                || before.lines().stream().anyMatch(line -> touched.contains(line.id()) && line.direction() == Direction.INCREASE));
        var prepared = resolveTerms(candidate.warehouseId(), inputs, resources);
        validateChanges(before.lines(), prepared, removed);
        var date = patch(request.documentDate(), request.clearDocumentDate(), locked.documentDate());
        var note = patch(request.note(), request.clearNote(), locked.note());
        store.deleteLines(id, removed);
        prepared.forEach(line -> store.saveLine(locked, line));
        String reason = request.reason() == null ? locked.reason() : request.reason().strip();
        if (reason.isBlank()) {
            throw bad("Adjustment reason is required");
        }
        store.update(id, date, note, reason, actor);
        var after = detail(document(id, false));
        audit.recordAdministration(actor, "STOCK_ADJUSTMENT_UPDATED", "STOCK_ADJUSTMENT", Long.toString(id),
                auditFields(before), auditFields(after));
        return mutationResponse(after, effective);
    }

    @PreAuthorize("hasAuthority('STOCK_ADJUSTMENT_CREATE')")
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Object submit(long id, long version) {
        return checkAndTransition(id, version, DocumentStatus.DRAFT, DocumentStatus.PENDING_APPROVAL,
                "STOCK_ADJUSTMENT_SUBMITTED");
    }

    @PreAuthorize("hasAuthority('STOCK_ADJUSTMENT_APPROVE')")
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Object approve(long id, long version) {
        return checkAndTransition(id, version, DocumentStatus.PENDING_APPROVAL, DocumentStatus.CONFIRMED,
                "STOCK_ADJUSTMENT_APPROVED");
    }

    @PreAuthorize("hasAnyAuthority('STOCK_ADJUSTMENT_CREATE','STOCK_ADJUSTMENT_APPROVE')")
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Object cancel(long id, long version, String reason) {
        var candidate = document(id, false);
        String grant = cancellationGrant(candidate.status());
        requireState(candidate, candidate.status(), version);
        long actor = WarehouseAccessService.currentPrincipal().userId();
        locks.lockActor(actor);
        lockWarehouse(candidate.warehouseId(), grant);
        var locked = document(id, true);
        var effective = requireWarehouseAuthority(locked.warehouseId(), grant);
        requireState(locked, candidate.status(), version);
        return transition(detail(locked), DocumentStatus.CANCELLED, actor, reason.strip(), "STOCK_ADJUSTMENT_CANCELLED", effective);
    }

    @PreAuthorize("hasAuthority('STOCK_ADJUSTMENT_COMPLETE')")
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Posted post(long id, long version, UUID key) {
        var candidate = document(id, false);
        long warehouse = candidate.warehouseId();
        long actor = WarehouseAccessService.currentPrincipal().userId();
        byte[] digest = postingDigest(candidate, version);
        var recorded = store.operation(key);
        if (recorded.isPresent()) {
            locks.lockActor(actor);
            lockWarehouse(warehouse, COMPLETE);
            return replay(recorded.get(), id, version, digest);
        }

        var lines = store.lines(id);
        var inputs = lineInputs(lines);
        var resources = lockTerms(actor, warehouse, inputs, COMPLETE);
        var pools = inventory.lockPools(warehouse, lines.stream().map(Line::productId).toList());
        var locked = document(id, true);
        var effective = requireWarehouseAuthority(warehouse, COMPLETE);
        recorded = store.operation(key);
        if (recorded.isPresent()) {
            return replay(recorded.get(), id, version, digest);
        }
        requireState(locked, DocumentStatus.CONFIRMED, version);
        requireCatalogGrants(effective, inputs);
        requireCostGrant(effective, lines.stream().anyMatch(line -> line.direction() == Direction.INCREASE));
        if (locked.documentDate() != null && locked.documentDate().isAfter(LocalDate.now(BUSINESS_ZONE))) {
            throw new BusinessException("Adjustment document date cannot be in the future");
        }
        if (locked.approvedBy() == null || locked.submittedBy() == null || locked.approvedAt() == null
                || locked.submittedAt() == null || locked.approvedBy() == locked.createdBy()
                || locked.approvedBy().equals(locked.submittedBy()) || locked.approvedAt().isBefore(locked.submittedAt())) {
            throw conflict("Adjustment approval evidence requires reconciliation");
        }
        if (lines.isEmpty() || !store.lines(id).equals(lines)) {
            throw conflict("Adjustment lines changed during posting admission");
        }
        requireCurrentSnapshots(lines, resolveTerms(warehouse, inputs, resources), false);
        countCorrections.requireCurrentObservation(id);
        inventory.post(id, warehouse, lines.stream().map(StockAdjustmentDraftService::postingLine).toList(), pools);
        var receipt = store.completePosting(id, version, actor, key, digest)
                .orElseThrow(StockAdjustmentDraftService::postingConflict);
        audit.recordAdministration(actor, "STOCK_ADJUSTMENT_POSTED", "STOCK_ADJUSTMENT", Long.toString(id),
                Map.of("status", locked.status().name(), "version", version),
                Map.of("status", DocumentStatus.COMPLETED.name(), "version", version + 1,
                        "operationId", key.toString(), "warehouseId", warehouse));
        var admitted = requireWarehouseAuthority(warehouse, COMPLETE);
        requireCatalogGrants(admitted, inputs);
        requireCostGrant(admitted, containsIncrease(inputs));
        return json.readValue(receipt, Posted.class);
    }

    private Posted replay(PostingOperation recorded, long id, long version, byte[] digest) {
        if (recorded.document() != id || recorded.admittedVersion() != version
                || !MessageDigest.isEqual(recorded.digest(), digest)) {
            throw postingConflict();
        }
        return json.readValue(recorded.receipt(), Posted.class);
    }

    private static byte[] postingDigest(Document document, long version) {
        String payload = String.join("\n", "stockflow.stock-adjustment.post.v1",
                Long.toString(document.warehouseId()), Long.toString(document.id()), Long.toString(version));
        try {
            return MessageDigest.getInstance("SHA-256").digest(payload.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    private static StockAdjustmentPosting.Delta postingLine(Line line) {
        var snapshot = line.conversion();
        var evidence = new UnitModels.QuantityView(line.productId(), line.enteredUnitId(), line.baseUnitId(),
                line.enteredQuantity(), line.baseQuantity(), snapshot.id(), snapshot.version(), null,
                snapshot.factor(), UnitModels.Direction.valueOf(snapshot.direction()));
        var financial = line.financial();
        return new StockAdjustmentPosting.Delta(line.id(), line.locationId(), line.productId(), line.batchId(),
                line.direction() == Direction.INCREASE, evidence, financial == null ? null : financial.currency(),
                financial == null ? null : financial.positiveUnitCost());
    }

    private static ResponseStatusException postingConflict() {
        return conflict("Adjustment posting conflicts");
    }

    private Object checkAndTransition(long id, long version, DocumentStatus expected, DocumentStatus next, String action) {
        var candidate = document(id, false);
        requireState(candidate, expected, version);
        long actor = WarehouseAccessService.currentPrincipal().userId();
        if (next == DocumentStatus.CONFIRMED
                && (actor == candidate.createdBy() || Objects.equals(actor, candidate.submittedBy()))) {
            throw new AccessDeniedException("The adjustment checker must differ from both makers");
        }
        var lines = store.lines(id);
        if (lines.isEmpty()) {
            throw conflict("A adjustment needs at least one line");
        }
        var inputs = lineInputs(lines);
        String grant = expected == DocumentStatus.DRAFT ? CREATE : APPROVE;
        var resources = lockTerms(actor, candidate.warehouseId(), inputs, grant);
        var locked = document(id, true);
        var effective = requireWarehouseAuthority(locked.warehouseId(), grant);
        requireCatalogGrants(effective, inputs);
        requireCostGrant(effective, containsIncrease(inputs));
        requireState(locked, expected, version);
        List<Line> resolved;
        try {
            resolved = resolveTerms(candidate.warehouseId(), inputs, resources);
        } catch (BusinessException e) {
            throw new BusinessException(expected == DocumentStatus.DRAFT
                    ? "Replace ineligible adjustment draft lines before submitting"
                    : "Cancel and recreate the adjustment with eligible lines");
        }
        var before = detail(locked);
        if (!before.lines().equals(lines)) {
            throw conflict("Adjustment lines changed during transition");
        }
        requireCurrentSnapshots(lines, resolved, expected == DocumentStatus.DRAFT);
        return transition(before, next, actor, null, action, effective);
    }

    private static List<LineInput> lineInputs(List<Line> lines) {
        return lines.stream().map(line -> new LineInput(line.id(), line.locationId(), line.productId(), line.batchId(),
                line.enteredUnitId(), line.enteredQuantity(), line.direction(), line.evidenceReference(),
                line.financial() == null ? null : line.financial().positiveUnitCost())).toList();
    }

    private static void requireCurrentSnapshots(List<Line> lines, List<Line> resolved, boolean draft) {
        for (int i = 0; i < lines.size(); i++) {
            if (!sameSnapshot(lines.get(i), resolved.get(i))) {
                throw conflict(draft ? "Replace draft lines with outdated conversion snapshots"
                        : "Cancel and recreate the adjustment with outdated conversion snapshots");
            }
        }
    }

    private Object transition(Detail before, DocumentStatus next, long actor, String reason, String action, AuthorizationGrants effective) {
        long id = before.document().id();
        store.transition(id, next, actor, reason);
        var after = detail(document(id, false));
        audit.recordAdministration(actor, action, "STOCK_ADJUSTMENT", Long.toString(id),
                auditFields(before), auditFields(after));
        return mutationResponse(after, effective);
    }

    private static boolean sameSnapshot(Line stored, Line resolved) {
        var historical = stored.conversion();
        var current = resolved.conversion();
        return stored.baseUnitId() == resolved.baseUnitId() && stored.baseQuantity().compareTo(resolved.baseQuantity()) == 0
                && Objects.equals(historical.id(), current.id()) && Objects.equals(historical.version(), current.version())
                && Objects.equals(stored.financial(), resolved.financial())
                && historical.direction().equals(current.direction()) && historical.factor().compareTo(current.factor()) == 0;
    }

    private static String cancellationGrant(DocumentStatus status) {
        return switch (status) {
            case DRAFT -> CREATE;
            case PENDING_APPROVAL, CONFIRMED -> APPROVE;
            default -> throw conflict("Adjustment cannot be cancelled");
        };
    }

    private record Resources(Map<Long, Product> products, Map<Long, Batch> batches, Map<Long, Long> locations) {}

    private Resources lockTerms(long actor, long warehouse, List<LineInput> inputs, String grant) {
        locks.lockActor(actor);
        if (!inputs.isEmpty()) {
            locks.lockUnits();
        }
        var products = resourceLocks.lockProducts(inputs.stream().map(LineInput::productId).distinct().toList())
                .stream().collect(Collectors.toMap(Product::id, Function.identity()));
        var batches = resourceLocks.lockBatches(inputs.stream().map(LineInput::batchId)
                        .filter(Objects::nonNull).distinct().toList())
                .stream().collect(Collectors.toMap(Batch::id, Function.identity()));
        lockWarehouse(warehouse, grant);
        var locations = resourceLocks.lockLocations(inputs.stream().map(LineInput::locationId).distinct().toList(),
                        Set.of(warehouse))
                .stream().collect(Collectors.toMap(Location::id, Location::warehouseId));
        return new Resources(products, batches, locations);
    }

    private AuthorizationGrants lockWarehouse(long warehouse, String grant) {
        if (resourceLocks.lockWarehouses(Set.of(warehouse)).isEmpty()) {
            throw new AccessDeniedException("Warehouse access denied");
        }
        return requireWarehouseAuthority(warehouse, grant);
    }

    private AuthorizationGrants requireWarehouseAuthority(long warehouse, String grant) {
        var session = WarehouseAccessService.currentPrincipal();
        return permissions.resolveSession(session)
                .filter(effective -> access.hasWarehouseGrants(session.userId(), effective, warehouse, grant))
                .orElseThrow(() -> new AccessDeniedException("Adjustment authority or warehouse access denied"));
    }

    private static void requireCostGrant(AuthorizationGrants effective, boolean priced) {
        if (priced && (!effective.roles().contains("ADMIN") || !effective.permissions().contains(COST_WRITE))) {
            throw new AccessDeniedException("Adjustment cost write permission denied");
        }
    }

    private List<Line> resolveTerms(long warehouse, List<LineInput> inputs, Resources resources) {
        String pinned = containsIncrease(inputs) ? store.pinnedCurrency().orElse(currency) : null;
        return inputs.stream().map(line -> prepareLine(line, warehouse, resources, pinned)).toList();
    }

    private static boolean containsIncrease(List<LineInput> inputs) {
        return inputs.stream().anyMatch(line -> line.direction() == Direction.INCREASE);
    }

    private static void requireCatalogGrants(AuthorizationGrants effective, List<LineInput> inputs) {
        if (!inputs.isEmpty() && !effective.permissions().containsAll(List.of("UNIT_READ", "PRODUCT_READ"))) {
            throw new AccessDeniedException("Catalog resolution permission denied");
        }
    }

    private Line prepareLine(LineInput line, long warehouse, Resources resources, String pinned) {
        Financial financial = switch (line.direction()) {
            case INCREASE -> {
                if (line.positiveUnitCost() == null) {
                    throw bad("An increase requires positive base-unit cost");
                }
                yield new Financial(pinned, line.positiveUnitCost());
            }
            case DECREASE -> {
                if (line.positiveUnitCost() != null) {
                    throw bad("A decrease cannot have a unit cost");
                }
                yield null;
            }
        };
        if (!Objects.equals(resources.locations().get(line.locationId()), warehouse)) {
            throw new BusinessException("Adjustment requires an active location owned by the selected warehouse");
        }
        var product = resources.products().get(line.productId());
        if (product == null || product.trackExpiry() || product.trackBatch() != (line.batchId() != null)) {
            throw new BusinessException("Adjustment product or batch policy is ineligible");
        }
        if (line.batchId() != null) {
            var batch = resources.batches().get(line.batchId());
            if (batch == null || batch.productId() != product.id() || batch.expiresOn() != null) {
                throw new BusinessException("Adjustment batch is ineligible for the product");
            }
        }
        try {
            var snapshot = conversions.resolveDocumentQuantity(line.enteredUnitId(), product.baseUnitId(),
                    product.id(), line.enteredQuantity());
            if (snapshot.targetQuantity().signum() <= 0) {
                throw new BusinessException("Converted adjustment quantity must be positive");
            }
            return new Line(line.id() == null ? 0 : line.id(), line.locationId(),
                    product.id(), line.batchId(), line.enteredUnitId(), line.enteredQuantity(), product.baseUnitId(),
                    snapshot.targetQuantity(), new Conversion(snapshot.conversionId(), snapshot.conversionVersion(),
                            snapshot.direction().name(), snapshot.factor()), line.direction(), line.evidenceReference().strip(), financial);
        } catch (ResourceNotFoundException e) {
            throw new BusinessException("Adjustment conversion unit or product is ineligible");
        }
    }

    private static void validateChanges(List<Line> current, List<Line> prepared, List<Long> removed) {
        var owned = current.stream().map(Line::id).collect(Collectors.toSet());
        var touched = new HashSet<Long>();
        Stream.concat(removed.stream(), prepared.stream().map(Line::id).filter(id -> id != 0)).forEach(id -> {
            if (!owned.contains(id)) {
                throw new ResourceNotFoundException("Adjustment line not found");
            }
            if (!touched.add(id)) {
                throw bad("Duplicate adjustment line operation");
            }
        });
        if (current.size() - removed.size() + prepared.stream().filter(line -> line.id() == 0).count() > 200) {
            throw bad("A adjustment draft can contain at most 200 lines");
        }
    }

    private Document document(long id, boolean lock) {
        var scope = access.currentScope().warehouseIds();
        if (!scope.isEmpty()) {
            var document = store.document(id, scope, lock);
            if (document.isPresent()) {
                return document.get();
            }
        }
        throw new ResourceNotFoundException("Adjustment not found");
    }

    private Detail detail(Document document) {
        return new Detail(document, store.lines(document.id()));
    }

    private static Object mutationResponse(Detail detail, AuthorizationGrants effective) {
        var document = detail.document();
        return effective.permissions().contains("STOCK_ADJUSTMENT_READ")
                ? project(detail, effective) : new Summary(document.id(), document.status(), document.version());
    }

    private static Detail project(Detail detail, AuthorizationGrants effective) {
        return effective.permissions().containsAll(List.of("INVENTORY_READ", "INVENTORY_COST_READ"))
                ? detail : new Detail(detail.document(), detail.lines().stream().map(Line::withoutFinancial).toList());
    }

    private static Map<String, ?> auditFields(Detail detail) {
        var document = detail.document();
        var fields = new LinkedHashMap<String, Object>();
        fields.put("warehouseId", document.warehouseId());
        fields.put("status", document.status().name());
        fields.put("version", document.version());
        fields.put("reason", document.reason());
        fields.put("lines", detail.lines().stream().map(Line::withoutFinancial).toList());
        if (document.submittedBy() != null) {
            fields.put("submittedBy", document.submittedBy());
            fields.put("submittedAt", document.submittedAt().toString());
        }
        if (document.approvedBy() != null) {
            fields.put("approvedBy", document.approvedBy());
            fields.put("approvedAt", document.approvedAt().toString());
        }
        if (document.cancelledBy() != null) {
            fields.put("cancelledBy", document.cancelledBy());
            fields.put("cancelledAt", document.cancelledAt().toString());
            fields.put("cancellationReason", document.cancellationReason());
        }
        return fields;
    }

    private static List<LineInput> changes(List<LineInput> lines) {
        return lines == null ? List.of() : lines;
    }

    private static void requireDraft(Document document, long version) {
        requireState(document, DocumentStatus.DRAFT, version);
    }

    private static void requireState(Document document, DocumentStatus status, long version) {
        if (document.status() != status || document.version() != version || version == Long.MAX_VALUE) {
            throw conflict("Adjustment state or version conflicts");
        }
    }

    private static <T> T patch(T requested, Boolean clear, T current) {
        if (Boolean.TRUE.equals(clear)) {
            if (requested != null) {
                throw bad("Cannot set and clear the same field");
            }
            return null;
        }
        return requested == null ? current : requested;
    }

    private static ResponseStatusException bad(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }

    private static ResponseStatusException conflict(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT, message);
    }
}
