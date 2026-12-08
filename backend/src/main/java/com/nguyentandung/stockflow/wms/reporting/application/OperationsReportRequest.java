package com.nguyentandung.stockflow.wms.reporting.application;

import com.nguyentandung.stockflow.wms.shared.request.ReadParameters;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.Set;
import org.springframework.util.MultiValueMap;

public record OperationsReportRequest(Kind kind, Group group, Long warehouse, Long product, Long batch,
                                      Long session, Mode mode, Status status, Integer horizon, Expiry expiry,
                                      boolean includeZero, boolean variance, boolean corrections, int limit, String cursor) {
    public enum Kind { WAREHOUSE, BATCH, STOCKTAKING }
    public enum Group { WAREHOUSE, PRODUCT, SESSION, COORDINATE }
    public enum Mode { FULL, TARGETED }
    public enum Status { OPEN, COMPLETED, CANCELLED }
    public enum Expiry { EXPIRED, EXPIRING, OUTSIDE_HORIZON, UNDATED }

    public static OperationsReportRequest parse(Kind kind, MultiValueMap<String, String> input) {
        var filters = new ReadParameters(input, switch (kind) {
            case WAREHOUSE -> Set.of("warehouseId", "productId", "groupBy", "limit", "cursor");
            case BATCH -> Set.of("warehouseId", "productId", "batchId", "horizonDays", "expiryStatus", "includeZeroStock", "limit", "cursor");
            case STOCKTAKING -> Set.of("warehouseId", "sessionId", "mode", "status", "groupBy", "includeVariance",
                    "includeCorrections", "limit", "cursor");
        });
        var group = option(Group.class, filters.text("groupBy"));
        if (group == null && kind != Kind.BATCH) group = kind == Kind.WAREHOUSE ? Group.WAREHOUSE : Group.SESSION;
        if ((kind == Kind.WAREHOUSE && group != Group.WAREHOUSE && group != Group.PRODUCT)
                || (kind == Kind.STOCKTAKING && group != Group.SESSION && group != Group.COORDINATE && group != Group.WAREHOUSE)) {
            throw ReadParameters.invalid();
        }
        Integer horizon = null;
        if (kind == Kind.BATCH) {
            var days = filters.text("horizonDays");
            if (days == null || !days.matches("0|[1-9][0-9]{0,2}")) throw ReadParameters.invalid();
            horizon = Integer.valueOf(days);
            if (horizon > 366) throw ReadParameters.invalid();
        }
        return new OperationsReportRequest(kind, group, filters.identifier("warehouseId"), filters.identifier("productId"),
                filters.identifier("batchId"), filters.identifier("sessionId"), option(Mode.class, filters.text("mode")),
                option(Status.class, filters.text("status")), horizon, option(Expiry.class, filters.text("expiryStatus")),
                filters.flag("includeZeroStock"), filters.flag("includeVariance"), filters.flag("includeCorrections"),
                filters.limit(), filters.text("cursor"));
    }

    private static <E extends Enum<E>> E option(Class<E> type, String value) {
        try {
            return value == null ? null : Enum.valueOf(type, value);
        } catch (IllegalArgumentException ex) {
            throw ReadParameters.invalid();
        }
    }

    public ReportRequest.Key boundary(LocalDate businessDate, boolean locationCounts) {
        return ReportRequest.boundary(cursor, signature(businessDate, locationCounts));
    }

    public String encode(ReportRequest.Key key, LocalDate businessDate, boolean locationCounts) {
        return ReportRequest.encode(key, signature(businessDate, locationCounts));
    }

    private String signature(LocalDate businessDate, boolean locationCounts) {
        return ReportRequest.fingerprint(Arrays.asList(kind, group, warehouse, product, batch, session, mode, status,
                horizon, expiry, includeZero, variance, corrections, businessDate, locationCounts).toString());
    }
}
