package com.nguyentandung.stockflow.wms.inventory.application;

import static com.nguyentandung.stockflow.wms.inventory.domain.MovingAverage.requireRange;

import com.nguyentandung.stockflow.wms.auth.application.WarehouseAccessService;
import com.nguyentandung.stockflow.wms.catalog.application.UnitModels.QuantityView;
import com.nguyentandung.stockflow.wms.inventory.domain.MovingAverage;
import com.nguyentandung.stockflow.wms.inventory.domain.MovingAverage.Change;
import com.nguyentandung.stockflow.wms.inventory.infrastructure.StockPostingRepository;
import com.nguyentandung.stockflow.wms.inventory.infrastructure.StockPostingRepository.Balance;
import com.nguyentandung.stockflow.wms.inventory.infrastructure.StockPostingRepository.Pool;
import com.nguyentandung.stockflow.wms.shared.exception.BusinessException;
import java.math.BigDecimal;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional(propagation = Propagation.MANDATORY)
@PreAuthorize("hasAuthority('STOCK_ADJUSTMENT_COMPLETE')")
public class StockAdjustmentPosting {
    private static final Comparator<Coordinate> COORDINATE_ORDER = Comparator.comparingLong(Coordinate::location)
            .thenComparingLong(Coordinate::product).thenComparing(Coordinate::batch, Comparator.nullsFirst(Comparator.naturalOrder()));

    public record Delta(long lineId, long location, long product, Long batch, boolean increase,
                        QuantityView conversion, String approvedCurrency, BigDecimal approvedCost) {
        BigDecimal quantity() { return conversion.targetQuantity(); }
        BigDecimal signedQuantity() { return increase ? quantity() : quantity().negate(); }
        Coordinate coordinate() { return new Coordinate(location, product, batch); }
    }
    private record Coordinate(long location, long product, Long batch) {}
    private record Movement(Delta line, Change valuation) {}

    private final StockPostingRepository stock;
    private final WarehouseAccessService access;
    private final String currency;

    StockAdjustmentPosting(StockPostingRepository stock, WarehouseAccessService access,
                           @Value("${stockflow.inventory.currency:VND}") String currency) {
        this.stock = stock;
        this.access = access;
        this.currency = Currency.getInstance(currency).getCurrencyCode();
    }

    public Map<Long, Optional<Pool>> lockPools(long warehouse, Collection<Long> products) {
        requireAdmission(warehouse);
        var locked = new LinkedHashMap<Long, Optional<Pool>>();
        products.stream().distinct().sorted().forEach(product -> locked.put(product, stock.pool(warehouse, product)));
        return locked;
    }

    public void post(long document, long warehouse, List<Delta> lines, Map<Long, Optional<Pool>> locked) {
        requireAdmission(warehouse);
        long actor = WarehouseAccessService.currentPrincipal().userId();
        var pools = openingPools(warehouse, locked);
        if (locked.values().stream().anyMatch(Optional::isEmpty) && !currency.equals(stock.pinCurrency(currency))) {
            throw conflict("Configured currency differs from the pinned inventory currency");
        }

        var gross = new TreeMap<Coordinate, BigDecimal>(COORDINATE_ORDER);
        var net = new TreeMap<Coordinate, BigDecimal>(COORDINATE_ORDER);
        for (var line : lines) {
            if (line.increase() && !currency.equals(line.approvedCurrency())) {
                throw conflict("Approved cost currency differs from inventory currency");
            }
            if (!line.increase()) {
                gross.merge(line.coordinate(), line.quantity(), BigDecimal::add);
            }
            net.merge(line.coordinate(), line.signedQuantity(), BigDecimal::add);
        }
        var balances = new LinkedHashMap<Coordinate, Balance>();
        for (var coordinate : net.keySet()) {
            var existing = findBalance(warehouse, coordinate);
            if (existing.isEmpty() && gross.containsKey(coordinate)) {
                throw insufficient();
            }
            if (existing.isEmpty()) {
                stock.initializeBalance(warehouse, coordinate.location(), coordinate.product(), coordinate.batch(), actor);
            }
            var opening = existing.orElseGet(() -> findBalance(warehouse, coordinate).orElseThrow());
            if (stock.activeReserved(opening.id()).compareTo(opening.quantityReserved()) != 0) {
                throw conflict("Opening reserved quantity requires reconciliation");
            }
            if (opening.quantityOnHand().subtract(opening.quantityReserved())
                    .compareTo(gross.getOrDefault(coordinate, BigDecimal.ZERO)) < 0) {
                throw insufficient();
            }
            requireRange(opening.quantityOnHand().add(net.get(coordinate)), 20, 6);
            balances.put(coordinate, opening);
        }

        // Callers supply frozen lines in ID order. Each decrease uses the pool rate at its posting step.
        var movements = new ArrayList<Movement>();
        for (var line : lines) {
            var pool = pools.get(line.product());
            var change = line.increase()
                    ? MovingAverage.receipt(pool.quantity(), pool.value(), line.quantity(), line.approvedCost())
                    : MovingAverage.issue(pool.quantity(), pool.value(), line.quantity());
            pools.put(line.product(), change);
            movements.add(new Movement(line, change));
        }
        pools.forEach((product, change) -> {
            if (locked.get(product).isEmpty()) {
                stock.initializePool(warehouse, product, currency);
            }
            stock.writePool(warehouse, product, change);
        });
        balances.forEach((coordinate, opening) -> {
            var pool = pools.get(coordinate.product());
            var average = MovingAverage.average(pool.quantity(), pool.value());
            requireRange(average, 20, 6);
            stock.writeBalance(opening.id(), opening.quantityOnHand().add(net.get(coordinate)),
                    opening.quantityReserved(), average, actor);
        });
        for (var movement : movements) {
            var line = movement.line();
            String key = "STOCK_ADJUSTMENT:" + document + ":" + line.lineId() + ":ADJUSTMENT";
            long id = stock.append(warehouse, line.location(), line.product(), line.batch(), key,
                    "STOCK_ADJUSTMENT", document, line.lineId(), "ADJUSTMENT", line.signedQuantity(),
                    movement.valuation().ledgerCost(), actor);
            stock.appendEvidence(id, line.conversion(), currency, movement.valuation().delta());
        }
    }

    private Map<Long, Change> openingPools(long warehouse, Map<Long, Optional<Pool>> locked) {
        var pools = new LinkedHashMap<Long, Change>();
        locked.forEach((product, existing) -> {
            var physical = stock.physical(warehouse, product);
            if (existing.isEmpty() && physical.signum() != 0) {
                throw conflict("Opening inventory valuation requires reconciliation");
            }
            var pool = existing.orElse(new Pool(currency, BigDecimal.ZERO, BigDecimal.ZERO));
            if (!currency.equals(pool.currency()) || physical.compareTo(pool.physicalQuantity()) != 0) {
                throw conflict("Inventory currency or quantity requires reconciliation");
            }
            pools.put(product, new Change(pool.physicalQuantity(), pool.inventoryValue(), BigDecimal.ZERO, BigDecimal.ZERO));
        });
        return pools;
    }

    private Optional<Balance> findBalance(long warehouse, Coordinate coordinate) {
        return stock.balance(warehouse, coordinate.location(), coordinate.product(), coordinate.batch());
    }

    private void requireAdmission(long warehouse) {
        if (TransactionSynchronizationManager.isCurrentTransactionReadOnly() || !stock.isReadCommitted()) {
            throw new IllegalStateException("Adjustment posting requires a writable READ COMMITTED caller transaction");
        }
        access.requireAccess(warehouse);
    }

    private static BusinessException insufficient() {
        return new BusinessException("Insufficient available stock");
    }

    private static ResponseStatusException conflict(String reason) {
        return new ResponseStatusException(HttpStatus.CONFLICT, reason);
    }
}
