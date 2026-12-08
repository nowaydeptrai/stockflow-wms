package com.nguyentandung.stockflow.wms.reporting.application;

import com.nguyentandung.stockflow.wms.reporting.application.InventoryReportModels.Page;
import com.nguyentandung.stockflow.wms.reporting.application.ReportRequest.Key;
import com.nguyentandung.stockflow.wms.reporting.infrastructure.InventoryReportStore.Entry;
import java.time.Instant;
import java.util.List;
import java.util.function.Function;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

enum ReportReadMode {
    PAGE, EXPORT;

    static final int MAX_EXPORT_ROWS = 10_000;

    int rowLimit(int pageLimit) {
        return this == EXPORT ? MAX_EXPORT_ROWS : pageLimit;
    }

    <T> Page<T> finish(List<Entry<T>> entries, int pageLimit, Function<Key, String> encode) {
        int limit = rowLimit(pageLimit);
        boolean hasMore = entries.size() > limit;
        if (hasMore && this == EXPORT) {
            throw new ResponseStatusException(HttpStatus.valueOf(413), "CSV export exceeds the row limit");
        }
        int size = Math.min(limit, entries.size());
        return new Page<>(Instant.now(), entries.subList(0,size).stream().map(Entry::data).toList(),
                hasMore ? encode.apply(entries.get(size-1).key()) : null);
    }
}
