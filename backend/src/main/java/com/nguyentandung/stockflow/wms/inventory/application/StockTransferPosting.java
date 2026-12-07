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
import java.util.stream.Stream;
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
@PreAuthorize("hasAuthority('STOCK_TRANSFER_COMPLETE')")
public class StockTransferPosting {
    private static final String TYPE = "STOCK_TRANSFER";
    private static final Comparator<Coordinate> COORDINATE_ORDER = Comparator.comparingLong(Coordinate::warehouse)
            .thenComparingLong(Coordinate::location).thenComparingLong(Coordinate::product)
            .thenComparing(Coordinate::batch, Comparator.nullsFirst(Comparator.naturalOrder()));

    public record PoolKey(long warehouse, long product) {}
    public record LegPair(long lineId, long product, Long batch, long sourceLocation, long destinationLocation,
                          QuantityView conversion) {}
    private record Coordinate(long warehouse, long location, long product, Long batch) {
        PoolKey pool() { return new PoolKey(warehouse, product); }
    }
    private record Movement(long line, Coordinate coordinate, QuantityView conversion, String type, BigDecimal quantity,
                            BigDecimal displayCost, BigDecimal valueDelta) {}

    private final StockPostingRepository stock;
    private final WarehouseAccessService access;
    private final String currency;

    StockTransferPosting(StockPostingRepository stock, WarehouseAccessService access,
                         @Value("${stockflow.inventory.currency:VND}") String currency) {
        this.stock = stock;
        this.access = access;
        this.currency = Currency.getInstance(currency).getCurrencyCode();
    }

    public Map<PoolKey, Optional<Pool>> lockPools(long source, long destination, Collection<Long> products) {
        requireAdmission(source, destination);
        var result = new LinkedHashMap<PoolKey, Optional<Pool>>();
        Stream.of(source, destination).distinct().sorted().forEach(warehouse ->
                products.stream().distinct().sorted().forEach(product ->
                        result.put(new PoolKey(warehouse, product), stock.pool(warehouse, product))));
        return result;
    }

    public void post(long transfer, long source, long destination, List<LegPair> lines,
                     Map<PoolKey, Optional<Pool>> lockedPools) {
        requireAdmission(source, destination);
        long actor = WarehouseAccessService.currentPrincipal().userId();
        var required = new TreeMap<Coordinate, BigDecimal>(COORDINATE_ORDER);
        var net = new TreeMap<Coordinate, BigDecimal>(COORDINATE_ORDER);
        for (var line : lines) {
            var from = coordinate(source, line.sourceLocation(), line);
            var to = coordinate(destination, line.destinationLocation(), line);
            var quantity = line.conversion().targetQuantity();
            required.merge(from, quantity, BigDecimal::add);
            net.merge(from, quantity.negate(), BigDecimal::add);
            net.merge(to, quantity, BigDecimal::add);
        }

        var pools = openingPools(lockedPools);
        var balances = new LinkedHashMap<Coordinate, Balance>();
        for (var coordinate : net.keySet()) {
            var opening = findBalance(coordinate);
            if (opening.isEmpty() && required.containsKey(coordinate)) {
                throw insufficient();
            }
            if (opening.isEmpty()) {
                stock.initializeBalance(coordinate.warehouse(), coordinate.location(), coordinate.product(),
                        coordinate.batch(), actor);
            }
            var balance = opening.orElseGet(() -> findBalance(coordinate).orElseThrow());
            if (stock.activeReserved(balance.id()).compareTo(balance.quantityReserved()) != 0) {
                throw conflict("Opening reserved quantity requires reconciliation");
            }
            if (balance.quantityOnHand().subtract(balance.quantityReserved())
                    .compareTo(required.getOrDefault(coordinate, BigDecimal.ZERO)) < 0) {
                throw insufficient();
            }
            requireRange(balance.quantityOnHand().add(net.get(coordinate)), 20, 6);
            balances.put(coordinate, balance);
        }

        var movements = new ArrayList<Movement>();
        for (var line : lines) {
            var from = coordinate(source, line.sourceLocation(), line);
            var to = coordinate(destination, line.destinationLocation(), line);
            var quantity = line.conversion().targetQuantity();
            var sourcePool = pools.get(from.pool());
            BigDecimal outgoing = BigDecimal.ZERO.setScale(12);
            BigDecimal display = MovingAverage.average(sourcePool.quantity(), sourcePool.value());
            if (source != destination) {
                var issue = MovingAverage.issue(sourcePool.quantity(), sourcePool.value(), quantity);
                outgoing = issue.delta();
                display = issue.ledgerCost();
                pools.put(from.pool(), issue);
                var targetPool = pools.get(to.pool());
                pools.put(to.pool(), MovingAverage.transferCredit(targetPool.quantity(), targetPool.value(),
                        quantity, outgoing.negate()));
            }
            movements.add(new Movement(line.lineId(), from, line.conversion(), "TRANSFER_OUT",
                    quantity.negate(), display, outgoing));
            movements.add(new Movement(line.lineId(), to, line.conversion(), "TRANSFER_IN",
                    quantity, display, outgoing.negate()));
        }

        if (source != destination) {
            pools.forEach((key, change) -> {
                if (lockedPools.get(key).isEmpty()) {
                    stock.initializePool(key.warehouse(), key.product(), currency);
                }
                stock.writePool(key.warehouse(), key.product(), change);
            });
        }
        balances.forEach((coordinate, opening) -> {
            var pool = pools.get(coordinate.pool());
            BigDecimal average = MovingAverage.average(pool.quantity(), pool.value());
            requireRange(average, 20, 6);
            stock.writeBalance(opening.id(), opening.quantityOnHand().add(net.get(coordinate)),
                    opening.quantityReserved(), average, actor);
        });
        movements.forEach(movement -> append(transfer, actor, movement));
    }

    private Map<PoolKey, Change> openingPools(Map<PoolKey, Optional<Pool>> locked) {
        var result = new LinkedHashMap<PoolKey, Change>();
        locked.forEach((key, existing) -> {
            BigDecimal physical = stock.physical(key.warehouse(), key.product());
            if (existing.isEmpty() && physical.signum() != 0) {
                throw conflict("Opening inventory valuation requires reconciliation");
            }
            var pool = existing.orElse(new Pool(currency, BigDecimal.ZERO, BigDecimal.ZERO));
            if (!currency.equals(pool.currency()) || physical.compareTo(pool.physicalQuantity()) != 0) {
                throw conflict("Inventory currency or quantity requires reconciliation");
            }
            result.put(key, new Change(pool.physicalQuantity(), pool.inventoryValue(), BigDecimal.ZERO, BigDecimal.ZERO));
        });
        return result;
    }

    private void append(long transfer, long actor, Movement movement) {
        var coordinate = movement.coordinate();
        String key = TYPE + ":" + transfer + ":" + movement.line() + ":" + movement.type();
        long id = stock.append(coordinate.warehouse(), coordinate.location(), coordinate.product(), coordinate.batch(),
                key, TYPE, transfer, movement.line(),
                movement.type(), movement.quantity(), movement.displayCost(), actor);
        stock.appendEvidence(id, movement.conversion(), currency, movement.valueDelta());
    }

    private Optional<Balance> findBalance(Coordinate coordinate) {
        return stock.balance(coordinate.warehouse(), coordinate.location(), coordinate.product(), coordinate.batch());
    }

    private void requireAdmission(long source, long destination) {
        if (TransactionSynchronizationManager.isCurrentTransactionReadOnly() || !stock.isReadCommitted()) {
            throw new IllegalStateException("Transfer posting requires a writable READ COMMITTED caller transaction");
        }
        access.requireAccess(source);
        access.requireAccess(destination);
    }

    private static Coordinate coordinate(long warehouse, long location, LegPair line) {
        return new Coordinate(warehouse, location, line.product(), line.batch());
    }

    private static BusinessException insufficient() {
        return new BusinessException("Insufficient available stock");
    }

    private static ResponseStatusException conflict(String reason) {
        return new ResponseStatusException(HttpStatus.CONFLICT, reason);
    }
}
