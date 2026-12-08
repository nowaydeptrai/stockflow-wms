package com.nguyentandung.stockflow.wms.reporting.application;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

public final class DashboardModels {
    private DashboardModels() {}

    public enum Evidence { VERIFIED, UNDEFINED, UNAVAILABLE, UNSUPPORTED, DISCREPANCY }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Metric<T>(T value, Evidence evidence) {
        public static <T> Metric<T> known(T value) { return new Metric<>(value, Evidence.VERIFIED); }
        public static <T> Metric<T> unavailable(Evidence evidence) { return new Metric<>(null, evidence); }
    }

    public record Money(String amount, String currency) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Inventory(Long activeWarehouses, long stockedSkus, long availableSkus, long zeroAvailableSkus,
                            Metric<Money> value) {}
    public record Expiry(LocalDate businessDate, int horizonDays, long expired, long expiring, long outsideHorizon, long undated) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Orders(long open, long pendingApproval, long completed, long cancelled,
                         Metric<Long> partial, Metric<Long> awaitingAllocation, Metric<Long> awaitingIssue,
                         Metric<Long> completedInPeriod, Metric<String> fulfillmentCoverage) {}
    public record Queue(long draft, long pendingApproval, long confirmed) {}
    public record Stocktaking(long open, long coordinates, long observed, long countedZero, long uncounted) {}
    public record Corrections(long pending, Metric<Long> outstanding) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Operations(Queue transfers, Queue adjustments, Stocktaking stocktaking, Corrections corrections) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record TrendBucket(LocalDate from, LocalDate to, Map<String, Long> movements,
                              Long purchaseOrders, Long salesOrders, Long completedPurchases, Long completedSales,
                              Long goodsReceipts, Long goodsIssues, Metric<Money> inventoryValueChange) {}
    public record Trends(LocalDate from, LocalDate to, DashboardRequest.Bucket bucket, List<TrendBucket> buckets) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Dashboard(Instant generatedAt, Inventory inventory, Expiry expiry, Orders purchasing, Orders sales,
                            Operations operations, Trends trends) {}
}
