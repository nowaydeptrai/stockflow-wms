package com.nguyentandung.stockflow.wms.reconciliation.application;

import static com.nguyentandung.stockflow.wms.reconciliation.application.ReconciliationModels.*;
import static com.nguyentandung.stockflow.wms.reconciliation.application.ReconciliationModels.Outcome.*;

import com.nguyentandung.stockflow.wms.auth.application.WarehouseAccessService;
import com.nguyentandung.stockflow.wms.reconciliation.infrastructure.ReconciliationStore;
import com.nguyentandung.stockflow.wms.reconciliation.infrastructure.ReconciliationStore.*;
import com.nguyentandung.stockflow.wms.shared.exception.ResourceNotFoundException;
import com.nguyentandung.stockflow.wms.shared.persistence.DocumentStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@Service
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class StockReconciliationService {
    private final ReconciliationStore store;
    private final WarehouseAccessService access;
    private final JsonMapper json;

    StockReconciliationService(ReconciliationStore store, WarehouseAccessService access, JsonMapper json) {
        this.store = store;
        this.access = access;
        this.json = json;
    }

    @PreAuthorize("hasAuthority('STOCK_TRANSFER_READ') and hasAuthority('INVENTORY_READ')")
    public Result transfer(long id, long after, int limit) {
        return reconcile(Family.STOCK_TRANSFER, id, after, limit);
    }

    @PreAuthorize("hasAuthority('STOCK_ADJUSTMENT_READ') and hasAuthority('INVENTORY_READ')")
    public Result adjustment(long id, long after, int limit) {
        return reconcile(Family.STOCK_ADJUSTMENT, id, after, limit);
    }

    private Result reconcile(Family family, long id, long after, int limit) {
        var scope = access.currentScope().warehouseIds();
        var header = (scope.isEmpty() ? Optional.<Header>empty() : store.header(family, id, scope))
                .orElseThrow(() -> new ResourceNotFoundException("Stock document not found"));
        boolean financial = WarehouseAccessService.currentPrincipal().grants().permissions().contains("INVENTORY_COST_READ");
        var lines = new LinkedHashMap<Long, Map<String, ExpectedLeg>>();
        boolean completed = header.status() == DocumentStatus.COMPLETED;
        for (var terms : store.lines(family, id, financial)) {
            lines.put(terms.id(), expectedLegs(family, header, terms));
        }
        Outcome outcome = header.supported() ? VERIFIED : INSUFFICIENT_EVIDENCE;
        if (completed && lines.isEmpty()) {
            outcome = outcome.combine(INSUFFICIENT_EVIDENCE);
        }
        try (var evidence = store.evidence(family, id, financial)) {
            var rows = evidence.iterator();
            while (rows.hasNext()) {
                var actual = rows.next();
                var byType = lines.get(actual.line());
                var leg = byType == null ? null : byType.get(actual.type());
                if (leg == null || leg.actual != null) {
                    outcome = DISCREPANCY;
                } else {
                    leg.actual = actual;
                }
            }
        }
        outcome = outcome.combine(checkOperation(id, header, lines, store.operation(family, id)));

        var resultLines = new ArrayList<Line>(lines.size());
        for (var entry : lines.entrySet()) {
            var expected = entry.getValue();
            boolean valueMismatch = financial && family == Family.STOCK_TRANSFER && inconsistentTransferValue(header, expected);
            boolean pairIncomplete = family == Family.STOCK_TRANSFER && completed && expected.values().stream()
                    .anyMatch(leg -> leg.actual == null || leg.actual.valueDelta() == null);
            var legs = new ArrayList<Leg>(expected.size());
            Outcome lineOutcome = VERIFIED;
            for (var leg : expected.values()) {
                Outcome status = leg.status(family, id, header);
                lineOutcome = lineOutcome.combine(status);
                BigDecimal expectedQuantity = header.supported() && !completed ? BigDecimal.ZERO : leg.quantity;
                var value = financial ? leg.finance(header, status, valueMismatch, pairIncomplete) : null;
                legs.add(new Leg(leg.type, expectedQuantity,
                        status == VERIFIED ? expectedQuantity : null, status, value));
            }
            resultLines.add(new Line(entry.getKey(), lineOutcome, List.copyOf(legs)));
            outcome = outcome.combine(lineOutcome);
        }

        var page = store.page(family, id, header, after, limit + 1);
        Long next = page.size() > limit ? page.get(limit - 1).movementId() : null;
        return new Result(id, header.status(), outcome, List.copyOf(resultLines),
                List.copyOf(page.subList(0, Math.min(page.size(), limit))), next);
    }

    private static Map<String, ExpectedLeg> expectedLegs(Family family, Header header, Terms terms) {
        var legs = new LinkedHashMap<String, ExpectedLeg>();
        if (family == Family.STOCK_TRANSFER) {
            legs.put("TRANSFER_OUT", new ExpectedLeg(terms, "TRANSFER_OUT", header.warehouse(),
                    terms.location(), terms.baseQuantity().negate()));
            legs.put("TRANSFER_IN", new ExpectedLeg(terms, "TRANSFER_IN", header.destination(),
                    terms.destination(), terms.baseQuantity()));
        } else {
            BigDecimal quantity = terms.baseQuantity();
            if ("DECREASE".equals(terms.direction())) {
                quantity = quantity.negate();
            }
            legs.put("ADJUSTMENT", new ExpectedLeg(terms, "ADJUSTMENT", header.warehouse(), terms.location(), quantity));
        }
        return legs;
    }

    private Outcome checkOperation(long id, Header header, Map<Long, Map<String, ExpectedLeg>> lines,
                                   Optional<Operation> operation) {
        if (operation.isEmpty()) {
            return header.status() == DocumentStatus.COMPLETED ? INSUFFICIENT_EVIDENCE : VERIFIED;
        }
        var stored = operation.get();
        if (!header.supported() || header.status() != DocumentStatus.COMPLETED || !stored.metadataMatches()) {
            return DISCREPANCY;
        }
        var receipt = json.readTree(stored.receipt());
        if (!stored.uuid().equals(receipt.path("operationId").asText())
                || !matchesId(receipt.path("documentId"), id) || !matchesId(receipt.path("version"), header.version())
                || !header.status().name().equals(receipt.path("status").asText())
                || !matchesTimestamp(receipt.path("postedAt"), header.updatedAt().toInstant())
                || !receipt.path("lines").isArray() || receipt.path("lines").size() != lines.size()) {
            return DISCREPANCY;
        }
        var receiptLines = receipt.path("lines").iterator();
        for (var entry : lines.entrySet()) {
            var recordedLine = receiptLines.next();
            var movements = recordedLine.path("movements");
            if (!matchesId(recordedLine.path("id"), entry.getKey()) || !movements.isArray()
                    || movements.size() != entry.getValue().size()) {
                return DISCREPANCY;
            }
            var recordedMovements = movements.iterator();
            for (var leg : entry.getValue().values()) {
                var recorded = recordedMovements.next();
                var movementId = recorded.path("movementId");
                var quantity = recorded.path("signedBaseQuantity");
                if (!leg.type.equals(recorded.path("movementType").asText())
                        || !matchesId(recorded.path("warehouseId"), leg.warehouse)
                        || !matchesId(recorded.path("locationId"), leg.location)
                        || !movementId.isIntegralNumber() || !movementId.canConvertToLong() || movementId.asLong() <= 0
                        || !quantity.isNumber() || !equal(leg.quantity, quantity.decimalValue())
                        || (leg.actual != null && !matchesId(movementId, leg.actual.id()))) {
                    return DISCREPANCY;
                }
            }
        }
        return stored.auditMatches() ? VERIFIED : stored.auditExists() ? DISCREPANCY : INSUFFICIENT_EVIDENCE;
    }

    private static boolean matchesId(JsonNode node, long value) {
        return node.isIntegralNumber() && node.canConvertToLong() && node.asLong() == value;
    }

    private static boolean matchesTimestamp(JsonNode node, Instant value) {
        try {
            return Instant.parse(node.asText()).equals(value);
        } catch (DateTimeParseException ignored) {
            return false;
        }
    }

    private static boolean equal(BigDecimal left, BigDecimal right) {
        return left != null && right != null && left.compareTo(right) == 0;
    }

    private static boolean inconsistentTransferValue(Header header, Map<String, ExpectedLeg> legs) {
        var outgoing = legs.get("TRANSFER_OUT").actual;
        var incoming = legs.get("TRANSFER_IN").actual;
        if (outgoing == null || outgoing.valueDelta() == null || incoming == null || incoming.valueDelta() == null) {
            return false;
        }
        return !Objects.equals(outgoing.currency(), incoming.currency())
                || outgoing.valueDelta().add(incoming.valueDelta()).signum() != 0
                || (header.warehouse() == header.destination() && outgoing.valueDelta().signum() != 0);
    }

    private static final class ExpectedLeg {
        private final Terms terms;
        private final String type;
        private final long warehouse;
        private final long location;
        private final BigDecimal quantity;
        private Evidence actual;

        private ExpectedLeg(Terms terms, String type, long warehouse, long location, BigDecimal quantity) {
            this.terms = terms;
            this.type = type;
            this.warehouse = warehouse;
            this.location = location;
            this.quantity = quantity;
        }

        private Outcome status(Family family, long id, Header header) {
            boolean completed = header.status() == DocumentStatus.COMPLETED;
            if (actual == null) {
                return header.supported() && !completed ? VERIFIED : INSUFFICIENT_EVIDENCE;
            }
            if (actual.warehouse() != warehouse || actual.location() != location || actual.product() != terms.product()
                    || !Objects.equals(actual.batch(), terms.batch())
                    || (quantity != null && !equal(quantity, actual.quantity()))) {
                return DISCREPANCY;
            }
            if (!header.supported()) {
                return INSUFFICIENT_EVIDENCE;
            }
            String key = family.name() + ":" + id + ":" + terms.id() + ":" + type;
            if (!completed || !key.equals(actual.key()) || !Objects.equals(header.actor(), actual.actor())) {
                return DISCREPANCY;
            }
            if (actual.snapshot() == null || terms.snapshot().enteredUnit() == null) {
                return INSUFFICIENT_EVIDENCE;
            }
            var actualSnapshot = actual.snapshot();
            var expectedSnapshot = terms.snapshot();
            return Objects.equals(expectedSnapshot.enteredUnit(), actualSnapshot.enteredUnit())
                    && Objects.equals(expectedSnapshot.baseUnit(), actualSnapshot.baseUnit())
                    && equal(expectedSnapshot.enteredQuantity(), actualSnapshot.enteredQuantity())
                    && Objects.equals(expectedSnapshot.conversion(), actualSnapshot.conversion())
                    && Objects.equals(expectedSnapshot.conversionVersion(), actualSnapshot.conversionVersion())
                    && Objects.equals(expectedSnapshot.direction(), actualSnapshot.direction())
                    && equal(expectedSnapshot.factor(), actualSnapshot.factor()) ? VERIFIED : DISCREPANCY;
        }

        private Financial finance(Header header, Outcome status, boolean valueMismatch, boolean pairIncomplete) {
            if (actual == null) {
                return status == VERIFIED ? new Financial(null, BigDecimal.ZERO, VERIFIED)
                        : new Financial(null, null, status);
            }
            var delta = actual.valueDelta();
            if (status == DISCREPANCY || valueMismatch || (delta != null && invalidValue(header, delta))) {
                return new Financial(null, null, DISCREPANCY);
            }
            if (delta == null || status != VERIFIED || pairIncomplete) {
                return new Financial(null, null, INSUFFICIENT_EVIDENCE);
            }
            return new Financial(actual.currency(), delta, VERIFIED);
        }

        private boolean invalidValue(Header header, BigDecimal delta) {
            if (quantity == null) {
                return false;
            }
            if (quantity.signum() < 0 && delta.signum() > 0 || quantity.signum() > 0 && delta.signum() < 0) {
                return true;
            }
            if (!type.equals("ADJUSTMENT")) {
                return header.warehouse() == header.destination() && delta.signum() != 0;
            }
            return "INCREASE".equals(terms.direction()) && (terms.approvedCost() == null
                    || !Objects.equals(terms.costCurrency(), actual.currency())
                    || !equal(terms.approvedCost(), actual.ledgerCost())
                    || !equal(terms.approvedCost().multiply(quantity), delta));
        }
    }
}
