package com.nguyentandung.stockflow.wms.inventory.application;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public final class InventoryQueryModels {
    private InventoryQueryModels() {
    }

    public record Coordinates(Long warehouseId, Long locationId, Long batchId) {}

    public record BalanceFilter(Long productId, String sku, Coordinates coordinates,
                                BigDecimal minPhysicalQuantity, BigDecimal minAvailableQuantity) {}

    public record Paging(int page, int size, String sort) {}

    public record BatchView(long id, long productId, String batchNumber, LocalDate manufacturedOn,
                            LocalDate expiresOn) {}

    public record BalanceView(long id, long productId, long baseUnitId, long warehouseId, long locationId,
                              Long batchId, BigDecimal physicalQuantity, BigDecimal reservedQuantity,
                              BigDecimal availableQuantity) {}

    public record AvailabilityView(long productId, long baseUnitId, long warehouseId,
                                   BigDecimal physicalQuantity, BigDecimal reservedQuantity,
                                   BigDecimal availableQuantity) {}

    public record InventoryPage<T>(List<T> content, int page, int size, long totalElements, long totalPages) {
        public InventoryPage(List<T> content, Paging paging, long totalElements) {
            this(content, paging.page(), paging.size(), totalElements,
                    totalElements / paging.size() + (totalElements % paging.size() == 0 ? 0 : 1));
        }
    }
}
