package com.nguyentandung.stockflow.wms.inventory.application;

import static com.nguyentandung.stockflow.wms.inventory.application.InventoryQueryModels.*;
import static com.nguyentandung.stockflow.wms.inventory.infrastructure.InventoryQueryRepository.OrderBy.*;
import static org.springframework.http.HttpStatus.BAD_REQUEST;

import com.nguyentandung.stockflow.wms.auth.application.WarehouseAccessService;
import com.nguyentandung.stockflow.wms.inventory.domain.BatchRules;
import com.nguyentandung.stockflow.wms.inventory.infrastructure.InventoryQueryRepository;
import com.nguyentandung.stockflow.wms.inventory.infrastructure.InventoryQueryRepository.Order;
import com.nguyentandung.stockflow.wms.inventory.infrastructure.InventoryQueryRepository.OrderBy;
import com.nguyentandung.stockflow.wms.inventory.infrastructure.InventoryQueryRepository.ProductUnit;
import com.nguyentandung.stockflow.wms.shared.exception.ResourceNotFoundException;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@PreAuthorize("hasAuthority('INVENTORY_READ')")
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class InventoryQueryService {
    private static final Map<String, OrderBy> BALANCE_SORT = Map.of(
            "physicalQuantity", PHYSICAL, "reservedQuantity", RESERVED, "availableQuantity", AVAILABLE);
    private static final Map<String, OrderBy> AVAILABILITY_SORT = Map.of(
            "warehouseId", WAREHOUSE, "physicalQuantity", PHYSICAL, "availableQuantity", AVAILABLE);
    private static final Map<String, OrderBy> BATCH_SORT = Map.of("batchNumber", BATCH_NUMBER, "expiresOn", EXPIRY);

    private final WarehouseAccessService access;
    private final InventoryQueryRepository queries;

    InventoryQueryService(WarehouseAccessService access, InventoryQueryRepository queries) {
        this.access = access;
        this.queries = queries;
    }

    public BalanceView balance(long id) {
        return queries.balance(id, access.currentScope().warehouseIds())
                .orElseThrow(() -> new ResourceNotFoundException("Inventory balance not found"));
    }

    @PreAuthorize("hasAuthority('BATCH_READ')")
    public BatchView batch(long id) {
        return queries.batch(id, access.currentScope().warehouseIds())
                .orElseThrow(() -> new ResourceNotFoundException("Batch not found"));
    }

    @PreAuthorize("hasAuthority('BATCH_READ')")
    public InventoryPage<BatchView> batches(Long productId, Long warehouseId, String number, Paging paging) {
        if (number != null && !BatchRules.validNumber(number)) {
            throw new ResponseStatusException(BAD_REQUEST, "Invalid batch number");
        }
        Order order = order(paging.sort(), BATCH_SORT);
        var visible = scope(new Coordinates(warehouseId, null, null));
        return queries.batches(warehouseId == null ? visible : List.of(warehouseId), productId, number, paging, order);
    }

    public InventoryPage<BalanceView> balances(BalanceFilter filter, Paging paging) {
        Order order = order(paging.sort(), BALANCE_SORT);
        if (filter.productId() != null && filter.sku() != null) {
            throw new ResponseStatusException(BAD_REQUEST, "Supply either productId or sku");
        }
        var scope = scope(filter.coordinates());
        Long productId = filter.productId();
        if (filter.sku() != null) {
            productId = queries.product(filter.sku().toUpperCase(Locale.ROOT))
                    .orElseThrow(InventoryQueryService::productNotFound).id();
        } else if (productId != null) {
            product(productId);
        }
        validateCoordinates(filter.coordinates(), productId, scope);
        return queries.balances(scope, productId, filter.coordinates(), filter.minPhysicalQuantity(),
                filter.minAvailableQuantity(), paging, order);
    }

    public InventoryPage<AvailabilityView> availability(long productId, Coordinates coordinates, Paging paging) {
        Order order = order(paging.sort(), AVAILABILITY_SORT);
        var scope = scope(coordinates);
        ProductUnit product = product(productId);
        validateCoordinates(coordinates, productId, scope);
        return queries.availability(scope, product, coordinates, paging, order);
    }

    private ProductUnit product(long id) {
        return queries.product(id).orElseThrow(InventoryQueryService::productNotFound);
    }

    private static ResourceNotFoundException productNotFound() {
        return new ResourceNotFoundException("Product not found");
    }

    private List<Long> scope(Coordinates coordinates) {
        var scope = access.currentScope().warehouseIds();
        if (coordinates.warehouseId() != null && !scope.contains(coordinates.warehouseId())) {
            throw new AccessDeniedException("Warehouse access denied");
        }
        return scope;
    }

    private void validateCoordinates(Coordinates coordinates, Long productId, List<Long> scope) {
        if (coordinates.locationId() != null) {
            var owner = queries.locationWarehouse(coordinates.locationId(), scope)
                    .orElseThrow(() -> new ResourceNotFoundException("Location not found"));
            if (coordinates.warehouseId() != null && !coordinates.warehouseId().equals(owner)) {
                throw new ResponseStatusException(BAD_REQUEST, "Location does not belong to the selected warehouse");
            }
        }
        if (coordinates.batchId() != null) {
            var owner = queries.visibleBatchProduct(coordinates.batchId(), scope)
                    .orElseThrow(() -> new ResourceNotFoundException("Batch not found"));
            if (productId != null && !productId.equals(owner)) {
                throw new ResponseStatusException(BAD_REQUEST, "Batch does not belong to the selected product");
            }
        }
    }

    private static Order order(String value, Map<String, OrderBy> allowed) {
        if (value == null) {
            return new Order(null, false);
        }
        String[] parts = value.split(",", -1);
        if (parts.length != 2 || !allowed.containsKey(parts[0])
                || !("asc".equals(parts[1]) || "desc".equals(parts[1]))) {
            throw new ResponseStatusException(BAD_REQUEST, "Unsupported inventory sort");
        }
        return new Order(allowed.get(parts[0]), "desc".equals(parts[1]));
    }
}
