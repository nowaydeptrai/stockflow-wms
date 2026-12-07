package com.nguyentandung.stockflow.wms.transfer.application;

import static com.nguyentandung.stockflow.wms.transfer.application.StockTransferModels.*;

import com.nguyentandung.stockflow.wms.auth.application.AuthorizationGrants;
import com.nguyentandung.stockflow.wms.auth.application.PermissionResolver;
import com.nguyentandung.stockflow.wms.auth.application.WarehouseAccessService;
import com.nguyentandung.stockflow.wms.catalog.application.QuantityConversionService;
import com.nguyentandung.stockflow.wms.catalog.application.UnitModels.Direction;
import com.nguyentandung.stockflow.wms.catalog.application.UnitModels.QuantityView;
import com.nguyentandung.stockflow.wms.inventory.application.StockTransferPosting;
import com.nguyentandung.stockflow.wms.inventory.application.StockTransferPosting.LegPair;
import com.nguyentandung.stockflow.wms.inventory.infrastructure.StockPostingRepository;
import com.nguyentandung.stockflow.wms.shared.exception.BusinessException;
import com.nguyentandung.stockflow.wms.shared.exception.ResourceNotFoundException;
import com.nguyentandung.stockflow.wms.shared.persistence.DocumentStatus;
import com.nguyentandung.stockflow.wms.system.application.SecurityAudit;
import com.nguyentandung.stockflow.wms.transfer.infrastructure.StockTransferDraftStore;
import com.nguyentandung.stockflow.wms.inventory.infrastructure.StockDocumentResourceLocks;
import com.nguyentandung.stockflow.wms.inventory.infrastructure.StockDocumentResourceLocks.Batch;
import com.nguyentandung.stockflow.wms.inventory.infrastructure.StockDocumentResourceLocks.Location;
import com.nguyentandung.stockflow.wms.inventory.infrastructure.StockDocumentResourceLocks.Product;
import com.nguyentandung.stockflow.wms.transfer.infrastructure.StockTransferDraftStore.PostingOperation;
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
import java.util.TreeSet;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;

@Service
public class StockTransferDraftService {
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private final StockTransferDraftStore store;
    private final WarehouseAccessService access;
    private final PermissionResolver permissions;
    private final QuantityConversionService conversions;
    private final StockPostingRepository locks;
    private final StockDocumentResourceLocks resourceLocks;
    private final SecurityAudit audit;
    private final StockTransferPosting inventory;
    private final JsonMapper json;

    StockTransferDraftService(StockTransferDraftStore store, WarehouseAccessService access,
                              PermissionResolver permissions, QuantityConversionService conversions,
                              StockPostingRepository locks, StockDocumentResourceLocks resourceLocks, SecurityAudit audit,
                              StockTransferPosting inventory, JsonMapper json) {
        this.store = store;
        this.access = access;
        this.permissions = permissions;
        this.conversions = conversions;
        this.locks = locks;
        this.resourceLocks = resourceLocks;
        this.audit = audit;
        this.inventory = inventory;
        this.json = json;
    }

    @PreAuthorize("hasAuthority('STOCK_TRANSFER_READ')")
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Page list(Filter filter) {
        String order = switch (filter.sort()) {
            case "createdAt,asc" -> "created_at ASC, id ASC";
            case "createdAt,desc" -> "created_at DESC, id DESC";
            case "code,asc" -> "code ASC, id ASC";
            case "code,desc" -> "code DESC, id DESC";
            default -> throw bad("Unsupported transfer sort");
        };
        var scope = access.currentScope().warehouseIds();
        if ((filter.sourceWarehouseId() != null && !scope.contains(filter.sourceWarehouseId()))
                || (filter.destinationWarehouseId() != null && !scope.contains(filter.destinationWarehouseId()))) {
            throw new AccessDeniedException("Warehouse access denied");
        }
        return scope.isEmpty() ? new Page(List.of(), filter.page(), filter.size(), 0) : store.list(filter, scope, order);
    }

    @PreAuthorize("hasAuthority('STOCK_TRANSFER_READ')")
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Detail get(long id) {
        return detail(document(id, false));
    }

    @PreAuthorize("hasAuthority('STOCK_TRANSFER_CREATE')")
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Object create(Create request) {
        long source = request.sourceWarehouseId();
        long destination = request.destinationWarehouseId();
        access.requireAll(warehouses(source, destination));
        var inputs = changes(request.lines());
        if (inputs.stream().anyMatch(line -> line.id() != null)) {
            throw bad("New transfer lines cannot include IDs");
        }
        long actor = WarehouseAccessService.currentPrincipal().userId();
        var resources = lockTerms(actor, source, destination, inputs);
        var effective = requireAuthority(source, destination, "STOCK_TRANSFER_CREATE");
        requireCatalogGrants(effective, inputs);
        var prepared = resolveTerms(source, destination, inputs, resources);
        int year = LocalDate.now(BUSINESS_ZONE).getYear();
        for (int attempt = 0; attempt < 100; attempt++) {
            String code = String.format(Locale.ROOT, "ST-%04d-%06d", year, store.nextNumber(year));
            effective = requireAuthority(source, destination, "STOCK_TRANSFER_CREATE");
            requireCatalogGrants(effective, inputs);
            var inserted = store.insert(code, request, actor);
            if (inserted.isPresent()) {
                var created = document(inserted.get(), false);
                prepared.forEach(line -> store.saveLine(created, line));
                var after = detail(created);
                audit.recordAdministration(actor, "STOCK_TRANSFER_CREATED", "STOCK_TRANSFER", Long.toString(created.id()),
                        Map.of(), auditFields(after));
                return mutationResponse(after, effective);
            }
        }
        throw conflict("Transfer numbering conflict");
    }

    @PreAuthorize("hasAuthority('STOCK_TRANSFER_CREATE')")
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Object update(long id, Patch request) {
        var candidate = document(id, false);
        long version = request.version();
        requireDraft(candidate, version);
        var inputs = changes(request.lines());
        var removed = request.removeLineIds() == null ? List.<Long>of() : request.removeLineIds();
        long actor = WarehouseAccessService.currentPrincipal().userId();
        long source = candidate.sourceWarehouseId();
        long destination = candidate.destinationWarehouseId();
        var resources = lockTerms(actor, source, destination, inputs);
        var locked = document(id, true);
        var effective = requireAuthority(source, destination, "STOCK_TRANSFER_CREATE");
        requireCatalogGrants(effective, inputs);
        requireDraft(locked, version);
        var prepared = resolveTerms(source, destination, inputs, resources);
        var before = detail(locked);
        validateChanges(before.lines(), prepared, removed);
        var date = patch(request.documentDate(), request.clearDocumentDate(), locked.documentDate());
        var note = patch(request.note(), request.clearNote(), locked.note());
        store.deleteLines(id, removed);
        prepared.forEach(line -> store.saveLine(locked, line));
        store.update(id, date, note, actor);
        var after = detail(document(id, false));
        audit.recordAdministration(actor, "STOCK_TRANSFER_UPDATED", "STOCK_TRANSFER", Long.toString(id),
                auditFields(before), auditFields(after));
        return mutationResponse(after, effective);
    }

    @PreAuthorize("hasAuthority('STOCK_TRANSFER_CREATE')")
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Object submit(long id, long version) {
        return checkAndTransition(id, version, DocumentStatus.DRAFT, DocumentStatus.PENDING_APPROVAL,
                "STOCK_TRANSFER_SUBMITTED");
    }

    @PreAuthorize("hasAuthority('STOCK_TRANSFER_APPROVE')")
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Object approve(long id, long version) {
        return checkAndTransition(id, version, DocumentStatus.PENDING_APPROVAL, DocumentStatus.CONFIRMED,
                "STOCK_TRANSFER_APPROVED");
    }

    @PreAuthorize("hasAnyAuthority('STOCK_TRANSFER_CREATE','STOCK_TRANSFER_APPROVE')")
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Object cancel(long id, long version, String reason) {
        var candidate = document(id, false);
        String grant = cancellationGrant(candidate.status());
        requireState(candidate, candidate.status(), version);
        long actor = WarehouseAccessService.currentPrincipal().userId();
        locks.lockActor(actor);
        lockWarehouses(warehouses(candidate.sourceWarehouseId(), candidate.destinationWarehouseId()));
        var locked = document(id, true);
        var effective = requireAuthority(locked.sourceWarehouseId(), locked.destinationWarehouseId(), grant);
        requireState(locked, candidate.status(), version);
        return transition(detail(locked), DocumentStatus.CANCELLED, actor, reason.strip(), "STOCK_TRANSFER_CANCELLED", effective);
    }

    @PreAuthorize("hasAuthority('STOCK_TRANSFER_COMPLETE')")
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Posted post(long id, long version, UUID key) {
        var candidate = document(id, false);
        long source = candidate.sourceWarehouseId();
        long destination = candidate.destinationWarehouseId();
        long actor = WarehouseAccessService.currentPrincipal().userId();
        byte[] digest = postingDigest(candidate, version);
        var recorded = store.operation(key);
        if (recorded.isPresent()) {
            locks.lockActor(actor);
            lockWarehouses(warehouses(source, destination));
            requireAuthority(source, destination, "STOCK_TRANSFER_COMPLETE");
            return replay(recorded.get(), id, version, digest);
        }

        var lines = store.lines(id);
        var inputs = lineInputs(lines);
        var resources = lockTerms(actor, source, destination, inputs);
        var pools = inventory.lockPools(source, destination, lines.stream().map(Line::productId).toList());
        var locked = document(id, true);
        var effective = requireAuthority(source, destination, "STOCK_TRANSFER_COMPLETE");
        recorded = store.operation(key);
        if (recorded.isPresent()) {
            return replay(recorded.get(), id, version, digest);
        }
        requireState(locked, DocumentStatus.CONFIRMED, version);
        if (!effective.permissions().containsAll(List.of("UNIT_READ", "PRODUCT_READ"))) {
            throw new AccessDeniedException("Catalog resolution permission denied");
        }
        if (locked.documentDate() != null && locked.documentDate().isAfter(LocalDate.now(BUSINESS_ZONE))) {
            throw new BusinessException("Transfer document date cannot be in the future");
        }
        if (lines.isEmpty() || !store.lines(id).equals(lines)) {
            throw conflict("Transfer lines changed during posting admission");
        }
        var resolved = resolveTerms(source, destination, inputs, resources);
        requireCurrentSnapshots(lines, resolved, false);
        inventory.post(id, source, destination, lines.stream().map(StockTransferDraftService::postingLine).toList(), pools);
        var receipt = store.completePosting(id, version, actor, key, digest)
                .orElseThrow(StockTransferDraftService::postingConflict);
        audit.recordAdministration(actor, "STOCK_TRANSFER_POSTED", "STOCK_TRANSFER", Long.toString(id),
                Map.of("status", locked.status().name(), "version", version),
                Map.of("status", DocumentStatus.COMPLETED.name(), "version", version + 1, "operationId", key.toString(),
                        "sourceWarehouseId", source, "destinationWarehouseId", destination));
        requireCatalogGrants(requireAuthority(source, destination, "STOCK_TRANSFER_COMPLETE"), inputs);
        return json.readValue(receipt, Posted.class);
    }

    private Posted replay(PostingOperation recorded, long id, long version, byte[] digest) {
        if (recorded.document() != id || recorded.admittedVersion() != version
                || !MessageDigest.isEqual(recorded.digest(), digest)) {
            throw postingConflict();
        }
        return json.readValue(recorded.receipt(), Posted.class);
    }

    private AuthorizationGrants requireAuthority(long source, long destination, String grant) {
        var session = WarehouseAccessService.currentPrincipal();
        return permissions.resolveSession(session)
                .filter(grants -> access.hasWarehouseGrants(session.userId(), grants, source, grant)
                        && (source == destination || access.hasWarehouseGrants(session.userId(), grants, destination, grant)))
                .orElseThrow(() -> new AccessDeniedException("Transfer authority or warehouse access denied"));
    }

    private static byte[] postingDigest(Document document, long version) {
        String payload = String.join("\n", "stockflow.stock-transfer.post.v1", Long.toString(document.sourceWarehouseId()),
                Long.toString(document.destinationWarehouseId()), Long.toString(document.id()), Long.toString(version));
        try {
            return MessageDigest.getInstance("SHA-256").digest(payload.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    private static LegPair postingLine(Line line) {
        var snapshot = line.conversion();
        var evidence = new QuantityView(line.productId(), line.enteredUnitId(), line.baseUnitId(), line.enteredQuantity(),
                line.baseQuantity(), snapshot.id(), snapshot.version(), null, snapshot.factor(),
                Direction.valueOf(snapshot.direction()));
        return new LegPair(line.id(), line.productId(), line.batchId(), line.sourceLocationId(),
                line.destinationLocationId(), evidence);
    }

    private static ResponseStatusException postingConflict() {
        return conflict("Transfer posting conflicts");
    }

    private Object checkAndTransition(long id, long version, DocumentStatus expected, DocumentStatus next, String action) {
        var candidate = document(id, false);
        requireState(candidate, expected, version);
        long actor = WarehouseAccessService.currentPrincipal().userId();
        if (next == DocumentStatus.CONFIRMED
                && (actor == candidate.createdBy() || Objects.equals(actor, candidate.submittedBy()))) {
            throw new AccessDeniedException("The transfer checker must differ from both makers");
        }
        var lines = store.lines(id);
        if (lines.isEmpty()) {
            throw conflict("A transfer needs at least one line");
        }
        var inputs = lineInputs(lines);
        long source = candidate.sourceWarehouseId();
        long destination = candidate.destinationWarehouseId();
        var resources = lockTerms(actor, source, destination, inputs);
        var locked = document(id, true);
        var effective = requireAuthority(source, destination,
                expected == DocumentStatus.DRAFT ? "STOCK_TRANSFER_CREATE" : "STOCK_TRANSFER_APPROVE");
        requireCatalogGrants(effective, inputs);
        requireState(locked, expected, version);
        List<Line> resolved;
        try {
            resolved = resolveTerms(source, destination, inputs, resources);
        } catch (BusinessException e) {
            throw new BusinessException(expected == DocumentStatus.DRAFT
                    ? "Replace ineligible transfer draft lines before submitting"
                    : "Cancel and recreate the transfer with eligible lines");
        }
        var before = detail(locked);
        if (!before.lines().equals(lines)) {
            throw conflict("Transfer lines changed during transition");
        }
        requireCurrentSnapshots(lines, resolved, expected == DocumentStatus.DRAFT);
        return transition(before, next, actor, null, action, effective);
    }

    private static List<LineInput> lineInputs(List<Line> lines) {
        return lines.stream().map(line -> new LineInput(line.id(), line.sourceLocationId(),
                line.destinationLocationId(), line.productId(), line.batchId(),
                line.enteredUnitId(), line.enteredQuantity())).toList();
    }

    private static void requireCurrentSnapshots(List<Line> lines, List<Line> resolved, boolean draft) {
        for (int i = 0; i < lines.size(); i++) {
            if (!sameSnapshot(lines.get(i), resolved.get(i))) {
                throw conflict(draft ? "Replace draft lines with outdated conversion snapshots"
                        : "Cancel and recreate the transfer with outdated conversion snapshots");
            }
        }
    }

    private Object transition(Detail before, DocumentStatus next, long actor, String reason, String action,
                              AuthorizationGrants effective) {
        long id = before.document().id();
        store.transition(id, next, actor, reason);
        var after = detail(document(id, false));
        audit.recordAdministration(actor, action, "STOCK_TRANSFER", Long.toString(id),
                auditFields(before), auditFields(after));
        return mutationResponse(after, effective);
    }

    private static boolean sameSnapshot(Line stored, Line resolved) {
        var historical = stored.conversion();
        var current = resolved.conversion();
        return stored.baseUnitId() == resolved.baseUnitId() && stored.baseQuantity().compareTo(resolved.baseQuantity()) == 0
                && Objects.equals(historical.id(), current.id()) && Objects.equals(historical.version(), current.version())
                && historical.direction().equals(current.direction()) && historical.factor().compareTo(current.factor()) == 0;
    }

    private static String cancellationGrant(DocumentStatus status) {
        return switch (status) {
            case DRAFT -> "STOCK_TRANSFER_CREATE";
            case PENDING_APPROVAL, CONFIRMED -> "STOCK_TRANSFER_APPROVE";
            default -> throw conflict("Transfer cannot be cancelled");
        };
    }

    private record Resources(Map<Long, Product> products, Map<Long, Batch> batches, Map<Long, Long> locations) {}

    private Resources lockTerms(long actor, long source, long destination, List<LineInput> inputs) {
        locks.lockActor(actor);
        if (!inputs.isEmpty()) {
            locks.lockUnits();
        }
        var products = resourceLocks.lockProducts(inputs.stream().map(LineInput::productId).distinct().toList())
                .stream().collect(Collectors.toMap(Product::id, Function.identity()));
        var batches = resourceLocks.lockBatches(inputs.stream().map(LineInput::batchId).filter(Objects::nonNull).distinct().toList())
                .stream().collect(Collectors.toMap(Batch::id, Function.identity()));
        var warehouses = warehouses(source, destination);
        lockWarehouses(warehouses);
        var locations = resourceLocks.lockLocations(inputs.stream().flatMap(line ->
                        Stream.of(line.sourceLocationId(), line.destinationLocationId())).distinct().toList(), warehouses)
                .stream().collect(Collectors.toMap(Location::id, Location::warehouseId));
        return new Resources(products, batches, locations);
    }

    private List<Line> resolveTerms(long source, long destination, List<LineInput> inputs, Resources resources) {
        return inputs.stream().map(line -> prepareLine(line, source, destination, resources.products(),
                resources.batches(), resources.locations())).toList();
    }

    private void lockWarehouses(Set<Long> warehouses) {
        if (resourceLocks.lockWarehouses(warehouses).size() != warehouses.size()) {
            throw new AccessDeniedException("Warehouse access denied");
        }
        access.requireAll(warehouses);
    }

    private Line prepareLine(LineInput line, long source, long destination, Map<Long, Product> products,
                             Map<Long, Batch> batches, Map<Long, Long> locations) {
        if (line.sourceLocationId().equals(line.destinationLocationId())
                || !Objects.equals(locations.get(line.sourceLocationId()), source)
                || !Objects.equals(locations.get(line.destinationLocationId()), destination)) {
            throw new BusinessException("Transfer requires distinct active locations owned by the selected warehouses");
        }
        var product = products.get(line.productId());
        if (product == null || product.trackExpiry() || product.trackBatch() != (line.batchId() != null)) {
            throw new BusinessException("Transfer product or batch policy is ineligible");
        }
        if (line.batchId() != null) {
            var batch = batches.get(line.batchId());
            if (batch == null || batch.productId() != product.id() || batch.expiresOn() != null) {
                throw new BusinessException("Transfer batch is ineligible for the product");
            }
        }
        try {
            var snapshot = conversions.resolveDocumentQuantity(line.enteredUnitId(), product.baseUnitId(),
                    product.id(), line.enteredQuantity());
            if (snapshot.targetQuantity().signum() <= 0) {
                throw new BusinessException("Converted transfer quantity must be positive");
            }
            return new Line(line.id() == null ? 0 : line.id(), line.sourceLocationId(), line.destinationLocationId(),
                    product.id(), line.batchId(), line.enteredUnitId(), line.enteredQuantity(), product.baseUnitId(),
                    snapshot.targetQuantity(), new Conversion(snapshot.conversionId(), snapshot.conversionVersion(),
                            snapshot.direction().name(), snapshot.factor()));
        } catch (ResourceNotFoundException e) {
            throw new BusinessException("Transfer conversion unit or product is ineligible");
        }
    }

    private static void validateChanges(List<Line> current, List<Line> prepared, List<Long> removed) {
        var owned = current.stream().map(Line::id).collect(Collectors.toSet());
        var touched = new HashSet<Long>();
        Stream.concat(removed.stream(), prepared.stream().map(Line::id).filter(id -> id != 0)).forEach(id -> {
            if (!owned.contains(id)) {
                throw new ResourceNotFoundException("Transfer line not found");
            }
            if (!touched.add(id)) {
                throw bad("Duplicate transfer line operation");
            }
        });
        if (current.size() - removed.size() + prepared.stream().filter(line -> line.id() == 0).count() > 200) {
            throw bad("A transfer draft can contain at most 200 lines");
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
        throw new ResourceNotFoundException("Transfer not found");
    }

    private Detail detail(Document document) {
        return new Detail(document, store.lines(document.id()));
    }

    private static Object mutationResponse(Detail detail, AuthorizationGrants effective) {
        var document = detail.document();
        return effective.permissions().contains("STOCK_TRANSFER_READ")
                ? detail : new Summary(document.id(), document.status(), document.version());
    }

    private static Map<String, ?> auditFields(Detail detail) {
        var document = detail.document();
        var fields = new LinkedHashMap<String, Object>(Map.of("sourceWarehouseId", document.sourceWarehouseId(), "destinationWarehouseId",
                document.destinationWarehouseId(), "status", document.status().name(), "version", document.version(),
                "lines", detail.lines()));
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

    private static void requireCatalogGrants(AuthorizationGrants effective, List<LineInput> inputs) {
        if (!inputs.isEmpty() && !effective.permissions().containsAll(List.of("UNIT_READ", "PRODUCT_READ"))) {
            throw new AccessDeniedException("Catalog resolution permission denied");
        }
    }

    private static Set<Long> warehouses(long source, long destination) {
        return new TreeSet<>(List.of(source, destination));
    }

    private static List<LineInput> changes(List<LineInput> lines) {
        return lines == null ? List.of() : lines;
    }

    private static void requireDraft(Document document, long version) {
        requireState(document, DocumentStatus.DRAFT, version);
    }

    private static void requireState(Document document, DocumentStatus status, long version) {
        if (document.status() != status || document.version() != version || version == Long.MAX_VALUE) {
            throw conflict("Transfer state or version conflicts");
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
