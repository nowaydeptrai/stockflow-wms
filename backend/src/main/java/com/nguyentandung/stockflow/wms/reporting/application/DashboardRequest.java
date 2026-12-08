package com.nguyentandung.stockflow.wms.reporting.application;

import com.nguyentandung.stockflow.wms.shared.request.ReadParameters;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.springframework.util.MultiValueMap;

public record DashboardRequest(Long warehouse, LocalDate from, LocalDate to, Bucket bucket,
                               Integer horizon, boolean financial, boolean corrections) {
    public static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    public enum Bucket { DAY, MONTH }

    public static DashboardRequest parse(MultiValueMap<String, String> input) {
        var filters = new ReadParameters(input, Set.of("warehouseId", "from", "to", "bucket", "horizonDays", "includeFinancial", "includeCorrections"));
        LocalDate from = filters.date("from");
        LocalDate to = filters.date("to");
        String requested = filters.text("bucket");
        Bucket bucket = switch (requested == null ? "DAY" : requested) {
            case "DAY" -> Bucket.DAY;
            case "MONTH" -> Bucket.MONTH;
            default -> throw ReadParameters.invalid();
        };
        if ((from == null) != (to == null) || from == null && requested != null) throw ReadParameters.invalid();
        if (from != null && (!from.isBefore(to) || ChronoUnit.DAYS.between(from, to) > 366
                || bucket == Bucket.DAY && ChronoUnit.DAYS.between(from, to) > 90
                || bucket == Bucket.MONTH && ChronoUnit.MONTHS.between(from.withDayOfMonth(1),
                    to.minusDays(1).withDayOfMonth(1)) >= 12)) throw ReadParameters.invalid();
        var days = filters.text("horizonDays");
        Integer horizon = null;
        if (days != null) {
            if (!days.matches("0|[1-9][0-9]{0,2}")) throw ReadParameters.invalid();
            horizon = Integer.valueOf(days);
            if (horizon > 366) throw ReadParameters.invalid();
        }
        return new DashboardRequest(filters.identifier("warehouseId"), from, to, bucket, horizon,
                filters.flag("includeFinancial"),filters.flag("includeCorrections"));
    }

    public OffsetDateTime start() { return from.atStartOfDay(BUSINESS_ZONE).toOffsetDateTime(); }
    public OffsetDateTime end() { return to.atStartOfDay(BUSINESS_ZONE).toOffsetDateTime(); }
    public String bucketUnit() { return bucket == Bucket.DAY ? "day" : "month"; }

    public List<LocalDate> bucketStarts() {
        var result = new ArrayList<LocalDate>();
        LocalDate first = bucket == Bucket.DAY ? from : from.withDayOfMonth(1);
        for (LocalDate date = first; date.isBefore(to); date = next(date)) result.add(date);
        return result;
    }

    public LocalDate next(LocalDate date) { return bucket == Bucket.DAY ? date.plusDays(1) : date.plusMonths(1); }
}
