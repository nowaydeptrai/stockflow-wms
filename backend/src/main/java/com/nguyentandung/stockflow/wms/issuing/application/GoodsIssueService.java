package com.nguyentandung.stockflow.wms.issuing.application;

import static com.nguyentandung.stockflow.wms.issuing.application.GoodsIssueModels.*;
import static com.nguyentandung.stockflow.wms.shared.persistence.DocumentStatus.*;

import com.nguyentandung.stockflow.wms.auth.application.PermissionResolver;
import com.nguyentandung.stockflow.wms.auth.application.SessionPrincipal;
import com.nguyentandung.stockflow.wms.auth.application.WarehouseAccessService;
import com.nguyentandung.stockflow.wms.catalog.application.QuantityConversionService;
import com.nguyentandung.stockflow.wms.inventory.application.ReservationService;
import com.nguyentandung.stockflow.wms.inventory.application.StockPostingService;
import com.nguyentandung.stockflow.wms.inventory.infrastructure.StockPostingRepository;
import com.nguyentandung.stockflow.wms.issuing.infrastructure.GoodsIssuePostingStore;
import java.math.BigDecimal;
import com.nguyentandung.stockflow.wms.issuing.infrastructure.GoodsIssueStore;
import com.nguyentandung.stockflow.wms.sales.application.SalesOrderModels;
import com.nguyentandung.stockflow.wms.sales.infrastructure.SalesAllocationStore;
import com.nguyentandung.stockflow.wms.sales.infrastructure.SalesAllocationStore.Allocation;
import com.nguyentandung.stockflow.wms.sales.infrastructure.SalesOrderDraftStore;
import com.nguyentandung.stockflow.wms.shared.exception.BusinessException;
import com.nguyentandung.stockflow.wms.shared.persistence.DocumentStatus;
import com.nguyentandung.stockflow.wms.system.application.SecurityAudit;
import java.time.Instant;
import java.time.ZoneId;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional(isolation = Isolation.READ_COMMITTED)
public class GoodsIssueService {
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

    private final GoodsIssueStore issues;
    private final SalesOrderDraftStore orders;
    private final SalesAllocationStore allocations;
    private final WarehouseAccessService access;
    private final PermissionResolver permissions;
    private final GoodsIssueCredential credentials;
    private final StockPostingRepository stockLocks;
    private final QuantityConversionService conversions;
    private final SecurityAudit audit;
    private final StockPostingService inventory;
    private final GoodsIssuePostingStore posting;
    private static final String[] POST_GRANTS = {"GOODS_ISSUE_COMPLETE", "SALES_ORDER_READ", "INVENTORY_RESERVE"};

    GoodsIssueService(GoodsIssueStore issues, SalesOrderDraftStore orders, SalesAllocationStore allocations,
                      WarehouseAccessService access, PermissionResolver permissions, GoodsIssueCredential credentials,
                      StockPostingRepository stockLocks, QuantityConversionService conversions, SecurityAudit audit,
                      StockPostingService inventory, GoodsIssuePostingStore posting) {
        this.issues = issues;
        this.orders = orders;
        this.allocations = allocations;
        this.access = access;
        this.permissions = permissions;
        this.credentials = credentials;
        this.stockLocks = stockLocks;
        this.conversions = conversions;
        this.audit = audit;
        this.inventory = inventory;
        this.posting = posting;
    }

    @PreAuthorize("hasAuthority('GOODS_ISSUE_READ')")
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Page list(Filter filter) {
        if (!GoodsIssueStore.validSort(filter.sort()) || filter.createdFrom() != null && filter.createdBefore() != null
                && !filter.createdFrom().isBefore(filter.createdBefore())) {
            throw response(HttpStatus.BAD_REQUEST, "Invalid goods issue sort or date range");
        }
        if (filter.warehouseId() != null) {
            access.requireAccess(filter.warehouseId());
        }
        return issues.page(access.currentScope().warehouseIds(), filter);
    }

    @PreAuthorize("hasAuthority('GOODS_ISSUE_READ')")
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Detail get(long id) {
        return detail(header(id, false));
    }

    @PreAuthorize("hasAuthority('SALES_ORDER_READ') and hasAuthority('INVENTORY_RESERVE')")
    public Selection preselect(long orderId, long reservation, long recipient) {
        var actor = actor();
        var order = order(orderId, false);
        var row = allocation(order, reservation);
        var locked = lock(order, null, List.of(row), List.of(recipient), false, "SALES_ORDER_READ", "INVENTORY_RESERVE");
        validate(locked, row);
        var grants = permissions.resolveEligibleAccount(recipient).orElseThrow(GoodsIssueService::missing);
        if (!(access.hasWarehouseGrants(recipient, grants, order.warehouseId(), "GOODS_ISSUE_CREATE")
                || access.hasWarehouseGrants(recipient, grants, order.warehouseId(), "GOODS_ISSUE_UPDATE"))) {
            throw missing();
        }
        requireUnclaimed(row.id(), null);
        return credentials.issue(actor, recipient, orderId, row);
    }

    @PreAuthorize("hasAuthority('GOODS_ISSUE_CREATE')")
    public Detail create(Create request) {
        if (values(request.lines()).stream().anyMatch(line -> line.id() != null)) {
            throw response(HttpStatus.BAD_REQUEST, "New issue lines cannot include IDs");
        }
        var order = order(request.salesOrderId(), false);
        var planned = plan(order, List.of(), request.lines(), null);
        var source = lock(order, null, resources(order, planned, List.of()), issuers(planned), true, "GOODS_ISSUE_CREATE");
        var lines = prepare(source, planned);
        long actor = actor().userId();
        int year = Instant.now().atZone(BUSINESS_ZONE).getYear();
        Optional<Long> id = Optional.empty();
        for (int attempt = 0; attempt < 100 && id.isEmpty(); attempt++) {
            String code = String.format(Locale.ROOT, "GI-%04d-%06d", year, issues.nextNumber(year));
            id = issues.insert(code, order.id(), order.warehouseId(), order.customerId(), request.issuedAt(),
                    request.note(), actor);
        }
        long issueId = id.orElseThrow(() -> conflict("Goods issue numbering conflict"));
        save(source, issueId, lines, planned);
        record(issueId, "CREATED", Map.of(), Map.of("status", DRAFT.name(), "version", 0));
        return detail(header(issueId, false));
    }

    @PreAuthorize("hasAuthority('GOODS_ISSUE_UPDATE')")
    public Detail edit(long id, Edit request) {
        var candidate = header(id, false);
        expected(candidate, DRAFT, request.version().longValueExact());
        var order = order(candidate.salesOrderId(), false);
        var original = issues.lines(id, false);
        var planned = plan(order, original, request.lines(), request.removeLineIds());
        var source = lock(order, candidate, resources(order, planned, original), issuers(planned), true, "GOODS_ISSUE_UPDATE");
        var locked = stable(candidate, original);
        var lines = prepare(source, planned);
        issues.remove(id, values(request.removeLineIds()));
        save(source, id, lines, planned);
        issues.update(locked, patch(locked.issuedAt(), request.issuedAt(), request.clearIssuedAt()),
                patch(locked.note(), request.note(), request.clearNote()), DRAFT.name(), actor().userId());
        record(id, "UPDATED", state(locked), Map.of("status", DRAFT.name(), "version", locked.version() + 1));
        return detail(header(id, false));
    }

    @PreAuthorize("hasAuthority('GOODS_ISSUE_UPDATE') and hasAuthority('UNIT_READ') and hasAuthority('PRODUCT_READ')")
    public Detail submit(long id, Submit request) {
        return advance(id, request.version().longValueExact(), DRAFT, PENDING_APPROVAL,
                values(request.reviewedPackagingLineIds()), "GOODS_ISSUE_UPDATE", "UNIT_READ", "PRODUCT_READ");
    }

    @PreAuthorize("hasAuthority('GOODS_ISSUE_APPROVE')")
    public Detail approve(long id, SalesOrderModels.Transition request) {
        return advance(id, request.version().longValueExact(), PENDING_APPROVAL, CONFIRMED, List.of(), "GOODS_ISSUE_APPROVE");
    }

    @PreAuthorize("hasAnyAuthority('GOODS_ISSUE_UPDATE','GOODS_ISSUE_APPROVE')")
    public Detail cancel(long id, SalesOrderModels.Cancel request) {
        var candidate = header(id, false);
        var status = candidate.status();
        if (status != DRAFT && status != PENDING_APPROVAL && status != CONFIRMED) {
            throw conflict("Goods issue is not cancellable");
        }
        expected(candidate, status, request.version().longValueExact());
        String required = status == DRAFT ? "GOODS_ISSUE_UPDATE" : "GOODS_ISSUE_APPROVE";
        if (SecurityContextHolder.getContext().getAuthentication().getAuthorities().stream()
                .noneMatch(grant -> grant.getAuthority().equals(required))) {
            throw new AccessDeniedException("Goods issue cancellation denied");
        }
        var order = order(candidate.salesOrderId(), false);
        var original = issues.lines(id, false);
        lock(order, candidate, resources(order, List.of(), original), List.of(), false, required);
        var locked = stable(candidate, original);
        if (issues.hasPosting(id)) {
            throw conflict("Goods issue has posting evidence");
        }
        issues.update(locked, locked.issuedAt(), locked.note(), CANCELLED.name(), actor().userId());
        record(id, "CANCELLED", state(locked), Map.of("status", CANCELLED.name(), "version", locked.version() + 1,
                "reason", request.reason().strip()));
        return detail(header(id, false));
    }

    private Detail advance(long id, long version, DocumentStatus from, DocumentStatus to,
                           List<Long> reviewed, String... grants) {
        var candidate = header(id, false);
        expected(candidate, from, version);
        var order = order(candidate.salesOrderId(), false);
        var original = issues.lines(id, false);
        var planned = plan(order, original, null, null);
        var source = lock(order, candidate, resources(order, planned, original), List.of(), true, grants);
        var locked = stable(candidate, original);
        if (original.isEmpty()) {
            throw invalid("Goods issue requires at least one line");
        }
        for (var line : prepare(source, planned)) {
            var saved = line.conversion();
            if (!orders.activeUnit(saved.enteredUnitId()) || !orders.activeUnit(saved.baseUnitId())) {
                throw invalid("Goods issue units are ineligible");
            }
            if (from == DRAFT && !same(saved, submissionSnapshot(line.productId(), saved.baseUnitId(),
                    saved.enteredUnitId(), saved.enteredQuantity()))) {
                throw conflict("Review the goods issue conversion snapshot before submitting");
            }
        }
        if (from == DRAFT) {
            var required = new HashSet<>(review(original, source));
            if (new HashSet<>(reviewed).size() != reviewed.size() || !required.equals(new HashSet<>(reviewed))) {
                throw conflict("Review the goods issue packaging differences before submitting");
            }
        }
        issues.update(locked, locked.issuedAt(), locked.note(), to.name(), actor().userId());
        var after = new HashMap<String, Object>(Map.of("status", to.name(), "version", version + 1));
        if (from == DRAFT) {
            after.put("reviewedPackagingLineIds", reviewed);
        }
        record(id, from == DRAFT ? "SUBMITTED" : "APPROVED", state(locked), after);
        return detail(header(id, false));
    }

    private record Planned(Line old, Change change, Allocation allocation, GoodsIssueCredential.Proof proof) {}

    private List<Planned> plan(SalesOrderModels.Header order, List<Line> existing,
                               List<Change> changes, List<Long> removals) {
        var remaining = existing.stream().collect(Collectors.toMap(Line::id, Function.identity(), (a,b) -> a,
                LinkedHashMap::new));
        for (long id : values(removals)) {
            if (remaining.remove(id) == null) {
                throw missing();
            }
        }
        var result = new ArrayList<Planned>();
        for (var change : values(changes)) {
            var old = change.id() == null ? null : remaining.remove(change.id());
            if (change.id() != null && old == null) {
                throw missing();
            }
            var proof = change.credential() == null && old != null ? null
                    : credentials.read(change.credential(), actor().userId(), order.id(), order.warehouseId());
            var row = allocation(order, proof == null ? old.reservationId() : proof.reservation());
            if (old != null && !Objects.equals(old.salesOrderLineId(), row.salesOrderLineId())) {
                throw conflict("Goods issue source line is immutable");
            }
            result.add(new Planned(old, change, row, proof));
        }
        remaining.values().forEach(line -> result.add(new Planned(line, null, allocation(order, line.reservationId()), null)));
        if (result.size() > 200) {
            throw invalid("Too many goods issue lines");
        }
        return result;
    }

    private List<Allocation> resources(SalesOrderModels.Header order, List<Planned> plan, List<Line> original) {
        var rows = new ArrayList<>(plan.stream().map(Planned::allocation).toList());
        // Removed or replaced resources still participate in claim relinquishment.
        for (var line : original) {
            if (line.reservationId() != null && rows.stream().noneMatch(row -> row.id() == line.reservationId())) {
                rows.add(allocation(order, line.reservationId()));
            }
        }
        return rows;
    }

    private List<Long> issuers(List<Planned> plan) {
        return plan.stream().map(Planned::proof).filter(Objects::nonNull).map(p -> p.issuer().userId()).toList();
    }

    private SalesOrderModels.Header lock(SalesOrderModels.Header order, Header issue, List<Allocation> rows,
                                        List<Long> otherActors, boolean units, String... grants) {
        return lock(order, issue, rows, otherActors, units, false, grants);
    }

    private SalesOrderModels.Header lock(SalesOrderModels.Header order, Header issue, List<Allocation> rows,
                                        List<Long> otherActors, boolean units, boolean postingAdmission, String... grants) {
        var actors = new TreeSet<>(otherActors);
        actors.add(actor().userId());
        actors.forEach(orders::lockActor);
        if (units) {
            stockLocks.lockUnits();
        }
        rows.stream().map(Allocation::productId).distinct().sorted().forEach(allocations::lockProduct);
        orders.lockCustomer(order.customerId());
        rows.stream().map(Allocation::batchId).filter(Objects::nonNull).distinct().sorted().forEach(stockLocks::lockBatch);
        if (!orders.lockWarehouse(order.warehouseId())) {
            throw new AccessDeniedException("Warehouse access denied");
        }
        rows.stream().map(Allocation::locationId).distinct().sorted().forEach(allocations::lockLocation);
        if (postingAdmission) {
            rows.stream().map(Allocation::productId).distinct().sorted()
                    .forEach(product -> stockLocks.pool(order.warehouseId(), product));
        }
        var locked = order(order.id(), true);
        if (locked.warehouseId() != order.warehouseId() || locked.customerId() != order.customerId()
                || !postingAdmission && !locked.equals(order)) {
            throw conflict("Sales order changed during goods issue admission");
        }
        orders.lockOrderLines(order.id());
        if (issue != null) {
            header(issue.id(), true);
            issues.lines(issue.id(), true);
        }
        issues.lockBalances(rows.stream().map(Allocation::balanceId).distinct().toList());
        issues.lockReservations(rows.stream().map(Allocation::id).distinct().toList());
        requireSession(actor(), order.warehouseId(), grants);
        return locked;
    }

    @PreAuthorize("hasAuthority('GOODS_ISSUE_COMPLETE') and hasAuthority('SALES_ORDER_READ') and hasAuthority('INVENTORY_RESERVE')")
    public GoodsIssuePosting.Result post(long id, long version, UUID key) {
        var candidate = header(id, false);
        byte[] fingerprint = GoodsIssuePosting.fingerprint(candidate.warehouseId(), id, version);
        var existing = posting.replay(key);
        if (existing.isPresent()) {
            orders.lockActor(actor().userId());
            if (!orders.lockWarehouse(candidate.warehouseId())) {
                throw new AccessDeniedException("Warehouse access denied");
            }
            requireSession(actor(), candidate.warehouseId(), POST_GRANTS);
            return replay(existing.get(), id, fingerprint);
        }
        expected(candidate, CONFIRMED, version);
        var order = order(candidate.salesOrderId(), false);
        var original = issues.lines(id, false);
        var planned = plan(order, original, null, null);
        var source = lock(order, candidate, resources(order, planned, original), List.of(), true, true, POST_GRANTS);
        var committed = posting.replay(key);
        if (committed.isPresent()) {
            return replay(committed.get(), id, fingerprint);
        }

        var locked = stable(candidate, original);
        requireSession(actor(), source.warehouseId(), "UNIT_READ", "PRODUCT_READ");
        if (original.isEmpty() || issues.hasPosting(id) || posting.unresolvedCompletedIssue(source.id())) {
            throw conflict("Goods issue history requires reconciliation");
        }
        if (locked.issuedAt() != null && locked.issuedAt().isAfter(Instant.now())) {
            throw invalid("Goods issue timestamp must not be in the future");
        }
        var lines = prepare(source, planned);
        for (var line : lines) {
            var saved = line.conversion();
            if (!same(saved, submissionSnapshot(line.productId(), saved.baseUnitId(),
                    saved.enteredUnitId(), saved.enteredQuantity()))) {
                throw conflict("Frozen goods issue conversion changed");
            }
            if (allocations.evidence(GoodsIssuePosting.consumptionKey(key, line.id())).isPresent()) {
                throw conflict("Goods issue posting identity conflicts");
            }
        }
        var fulfillment = prospectiveFulfillment(source, lines);
        boolean complete = fulfillment.stream().allMatch(line -> line.outstandingBaseQuantity().signum() == 0);

        posting.terminateClaims(id, lines.size());
        var movements = new ArrayList<GoodsIssuePosting.Movement>();
        for (int index = 0; index < lines.size(); index++) {
            var line = lines.get(index);
            var row = planned.get(index).allocation();
            var owner = new ReservationService.Owner(source.warehouseId(), row.balanceId(), source.id(),
                    line.salesOrderLineId());
            var command = new StockPostingService.Command(source.warehouseId(), id, line.id(),
                    line.conversion().enteredUnitId(), line.conversion().enteredQuantity());
            var transition = new ReservationService.Transition(GoodsIssuePosting.consumptionKey(key, line.id()),
                    owner, line.reservationId(), line.baseQuantity());
            var movement = inventory.issueReserved(command, transition);
            movements.add(new GoodsIssuePosting.Movement(line.id(), line.salesOrderLineId(),
                    movement.movementId(), movement.signedQuantity()));
        }
        long actorId = actor().userId();
        issues.update(locked, locked.issuedAt(), locked.note(), COMPLETED.name(), actorId);
        if (complete) {
            orders.transition(source.id(), COMPLETED, actorId);
            audit.recordAdministration(actorId, "SALES_ORDER_COMPLETED", "SALES_ORDER",
                    Long.toString(source.id()), Map.of("status", CONFIRMED.name()), Map.of("status", COMPLETED.name()));
        }
        var result = new GoodsIssuePosting.Result(key, id, COMPLETED, Math.addExact(version, 1),
                source.id(), complete ? COMPLETED : CONFIRMED,
                complete ? Math.addExact(source.version(), 1) : source.version(), movements, fulfillment);
        record(id, "POSTED", state(locked), Map.of("status", COMPLETED.name(), "operationId", key.toString()));
        if (!posting.save(actorId, version, fingerprint, result)) {
            throw conflict("Goods issue posting identity conflicts");
        }
        requireSession(actor(), source.warehouseId(),
                "GOODS_ISSUE_COMPLETE", "SALES_ORDER_READ", "INVENTORY_RESERVE", "UNIT_READ", "PRODUCT_READ");
        return result;
    }

    private GoodsIssuePosting.Result replay(GoodsIssuePostingStore.Replay saved, long issue, byte[] fingerprint) {
        if (saved.issueId() != issue || !java.security.MessageDigest.isEqual(saved.requestSha256(), fingerprint)) {
            throw conflict("Goods issue posting identity conflicts");
        }
        return posting.original(saved);
    }

    private List<GoodsIssuePosting.Quantity> prospectiveFulfillment(SalesOrderModels.Header order, List<Line> lines) {
        var issued = posting.issued(order.id());
        for (var line : lines) {
            issued.merge(line.salesOrderLineId(), line.baseQuantity(), BigDecimal::add);
        }
        var fulfillment = new ArrayList<GoodsIssuePosting.Quantity>();
        for (var line : orders.lines(order.id(), false)) {
            if (allocations.hasUnverifiedDemand(order.id(), order.warehouseId(), line.id())) {
                throw conflict("Sales order inventory evidence requires reconciliation");
            }
            var quantity = issued.getOrDefault(line.id(), BigDecimal.ZERO.setScale(6));
            var remaining = line.baseQuantity().subtract(quantity);
            if (remaining.signum() < 0) {
                throw conflict("Goods issue exceeds remaining sales order quantity");
            }
            fulfillment.add(new GoodsIssuePosting.Quantity(line.id(), line.baseQuantity(), quantity, remaining));
        }
        return fulfillment;
    }

    private List<Line> prepare(SalesOrderModels.Header order, List<Planned> plan) {
        if (order.status() != CONFIRMED || !orders.lockCustomer(order.customerId())) {
            throw invalid("Goods issue requires a confirmed order and active customer");
        }
        var sources = sourceLines(order);
        var seen = new HashSet<Long>();
        var result = new ArrayList<Line>();
        for (var item : plan) {
            var row = item.allocation();
            validate(order, row);
            var source = sources.get(row.salesOrderLineId());
            var base = orders.lockProduct(row.productId()).orElseThrow(() -> invalid("Goods issue product is ineligible"));
            if (source == null || source.baseUnitId() != base || !seen.add(row.id())) {
                throw conflict("Goods issue reservation ownership conflicts");
            }
            var old = item.old();
            if (item.proof() != null) {
                credentials.check(item.proof(), row);
                requireSession(item.proof().issuer(), order.warehouseId(), "SALES_ORDER_READ", "INVENTORY_RESERVE");
                if (issues.redeemed(item.proof().id())) {
                    throw conflict("Goods issue selection was already redeemed");
                }
                requireUnclaimed(row.id(), old == null ? null : old.id());
            } else if (old == null || !old.liveClaim() || old.reservationId() != row.id()) {
                throw conflict("Goods issue claim is incomplete");
            }
            var change = item.change();
            var conversion = change == null ? old.conversion()
                    : snapshot(row.productId(), base, change.enteredUnitId(), change.enteredQuantity());
            if (conversion == null || conversion.baseUnitId() != base
                    || conversion.baseQuantity().compareTo(row.baseQuantity()) != 0) {
                throw conflict("Goods issue quantity must equal the whole reservation");
            }
            result.add(new Line(old == null ? 0 : old.id(), row.salesOrderLineId(), row.productId(), row.locationId(),
                    row.batchId(), row.baseQuantity(), row.id(), true, conversion));
        }
        return result;
    }

    private void validate(SalesOrderModels.Header order, Allocation row) {
        if (order.status() != CONFIRMED || !row.equals(allocation(order, row.id())) || !"ACTIVE".equals(row.status())
                || !issues.eligibleLocation(row.locationId())
                || row.batchId() != null && !issues.eligibleBatch(row.batchId())
                || orders.lockProduct(row.productId()).isEmpty() || !orders.lockCustomer(order.customerId())) {
            throw invalid("Goods issue reservation is ineligible");
        }
    }

    private void requireUnclaimed(long reservation, Long line) {
        if (allocations.hasCompetingIssueClaim(reservation, line)) {
            throw conflict("Reservation already has a live goods issue claim");
        }
    }

    private void save(SalesOrderModels.Header order, long id, List<Line> lines, List<Planned> planned) {
        try {
            for (int i = 0; i < lines.size(); i++) {
                var plan = planned.get(i);
                if (plan.change() != null) {
                    issues.save(id, order.id(), order.warehouseId(), lines.get(i));
                }
                if (plan.proof() != null) {
                    audit.recordAdministration(actor().userId(), "GOODS_ISSUE_SELECTION_REDEEMED",
                            "GOODS_ISSUE_PRESELECTION", plan.proof().id().toString(), Map.of(), Map.of("issueId", id));
                }
            }
        } catch (DuplicateKeyException e) {
            throw conflict("Goods issue claim or redemption conflicts");
        }
    }

    private Snapshot submissionSnapshot(long product, long base, long unit, java.math.BigDecimal quantity) {
        try {
            return snapshot(product, base, unit, quantity);
        } catch (BusinessException e) {
            throw conflict("Review the goods issue conversion snapshot before submitting");
        }
    }

    private Snapshot snapshot(long product, long base, long unit, java.math.BigDecimal quantity) {
        var converted = conversions.resolveDocumentQuantity(unit, base, product, quantity);
        return new Snapshot(unit, base, quantity, converted.targetQuantity(), converted.conversionId(),
                converted.conversionVersion(), converted.factor(), converted.direction().name());
    }

    private static boolean same(Snapshot a, Snapshot b) {
        return a.enteredUnitId() == b.enteredUnitId() && a.baseUnitId() == b.baseUnitId()
                && a.enteredQuantity().compareTo(b.enteredQuantity()) == 0 && a.baseQuantity().compareTo(b.baseQuantity()) == 0
                && Objects.equals(a.conversionId(), b.conversionId()) && Objects.equals(a.conversionVersion(), b.conversionVersion())
                && a.factor().compareTo(b.factor()) == 0 && a.direction().equals(b.direction());
    }

    private Detail detail(Header header) {
        var lines = issues.lines(header.id(), false);
        return new Detail(header, lines, header.trustedClaims() && header.status() == DRAFT
                ? review(lines, order(header.salesOrderId(), false)) : List.of());
    }

    private List<Long> review(List<Line> lines, SalesOrderModels.Header order) {
        var source = sourceLines(order);
        return lines.stream().filter(line -> differentPackaging(line.conversion(), source.get(line.salesOrderLineId())))
                .map(Line::id).toList();
    }

    private static boolean differentPackaging(Snapshot issue, SalesOrderModels.Line source) {
        if (source == null || source.orderUnitId() != issue.enteredUnitId()) {
            return true;
        }
        boolean reciprocal = "RECIPROCAL".equals(issue.direction());
        boolean sourceReciprocal = "RECIPROCAL".equals(source.conversionDirection());
        return reciprocal == sourceReciprocal ? source.conversionFactor().compareTo(issue.factor()) != 0
                : source.conversionFactor().multiply(issue.factor()).compareTo(java.math.BigDecimal.ONE) != 0;
    }

    private Map<Long, SalesOrderModels.Line> sourceLines(SalesOrderModels.Header order) {
        return orders.lines(order.id(), false).stream().collect(Collectors.toMap(SalesOrderModels.Line::id, Function.identity()));
    }

    private void requireSession(SessionPrincipal session, long warehouse, String... grants) {
        if (permissions.resolveSession(session)
                .filter(p -> access.hasWarehouseGrants(session.userId(), p, warehouse, grants)).isEmpty()) {
            throw new AccessDeniedException("Goods issue authority or warehouse access denied");
        }
    }

    private Header stable(Header candidate, List<Line> original) {
        var locked = header(candidate.id(), true);
        if (!locked.equals(candidate) || !issues.lines(locked.id(), true).equals(original)) {
            throw conflict("Goods issue changed during admission");
        }
        return locked;
    }

    private Header header(long id, boolean lock) {
        return issues.header(id, access.currentScope().warehouseIds(), lock).orElseThrow(GoodsIssueService::missing);
    }

    private SalesOrderModels.Header order(long id, boolean lock) {
        var scope = access.currentScope().warehouseIds();
        if (scope.isEmpty()) {
            throw missing();
        }
        return orders.header(id, scope, lock, false).orElseThrow(GoodsIssueService::missing);
    }

    private Allocation allocation(SalesOrderModels.Header order, long id) {
        return allocations.allocation(order.id(), order.warehouseId(), id).orElseThrow(GoodsIssueService::missing);
    }

    private void expected(Header issue, DocumentStatus state, long version) {
        if (!issue.trustedClaims()) {
            throw conflict("Legacy goods issue requires reconciliation");
        }
        if (issue.status() != state || issue.version() != version) {
            throw conflict("Goods issue state or version conflicts");
        }
    }

    private void record(long id, String action, Map<String, ?> before, Map<String, ?> after) {
        audit.recordAdministration(actor().userId(), "GOODS_ISSUE_" + action, "GOODS_ISSUE", Long.toString(id), before, after);
    }

    private static Map<String, Object> state(Header issue) {
        return Map.of("status", issue.status().name(), "version", issue.version(), "warehouseId", issue.warehouseId());
    }

    private static SessionPrincipal actor() { return WarehouseAccessService.currentPrincipal(); }
    private static <T> List<T> values(List<T> list) { return list == null ? List.of() : list; }

    private static <T> T patch(T before, T change, Boolean clear) {
        if (Boolean.TRUE.equals(clear)) {
            if (change != null) {
                throw response(HttpStatus.BAD_REQUEST, "Conflicting goods issue patch fields");
            }
            return null;
        }
        return change == null ? before : change;
    }

    private static ResponseStatusException missing() { return response(HttpStatus.NOT_FOUND, "Goods issue resource not found"); }
    private static ResponseStatusException conflict(String reason) { return response(HttpStatus.CONFLICT, reason); }
    private static BusinessException invalid(String reason) { return new BusinessException(reason); }
    private static ResponseStatusException response(HttpStatus status, String reason) {
        return new ResponseStatusException(status, reason);
    }
}
