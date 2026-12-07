package com.nguyentandung.stockflow.wms.receiving.application;

import static com.nguyentandung.stockflow.wms.receiving.application.GoodsReceiptModels.*;
import static com.nguyentandung.stockflow.wms.shared.persistence.DocumentStatus.*;

import com.nguyentandung.stockflow.wms.auth.application.AuthorizationGrants;
import com.nguyentandung.stockflow.wms.auth.application.PermissionResolver;
import com.nguyentandung.stockflow.wms.auth.application.WarehouseAccessService;
import com.nguyentandung.stockflow.wms.catalog.application.QuantityConversionService;
import com.nguyentandung.stockflow.wms.inventory.application.StockPostingService;
import com.nguyentandung.stockflow.wms.inventory.infrastructure.StockPostingRepository;
import com.nguyentandung.stockflow.wms.purchasing.application.PurchaseOrderModels;
import com.nguyentandung.stockflow.wms.purchasing.domain.AcquisitionCost;
import com.nguyentandung.stockflow.wms.purchasing.infrastructure.PurchaseOrderDraftStore;
import com.nguyentandung.stockflow.wms.receiving.infrastructure.GoodsReceiptStore;
import com.nguyentandung.stockflow.wms.receiving.infrastructure.ReceiptPostingStore;
import com.nguyentandung.stockflow.wms.shared.exception.BusinessException;
import com.nguyentandung.stockflow.wms.shared.exception.ResourceNotFoundException;
import com.nguyentandung.stockflow.wms.shared.persistence.DocumentStatus;
import com.nguyentandung.stockflow.wms.system.application.SecurityAudit;
import java.math.BigDecimal;
import java.security.MessageDigest;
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
public class GoodsReceiptService {
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final int MAX_LINES = 200;
    private final GoodsReceiptStore receipts;
    private final PurchaseOrderDraftStore orders;
    private final WarehouseAccessService access;
    private final PermissionResolver permissions;
    private final QuantityConversionService conversions;
    private final SecurityAudit audit;
    private final ReceiptPostingStore posting;
    private final ReceiptPostingFingerprint fingerprint;
    private final StockPostingRepository inventoryLocks;
    private final StockPostingService inventory;
    private final String currency;

    GoodsReceiptService(GoodsReceiptStore receipts, PurchaseOrderDraftStore orders, WarehouseAccessService access,
                        PermissionResolver permissions,
                        QuantityConversionService conversions, SecurityAudit audit, ReceiptPostingStore posting,
                        ReceiptPostingFingerprint fingerprint, StockPostingRepository inventoryLocks,
                        StockPostingService inventory,
                        @Value("${stockflow.inventory.currency:VND}") String currency) {
        this.receipts = receipts;
        this.orders = orders;
        this.access = access;
        this.permissions = permissions;
        this.conversions = conversions;
        this.audit = audit;
        this.posting = posting;
        this.fingerprint = fingerprint;
        this.inventoryLocks = inventoryLocks;
        this.inventory = inventory;
        this.currency = currency;
    }

    @PreAuthorize("hasAuthority('GOODS_RECEIPT_READ')")
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Page list(Filter filter) {
        String sort = sort(filter.sort());
        if (filter.createdFrom() != null && filter.createdBefore() != null
                && !filter.createdFrom().isBefore(filter.createdBefore())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid creation range");
        }
        var scope = access.currentScope().warehouseIds();
        if (filter.warehouseId() != null && !scope.contains(filter.warehouseId())) {
            throw new AccessDeniedException("Warehouse access denied");
        }
        return scope.isEmpty() ? new Page(List.of(), filter.page(), filter.size(), 0)
                : receipts.page(scope, filter, sort, financial());
    }

    @PreAuthorize("hasAuthority('GOODS_RECEIPT_READ')")
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Detail get(long id) {
        return detail(id, financial());
    }

    @PreAuthorize("hasAuthority('GOODS_RECEIPT_CREATE')")
    @Transactional
    public Detail create(Create request) {
        long actor = actor();
        var order = order(request.purchaseOrderId(), false);
        requireConfirmed(order);
        var source = sourceLines(order.id());
        var planned = plan(List.of(), request.lines(), null, source);
        var resources = lockOperational(actor, order, planned);
        order = lockOrder(order, true);
        var prepared = prepare(planned, resources, false, false);
        checkOutstanding(order.id(), source, prepared);

        int year = Instant.now().atZone(BUSINESS_ZONE).getYear();
        Optional<Long> inserted;
        do {
            String code = String.format(Locale.ROOT, "PN-%04d-%06d", year, receipts.nextNumber(year));
            inserted = receipts.insert(code, order.id(), order.warehouseId(), order.supplierId(), order.currency(),
                    request.receivedAt(), request.note(), actor);
        } while (inserted.isEmpty());
        long id = inserted.orElseThrow();
        var created = header(id, false, false);
        prepared.forEach(line -> receipts.saveLine(created, line));
        record(actor, "GOODS_RECEIPT_CREATED", id, Map.of(), auditFields(created, receipts.lines(id, false)));
        return detail(id, financial());
    }

    @PreAuthorize("hasAuthority('GOODS_RECEIPT_UPDATE')")
    @Transactional
    public Detail edit(long id, Edit request) {
        long actor = actor();
        var candidate = header(id, false, true);
        long version = request.version().longValueExact();
        requireState(candidate, DRAFT, version);
        var order = order(candidate.purchaseOrderId(), false);
        requireSource(candidate, order);
        requireConfirmed(order);
        var source = sourceLines(order.id());
        var original = receipts.lines(id, true);
        var planned = plan(original, request.lines(), request.removeLineIds(), source);
        var resources = lockOperational(actor, order, planned);
        lockOrder(order, true);
        var locked = lockReceipt(candidate, DRAFT, version, original);
        var prepared = prepare(planned, resources, false, false);
        checkOutstanding(order.id(), source, prepared);

        var receivedAt = patch(request.receivedAt(), request.clearReceivedAt(), locked.receivedAt());
        var note = patch(request.note(), request.clearNote(), locked.note());
        receipts.edit(id, receivedAt, note, actor);
        receipts.deleteLines(id, values(request.removeLineIds()));
        var replaced = new HashSet<>(values(request.lines()).stream().map(LineInput::id).toList());
        prepared.stream().filter(line -> line.id() == 0 || replaced.contains(line.id()))
                .forEach(line -> receipts.saveLine(locked, line));
        record(actor, "GOODS_RECEIPT_UPDATED", id, auditFields(locked, original),
                auditFields(header(id, false, false), receipts.lines(id, false)));
        return detail(id, financial());
    }

    @PreAuthorize("hasAuthority('GOODS_RECEIPT_UPDATE')")
    @Transactional
    public Detail submit(long id, Submit request) {
        return advance(id, request.version().longValueExact(), DRAFT, PENDING_APPROVAL,
                values(request.reviewedPackagingLineIds()));
    }

    @PreAuthorize("hasAuthority('GOODS_RECEIPT_APPROVE')")
    @Transactional
    public Detail approve(long id, PurchaseOrderModels.Transition request) {
        return advance(id, request.version().longValueExact(), PENDING_APPROVAL, CONFIRMED, List.of());
    }

    @PreAuthorize("hasAnyAuthority('GOODS_RECEIPT_UPDATE','GOODS_RECEIPT_APPROVE')")
    @Transactional
    public Detail cancel(long id, PurchaseOrderModels.Cancel request) {
        long actor = actor();
        var candidate = header(id, false, true);
        var order = order(candidate.purchaseOrderId(), false);
        requireSource(candidate, order);
        orders.lockActor(actor);
        lockWarehouse(candidate.warehouseId());
        lockOrder(order, false);
        var locked = header(id, true, true);
        if (locked.version() != request.version().longValueExact() || locked.status() == CANCELLED
                || locked.status() == COMPLETED || receipts.hasMovement(id)) {
            throw conflict("Receipt cannot be cancelled at the expected version");
        }
        String permission = locked.status() == DRAFT ? "GOODS_RECEIPT_UPDATE" : "GOODS_RECEIPT_APPROVE";
        if (!has(permission)) {
            throw new AccessDeniedException("Receipt cancellation permission denied");
        }
        receipts.transition(id, CANCELLED, actor);
        record(actor, "GOODS_RECEIPT_CANCELLED", id, state(locked),
                Map.of("status", CANCELLED.name(), "version", locked.version() + 1,
                        "warehouseId", locked.warehouseId(), "reason", request.reason().strip()));
        return detail(id, financial());
    }

    @PreAuthorize("hasAuthority('GOODS_RECEIPT_READ') and hasAuthority('GOODS_RECEIPT_COMPLETE')")
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ReceiptPostingModels.Result post(long id, ReceiptPostingModels.Request request) {
        long actor = actor();
        var candidate = header(id, false, true);
        var sourceOrder = order(candidate.purchaseOrderId(), false);
        requireSource(candidate, sourceOrder);
        if (posting.operation(id).isPresent()) {
            orders.lockActor(actor);
            lockPostingWarehouse(candidate.warehouseId());
            var lockedOrder = lockOrder(sourceOrder, false);
            var locked = postingHeader(id, lockedOrder);
            var operation = posting.operation(id).orElseThrow(() -> conflict("Posting evidence requires reconciliation"));
            return replay(locked, request, operation);
        }

        var original = receipts.lines(id, true);
        var products = original.stream().map(Line::productId).collect(Collectors.toCollection(TreeSet::new));
        orders.lockActorAndUnits(actor);
        posting.lockCatalog(products, sourceOrder.supplierId(),
                original.stream().map(Line::batchId).filter(Objects::nonNull).distinct().toList());
        lockPostingWarehouse(candidate.warehouseId());
        posting.lockLocations(original.stream().map(Line::locationId).distinct().toList());
        boolean missingPool = false;
        for (long product : products) {
            missingPool |= inventoryLocks.pool(candidate.warehouseId(), product).isEmpty();
        }
        var lockedOrder = lockOrder(sourceOrder, false);
        posting.lockOrderLines(lockedOrder.id());
        var locked = postingHeader(id, lockedOrder);
        posting.lockReceiptLines(id);
        authorizePosting(locked.warehouseId(), "GOODS_RECEIPT_READ", "GOODS_RECEIPT_COMPLETE");
        var existing = posting.operation(id);
        if (existing.isPresent()) {
            return replay(locked, request, existing.get());
        }
        requireState(locked, CONFIRMED, request.version());
        if (posting.operationUsed(request.operationId())) {
            throw conflict("Posting operation conflicts with a successful operation");
        }
        if (receipts.hasMovement(id) || !original.equals(receipts.lines(id, true))) {
            throw conflict("Receipt changed during posting admission or has unresolved posting evidence");
        }
        requireConfirmed(lockedOrder);
        if (original.isEmpty() || request.version() == Long.MAX_VALUE) {
            throw conflict("Receipt cannot be posted at the requested version");
        }
        authorizeFirstPosting(locked.warehouseId());
        if (!currency.equals(locked.currency()) || !orders.pinnedCurrency().orElse(currency).equals(locked.currency())) {
            throw conflict("Inventory currency requires reconciliation");
        }
        var source = sourceLines(lockedOrder.id());
        var planned = plan(original, null, null, source);
        // The identity locks are already held. Reuse the preparation eligibility checks under them.
        var checked = prepare(planned, lockOperational(actor, lockedOrder, planned), true, true);
        var fulfillment = postingFulfillment(lockedOrder, source, checked);
        int format = ReceiptPostingFingerprint.VERSION;
        byte[] requestDigest = fingerprint.request(format, id, request.version(), request.operationId());
        byte[] contextDigest = fingerprint.context(locked, checked, source);

        if (missingPool && !currency.equals(inventoryLocks.pinCurrency(currency))) {
            throw conflict("Inventory currency requires reconciliation");
        }
        checked.stream().map(line -> new BalanceCoordinate(line.locationId(), line.productId(), line.batchId()))
                .distinct().sorted(Comparator.comparingLong(BalanceCoordinate::location)
                        .thenComparingLong(BalanceCoordinate::product)
                        .thenComparing(BalanceCoordinate::batch, Comparator.nullsFirst(Comparator.naturalOrder())))
                .forEach(key -> inventoryLocks.balance(locked.warehouseId(), key.location(), key.product(), key.batch()));
        authorizeFirstPosting(locked.warehouseId());
        var movements = checked.stream().sorted(Comparator.comparingLong(Line::id)).map(line -> {
            var snapshot = line.conversion();
            var result = inventory.receive(new StockPostingService.Command(locked.warehouseId(), id, line.id(),
                    snapshot.enteredUnitId(), snapshot.enteredQuantity()));
            return new ReceiptPostingModels.MovementRef(line.id(), result.movementId());
        }).toList();
        var saved = new ReceiptPostingModels.Original(movements, fulfillment);
        receipts.transition(id, COMPLETED, actor);
        if (fulfillment.status() == COMPLETED) {
            orders.transition(lockedOrder.id(), COMPLETED, actor);
            audit.recordAdministration(actor, "PURCHASE_ORDER_COMPLETED", "PURCHASE_ORDER",
                    Long.toString(lockedOrder.id()), Map.of("status", CONFIRMED.name()), Map.of(
                            "status", COMPLETED.name(), "version", fulfillment.version(), "receiptId", id,
                            "warehouseId", locked.warehouseId(), "operationId", request.operationId().toString()));
        }
        var timestamp = posting.append(id, request, format, requestDigest, contextDigest, saved)
                .orElseThrow(() -> conflict("Posting operation conflicts with a successful operation"));
        record(actor, "GOODS_RECEIPT_POSTED", id, state(locked), Map.of(
                "status", COMPLETED.name(), "version", request.version() + 1, "warehouseId", locked.warehouseId(),
                "purchaseOrderId", lockedOrder.id(), "operationId", request.operationId().toString(),
                "fulfillment", fulfillment.classification(), "movements", movements));
        authorizeFirstPosting(locked.warehouseId());
        return postingResult(locked, request.operationId(), request.version() + 1, timestamp, saved);
    }

    private record BalanceCoordinate(long location, long product, Long batch) {}

    private void lockPostingWarehouse(long warehouse) {
        if (!orders.lockWarehouse(warehouse)) {
            throw new AccessDeniedException("Warehouse access denied");
        }
        access.requireAccess(warehouse);
    }

    private Header postingHeader(long id, PurchaseOrderModels.Header order) {
        var locked = header(id, true, true);
        requireSource(locked, order);
        authorizePosting(order.warehouseId(), "GOODS_RECEIPT_READ", "GOODS_RECEIPT_COMPLETE");
        return locked;
    }

    private ReceiptPostingModels.Result replay(Header receipt, ReceiptPostingModels.Request request,
                                                 ReceiptPostingStore.Operation operation) {
        if (operation.canonicalVersion() != ReceiptPostingFingerprint.VERSION
                || !operation.uuid().equals(request.operationId()) || operation.admittedVersion() != request.version()
                || !MessageDigest.isEqual(operation.requestDigest(), fingerprint.request(operation.canonicalVersion(),
                        receipt.id(), request.version(), request.operationId()))) {
            throw conflict("Posting operation conflicts with a successful operation");
        }
        if (receipt.status() != COMPLETED || !MessageDigest.isEqual(operation.contextDigest(),
                fingerprint.context(receipt, receipts.lines(receipt.id(), true), sourceLines(receipt.purchaseOrderId())))) {
            throw conflict("Posting evidence requires reconciliation");
        }
        return postingResult(receipt, operation.uuid(), operation.postedVersion(), operation.postedAt(), operation.original());
    }

    private ReceiptPostingModels.Result postingResult(Header receipt, UUID uuid, long version, Instant time,
                                                       ReceiptPostingModels.Original original) {
        var effective = authorizePosting(receipt.warehouseId(), "GOODS_RECEIPT_READ", "GOODS_RECEIPT_COMPLETE");
        boolean financial = effective.permissions().contains("PURCHASE_COST_READ");
        var lines = posting.verifiedLines(receipt.id(), financial);
        var movementRefs = lines.stream().map(line -> new ReceiptPostingModels.MovementRef(
                line.receiptLineId(), line.movementId())).toList();
        if (receipts.lines(receipt.id(), false).size() != lines.size() || !movementRefs.equals(original.movements())) {
            throw conflict("Posting evidence requires reconciliation");
        }
        return new ReceiptPostingModels.Result(receipt.id(), receipt.purchaseOrderId(), COMPLETED, version,
                uuid, time, lines, effective.permissions().contains("PURCHASE_ORDER_READ") ? original.fulfillment() : null,
                financial ? receipt.currency() : null);
    }

    private void authorizeFirstPosting(long warehouse) {
        authorizePosting(warehouse, "GOODS_RECEIPT_READ", "GOODS_RECEIPT_COMPLETE", "UNIT_READ", "PRODUCT_READ");
    }

    private AuthorizationGrants authorizePosting(long warehouse, String... grants) {
        var session = WarehouseAccessService.currentPrincipal();
        return permissions.resolveSession(session)
                .filter(effective -> access.hasWarehouseGrants(session.userId(), effective, warehouse, grants))
                .orElseThrow(() -> new AccessDeniedException("Receipt posting permission or warehouse access denied"));
    }

    private ReceiptPostingModels.Fulfillment postingFulfillment(PurchaseOrderModels.Header order,
            Map<Long, PurchaseOrderModels.Line> source, List<Line> postingLines) {
        var received = outstandingTotals(order.id(), source, postingLines, true);
        var lines = source.values().stream().sorted(Comparator.comparingLong(PurchaseOrderModels.Line::id))
                .map(line -> {
                    var quantity = received.getOrDefault(line.id(), BigDecimal.ZERO.setScale(6));
                    return new ReceiptPostingModels.Quantity(line.id(), line.baseQuantity(), quantity,
                            line.baseQuantity().subtract(quantity));
                }).toList();
        boolean full = lines.stream().allMatch(line -> line.outstandingBaseQuantity().signum() == 0);
        return new ReceiptPostingModels.Fulfillment(full ? COMPLETED : CONFIRMED,
                full ? Math.addExact(order.version(), 1) : order.version(), full ? "FULL" : "PARTIAL", lines);
    }

    private Detail advance(long id, long version, DocumentStatus from, DocumentStatus to, List<Long> reviewed) {
        long actor = actor();
        var candidate = header(id, false, true);
        requireState(candidate, from, version);
        var order = order(candidate.purchaseOrderId(), false);
        requireSource(candidate, order);
        requireConfirmed(order);
        var source = sourceLines(order.id());
        var original = receipts.lines(id, true);
        var planned = plan(original, null, null, source);
        var resources = lockOperational(actor, order, planned);
        lockOrder(order, true);
        var locked = lockReceipt(candidate, from, version, original);
        if (original.isEmpty()) {
            throw invalid("Receipt requires at least one line");
        }
        var checked = prepare(planned, resources, true, from == DRAFT);
        checkOutstanding(order.id(), source, checked);
        if (from == DRAFT) {
            var required = reviews(checked, source).stream().map(PackagingReview::receiptLineId).collect(Collectors.toSet());
            if (new HashSet<>(reviewed).size() != reviewed.size() || !required.equals(new HashSet<>(reviewed))) {
                throw conflict("Review the changed packaging lines for this receipt version before submitting");
            }
        }
        receipts.transition(id, to, actor);
        var after = new HashMap<String, Object>(Map.of("status", to.name(), "version", version + 1,
                "warehouseId", locked.warehouseId()));
        if (from == DRAFT) {
            after.put("reviewedPackagingLineIds", reviewed);
        }
        record(actor, from == DRAFT ? "GOODS_RECEIPT_SUBMITTED" : "GOODS_RECEIPT_APPROVED", id, state(locked), after);
        return detail(id, financial());
    }

    private record Planned(Line existing, LineInput change, PurchaseOrderModels.Line source) {
        long location() { return change == null ? existing.locationId() : change.locationId(); }
        Long batch() { return change == null ? existing.batchId() : change.batchId(); }
    }

    private List<Planned> plan(List<Line> original, List<LineInput> changes, List<Long> removals,
                               Map<Long, PurchaseOrderModels.Line> source) {
        var remaining = new LinkedHashMap<Long, Line>();
        original.forEach(line -> remaining.put(line.id(), line));
        for (long id : values(removals)) {
            if (remaining.remove(id) == null) {
                throw missingLine();
            }
        }
        var result = new ArrayList<Planned>();
        for (var change : values(changes)) {
            Line existing = change.id() == null ? null : remaining.remove(change.id());
            if (change.id() != null && (existing == null || existing.purchaseOrderLineId() != change.purchaseOrderLineId())) {
                throw missingLine();
            }
            result.add(new Planned(existing, change, sourceLine(source, change.purchaseOrderLineId())));
        }
        remaining.values().forEach(line -> result.add(new Planned(line, null, sourceLine(source, line.purchaseOrderLineId()))));
        if (result.size() > MAX_LINES) {
            throw invalid("Too many receipt lines");
        }
        return result;
    }

    private record Resources(Map<Long, GoodsReceiptStore.Product> products, Map<Long, GoodsReceiptStore.Batch> batches) {}

    private Resources lockOperational(long actor, PurchaseOrderModels.Header order, List<Planned> lines) {
        orders.lockActorAndUnits(actor);
        Map<Long, GoodsReceiptStore.Product> products = new HashMap<>();
        lines.stream().map(line -> line.source().productId()).distinct().sorted().forEach(id ->
                products.put(id, receipts.lockProduct(id).orElseThrow(() -> invalid("Receipt product must be active"))));
        if (!orders.lockSupplier(order.supplierId())) {
            throw invalid("Receipt supplier must be active");
        }
        Map<Long, GoodsReceiptStore.Batch> batches = new HashMap<>();
        lines.stream().map(Planned::batch).filter(Objects::nonNull).distinct().sorted().forEach(id ->
                batches.put(id, receipts.lockBatch(id)
                        .orElseThrow(() -> invalid("Batch does not match receipt product tracking or ownership"))));
        lockWarehouse(order.warehouseId());
        lines.stream().map(Planned::location).distinct().sorted().forEach(id -> {
            if (!receipts.lockLocation(order.warehouseId(), id)) {
                throw invalid("Location must be active and belong to the receipt warehouse");
            }
        });
        return new Resources(products, batches);
    }

    private List<Line> prepare(List<Planned> planned, Resources resources, boolean lifecycle, boolean submitting) {
        return planned.stream().map(line -> prepareLine(line, resources, lifecycle, submitting)).toList();
    }

    private Line prepareLine(Planned line, Resources resources, boolean lifecycle, boolean submitting) {
        long productId = line.source().productId();
        var product = resources.products().get(productId);
        Long batchId = line.batch();
        var batch = batchId == null ? null : resources.batches().get(batchId);
        if (product.trackBatch() != (batch != null) || (batch != null && batch.product() != productId)) {
            throw invalid("Batch does not match receipt product tracking or ownership");
        }
        boolean expiry = batch != null && batch.dated();
        if (lifecycle && expiry) {
            throw invalid("Receipt batch is blocked by the pending operational expiry policy");
        }
        if (product.baseUnit() != line.source().baseUnitId()) {
            throw conflict("Source base unit requires reconciliation");
        }
        var old = line.existing();
        var change = line.change();
        var cost = AcquisitionCost.perBaseUnit(line.source().unitPrice(), line.source().conversionFactor(),
                line.source().conversionDirection());
        if (change != null) {
            return new Line(old == null ? 0 : old.id(), line.source().id(), productId, line.location(), batchId,
                    snapshot(productId, product.baseUnit(), change.enteredUnitId(), change.enteredQuantity()), cost, expiry);
        }
        var frozen = old.conversion();
        if (product.baseUnit() != frozen.baseUnitId() || old.baseUnitCost().compareTo(cost) != 0) {
            throw conflict("Receipt snapshot or acquisition basis requires review");
        }
        if (submitting && !sameSnapshot(frozen, snapshot(productId, product.baseUnit(),
                frozen.enteredUnitId(), frozen.enteredQuantity()))) {
            throw conflict("Receipt conversion changed and requires explicit draft review");
        }
        if (!submitting && (!orders.activeUnit(frozen.enteredUnitId())
                || !orders.activeUnit(frozen.baseUnitId())
                || (frozen.conversionId() != null && !orders.activeConversion(frozen.conversionId())))) {
            throw invalid("Frozen receipt units or conversion are no longer eligible");
        }
        return old;
    }

    private Snapshot snapshot(long product, long base, long entered, BigDecimal quantity) {
        var resolved = conversions.convert(entered, base, product, quantity);
        return new Snapshot(entered, base, quantity, resolved.targetQuantity(), resolved.conversionId(),
                resolved.conversionVersion(), resolved.factor(), resolved.direction().name());
    }

    private static boolean sameSnapshot(Snapshot old, Snapshot current) {
        return old.enteredUnitId() == current.enteredUnitId() && old.baseUnitId() == current.baseUnitId()
                && old.enteredQuantity().compareTo(current.enteredQuantity()) == 0
                && old.baseQuantity().compareTo(current.baseQuantity()) == 0
                && Objects.equals(old.conversionId(), current.conversionId())
                && Objects.equals(old.conversionVersion(), current.conversionVersion())
                && old.factor().compareTo(current.factor()) == 0 && old.direction().equals(current.direction());
    }

    private static List<PackagingReview> reviews(List<Line> lines, Map<Long, PurchaseOrderModels.Line> source) {
        return lines.stream().filter(line -> {
            var order = sourceLine(source, line.purchaseOrderLineId());
            var snapshot = line.conversion();
            if (order.orderUnitId() != snapshot.enteredUnitId()) {
                return true;
            }
            boolean reciprocalOrder = "RECIPROCAL".equals(order.conversionDirection());
            boolean reciprocalReceipt = "RECIPROCAL".equals(snapshot.direction());
            return reciprocalOrder == reciprocalReceipt
                    ? order.conversionFactor().compareTo(snapshot.factor()) != 0
                    : order.conversionFactor().multiply(snapshot.factor()).compareTo(BigDecimal.ONE) != 0;
        }).map(line -> {
            var order = sourceLine(source, line.purchaseOrderLineId());
            return new PackagingReview(line.id(), order.orderUnitId(), order.conversionFactor(), order.conversionDirection());
        }).toList();
    }

    private void checkOutstanding(long order, Map<Long, PurchaseOrderModels.Line> source, List<Line> lines) {
        outstandingTotals(order, source, lines, false);
    }

    private Map<Long, BigDecimal> outstandingTotals(long order, Map<Long, PurchaseOrderModels.Line> source,
                                                     List<Line> lines, boolean requireOperation) {
        Map<Long, BigDecimal> total = new HashMap<>();
        for (var posted : receipts.posted(order, requireOperation)) {
            if (!posted.verified() || !source.containsKey(posted.source())) {
                throw conflict("Existing receipt history requires reconciliation");
            }
            total.merge(posted.source(), posted.quantity(), BigDecimal::add);
        }
        for (var line : lines) {
            total.merge(line.purchaseOrderLineId(), line.conversion().baseQuantity(), BigDecimal::add);
        }
        total.forEach((id, quantity) -> {
            if (quantity.compareTo(sourceLine(source, id).baseQuantity()) > 0) {
                throw conflict("Receipt quantity exceeds outstanding purchase order quantity");
            }
        });
        return total;
    }

    private Header lockReceipt(Header candidate, DocumentStatus status, long version, List<Line> original) {
        var locked = header(candidate.id(), true, true);
        requireState(locked, status, version);
        if (locked.purchaseOrderId() != candidate.purchaseOrderId() || !original.equals(receipts.lines(locked.id(), true))
                || receipts.hasMovement(locked.id())) {
            throw conflict("Receipt changed during lifecycle admission or has posting evidence");
        }
        return locked;
    }

    private PurchaseOrderModels.Header lockOrder(PurchaseOrderModels.Header candidate, boolean operational) {
        var locked = order(candidate.id(), true);
        if (locked.warehouseId() != candidate.warehouseId() || locked.supplierId() != candidate.supplierId()
                || !locked.currency().equals(candidate.currency())) {
            throw conflict("Source order changed during receipt admission");
        }
        if (operational) {
            requireConfirmed(locked);
            if (!currency.equals(locked.currency()) || !orders.pinnedCurrency().orElse(currency).equals(locked.currency())) {
                throw conflict("Inventory currency requires reconciliation");
            }
        }
        return locked;
    }

    private void lockWarehouse(long warehouse) {
        if (!orders.lockWarehouse(warehouse)) {
            throw invalid("Receipt warehouse must be active");
        }
        access.requireAccess(warehouse);
    }

    private static void requireConfirmed(PurchaseOrderModels.Header order) {
        if (order.status() != CONFIRMED) {
            throw conflict("Receipt requires a confirmed purchase order");
        }
    }

    private static void requireSource(Header receipt, PurchaseOrderModels.Header order) {
        if (receipt.warehouseId() != order.warehouseId() || receipt.supplierId() != order.supplierId()
                || !receipt.currency().equals(order.currency())) {
            throw conflict("Receipt source requires reconciliation");
        }
    }

    private PurchaseOrderModels.Header order(long id, boolean lock) {
        var scope = access.currentScope().warehouseIds();
        if (!scope.isEmpty()) {
            var result = orders.header(id, scope, lock, true);
            if (result.isPresent()) {
                return result.get();
            }
        }
        throw new ResourceNotFoundException("Purchase order not found");
    }

    private Header header(long id, boolean lock, boolean financial) {
        var scope = access.currentScope().warehouseIds();
        if (!scope.isEmpty()) {
            var result = receipts.header(id, scope, lock, financial);
            if (result.isPresent()) {
                return result.get();
            }
        }
        throw new ResourceNotFoundException("Goods receipt not found");
    }

    private Detail detail(long id, boolean financial) {
        var header = header(id, false, financial);
        var lines = receipts.lines(id, financial);
        return new Detail(header, lines, reviews(lines, sourceLines(header.purchaseOrderId())));
    }

    private Map<Long, PurchaseOrderModels.Line> sourceLines(long id) {
        return orders.lines(id, true).stream().collect(Collectors.toMap(PurchaseOrderModels.Line::id, Function.identity()));
    }

    private static PurchaseOrderModels.Line sourceLine(Map<Long, PurchaseOrderModels.Line> source, long id) {
        var line = source.get(id);
        if (line == null) {
            throw missingLine();
        }
        return line;
    }

    private static void requireState(Header receipt, DocumentStatus status, long version) {
        if (receipt.status() != status || receipt.version() != version) {
            throw conflict("Receipt is not in the required state at the expected version");
        }
    }

    private void record(long actor, String event, long id, Map<String, ?> before, Map<String, ?> after) {
        audit.recordAdministration(actor, event, "GOODS_RECEIPT", Long.toString(id), before, after);
    }

    private static Map<String, Object> state(Header header) {
        return Map.of("status", header.status().name(), "version", header.version(), "warehouseId", header.warehouseId());
    }

    private static Map<String, Object> auditFields(Header header, List<Line> lines) {
        return Map.of("status", header.status().name(), "version", header.version(), "warehouseId", header.warehouseId(),
                "purchaseOrderId", header.purchaseOrderId(), "lines", lines.stream().map(line ->
                        Map.of("id", line.id(), "purchaseOrderLineId", line.purchaseOrderLineId(),
                                "quantity", line.conversion().baseQuantity())).toList());
    }

    private static String sort(String sort) {
        return switch (sort) {
            case "createdAt,asc" -> "r.created_at ASC";
            case "createdAt,desc" -> "r.created_at DESC";
            case "code,asc" -> "r.code ASC";
            case "code,desc" -> "r.code DESC";
            case "status,asc" -> "r.status ASC";
            case "status,desc" -> "r.status DESC";
            default -> throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported receipt sort");
        };
    }

    private static <T> List<T> values(List<T> values) { return values == null ? List.of() : values; }

    private static <T> T patch(T value, Boolean clear, T old) {
        if (Boolean.TRUE.equals(clear)) {
            if (value != null) {
                throw invalid("Cannot set and clear the same field");
            }
            return null;
        }
        return value == null ? old : value;
    }

    private static long actor() { return WarehouseAccessService.currentPrincipal().userId(); }

    private static boolean financial() { return has("GOODS_RECEIPT_READ") && has("PURCHASE_COST_READ"); }

    private static boolean has(String permission) {
        return SecurityContextHolder.getContext().getAuthentication().getAuthorities().stream()
                .anyMatch(grant -> permission.equals(grant.getAuthority()));
    }

    private static ResourceNotFoundException missingLine() {
        return new ResourceNotFoundException("Receipt or source line not found");
    }

    private static BusinessException invalid(String message) { return new BusinessException(message); }

    private static ResponseStatusException conflict(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT, message);
    }
}
